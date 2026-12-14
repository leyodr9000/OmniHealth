package com.omnihealth.app.data

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoRestoreRecoveryTest {
    @Test
    fun partialPromotionDeletesOnlyJournalOwnedFinalAndPreservesSameKeyCollision() = runBlocking {
        withFixture { database, store, storageRoot ->
            val payload = validPng()
            val collisionKey = key("1")
            val promotedKey = key("2")
            val stageName = UUID.randomUUID().toString()
            val stage = File(store.stagingDirectory(), stageName).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            val collision = store.getFile(collisionKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            val promoted = store.getFile(promotedKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, files = listOf(
                intent(stageName, collisionKey, payload),
                intent(UUID.randomUUID().toString(), promotedKey, payload),
            ))

            assertEquals(1, PhotoRestoreRecovery(database, store).recoverPendingOperations())
            assertFalse(stage.exists())
            assertTrue("Existing final alongside stage is an ambiguous collision and must survive", collision.isFile)
            assertFalse("Promoted final without its stage is restore-owned and is removed", promoted.exists())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
            assertTrue(storageRoot.resolve("meal-photos").isDirectory)
        }
    }

    @Test
    fun preservesOldReferencedPhotoAndUnrelatedFiles() = runBlocking {
        withFixture { database, store, _ ->
            val oldPayload = validPng()
            val mealId = database.mealDao().insert(
                MealEntity(title = "preserved", note = "", mealType = "午餐", occurredAtEpochMillis = 1, localDate = "2026-12-12", timeZoneId = "UTC"),
            )
            val oldKey = key("a")
            val oldFile = store.getFile(oldKey).apply { parentFile!!.mkdirs(); writeBytes(oldPayload) }
            database.mealPhotoAttachmentDao().insert(
                MealPhotoAttachment("old-attachment", mealId, oldKey, "image/png", oldPayload.size.toLong(), oldPayload.sha256(), 1),
            )
            val collisionKey = key("b")
            val collision = store.getFile(collisionKey).apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val stageName = UUID.randomUUID().toString()
            val stage = File(store.stagingDirectory(), stageName).apply { parentFile!!.mkdirs(); writeBytes(oldPayload) }
            insertJournal(database, files = listOf(intent(stageName, collisionKey, oldPayload)))

            assertEquals(1, PhotoRestoreRecovery(database, store).recoverPendingOperations())
            assertTrue(store.verify(oldKey, oldPayload.size.toLong(), oldPayload.sha256()))
            assertTrue(oldFile.exists())
            assertTrue("An unverified same-key final must be preserved while its stage exists", collision.readBytes().contentEquals(byteArrayOf(1, 2, 3, 4)))
            assertFalse(stage.exists())
            assertTrue(database.mealPhotoAttachmentDao().getAllStorageKeys().contains(oldKey))
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        }
    }

    @Test
    fun referencedFinalKeyFailsClosedBeforeRemovingItsStage() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val mealId = database.mealDao().insert(
                MealEntity(title = "referenced", note = "", mealType = "午餐", occurredAtEpochMillis = 1, localDate = "2026-12-12", timeZoneId = "UTC"),
            )
            val storageKey = key("f")
            val finalFile = store.getFile(storageKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            database.mealPhotoAttachmentDao().insert(
                MealPhotoAttachment("referenced-attachment", mealId, storageKey, "image/png", payload.size.toLong(), payload.sha256(), 1),
            )
            val stageName = UUID.randomUUID().toString()
            val stage = File(store.stagingDirectory(), stageName).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, files = listOf(intent(stageName, storageKey, payload)))

            assertTrue(runCatching { PhotoRestoreRecovery(database, store).recoverPendingOperations() }.isFailure)
            assertTrue("DB-referenced final must remain intact", store.verify(storageKey, payload.size.toLong(), payload.sha256()))
            assertTrue("Fail-closed reference check occurs before staging cleanup", stage.exists())
            assertEquals(1, database.photoRestoreJournalDao().getPendingOperations().size)
        }
    }

    @Test
    fun preparedWithMissingStagePreservesMatchingFinalSentinel() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val storageKey = key("7")
            val sentinel = store.getFile(storageKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, state = "PREPARED", files = listOf(intent(UUID.randomUUID().toString(), storageKey, payload)))

            assertEquals(1, PhotoRestoreRecovery(database, store).recoverPendingOperations())
            assertTrue("PREPARED cannot have promoted a final; preserve sentinel even when it matches", sentinel.exists())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        }
    }

    @Test
    fun rollingBackWithMissingStagePreservesMatchingFinalSentinel() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val storageKey = key("8")
            val sentinel = store.getFile(storageKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, state = "ROLLING_BACK", files = listOf(intent(UUID.randomUUID().toString(), storageKey, payload)))

            assertEquals(1, PhotoRestoreRecovery(database, store).recoverPendingOperations())
            assertTrue("ROLLING_BACK must preserve possible collision final", sentinel.exists())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        }
    }

    @Test
    fun finalDeleteFailureRetainsJournalThenRetryCompletes() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val storageKey = key("c")
            val finalFile = store.getFile(storageKey).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, files = listOf(intent(UUID.randomUUID().toString(), storageKey, payload)))
            var allowDelete = false
            val recovery = PhotoRestoreRecovery(database, store, deleteFinalStorageKey = { key ->
                if (allowDelete) store.delete(key) else false
            })

            assertTrue(runCatching { recovery.recoverPendingOperations() }.isFailure)
            assertTrue(finalFile.exists())
            assertEquals(1, database.photoRestoreJournalDao().getPendingOperations().size)
            allowDelete = true
            assertEquals(1, recovery.recoverPendingOperations())
            assertFalse(finalFile.exists())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        }
    }

    @Test
    fun malformedIntentFailsBeforeDeletingAnyPath() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val safeKey = key("9")
            val stageName = UUID.randomUUID().toString()
            val safeStage = File(store.stagingDirectory(), stageName).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            val malformedFinal = store.getFile(key("d")).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, files = listOf(
                intent(stageName, safeKey, payload),
                intent("../outside", key("d"), payload),
            ))

            assertTrue(runCatching { PhotoRestoreRecovery(database, store).recoverPendingOperations() }.isFailure)
            assertTrue("Earlier valid staged path must remain untouched if a later path is malformed", safeStage.exists())
            assertTrue(malformedFinal.exists())
            assertEquals(1, database.photoRestoreJournalDao().getPendingOperations().size)
        }
    }

    @Test
    fun unknownStateFailsWithoutDeletingAnyPath() = runBlocking {
        withFixture { database, store, _ ->
            val payload = validPng()
            val key = key("e")
            val finalFile = store.getFile(key).apply { parentFile!!.mkdirs(); writeBytes(payload) }
            insertJournal(database, state = "UNRECOGNIZED", files = listOf(intent(UUID.randomUUID().toString(), key, payload)))

            assertTrue(runCatching { PhotoRestoreRecovery(database, store).recoverPendingOperations() }.isFailure)
            assertTrue(finalFile.exists())
            assertEquals(1, database.photoRestoreJournalDao().getPendingOperations().size)
        }
    }

    @Test
    fun noPendingJournalIsNoOp() = runBlocking {
        withFixture { database, store, _ ->
            assertEquals(0, PhotoRestoreRecovery(database, store).recoverPendingOperations())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        }
    }

    private suspend fun withFixture(block: suspend (OmniDatabase, MealPhotoFileStore, File) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val storageRoot = context.cacheDir.resolve("photo-restore-recovery-${UUID.randomUUID()}")
        storageRoot.deleteRecursively()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java).allowMainThreadQueries().build()
        val store = MealPhotoFileStore(context, storageDirectory = storageRoot)
        try {
            block(database, store, storageRoot)
        } finally {
            database.close()
            storageRoot.deleteRecursively()
        }
    }

    private suspend fun insertJournal(
        database: OmniDatabase,
        state: String = "PROMOTING",
        files: List<PhotoRestoreFileIntent>,
    ) {
        val operationId = "0123456789abcdef0123456789abcdef"
        val journal = database.photoRestoreJournalDao()
        journal.insertOperation(PhotoRestoreOperation(singletonId = 1, operationId = operationId, state = state, createdAtEpochMillis = 100))
        journal.insertFiles(files.map { it.copy(operationId = operationId) })
    }

    private fun intent(stagedBasename: String, finalStorageKey: String, payload: ByteArray) = PhotoRestoreFileIntent(
        operationId = "0123456789abcdef0123456789abcdef",
        stagedBasename = stagedBasename,
        finalStorageKey = finalStorageKey,
        byteLength = payload.size.toLong(),
        sha256 = payload.sha256(),
    )

    private fun key(character: String) = character.repeat(32) + ".png"

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

    private fun validPng(): ByteArray = ByteArrayOutputStream().use { output ->
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) } finally { bitmap.recycle() }
        output.toByteArray()
    }
}
