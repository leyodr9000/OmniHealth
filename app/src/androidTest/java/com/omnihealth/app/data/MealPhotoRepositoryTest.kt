package com.omnihealth.app.data

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MealPhotoRepositoryTest {
    @Test
    fun attachmentFileAndRoomReferenceCommitAndRemoveTogetherInNormalFlow() = runBlocking {
        val database = newDatabase()
        val fileStore = MealPhotoFileStore(ApplicationProvider.getApplicationContext<Context>())
        val repository = MealPhotoRepository(database, fileStore)
        try {
            val mealId = database.mealDao().insert(meal())
            val attachment = repository.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            assertEquals(1, database.mealPhotoAttachmentDao().observeForMeal(mealId).first().size)
            assertTrue(fileStore.verify(attachment.storageKey, attachment.byteLength, attachment.sha256))
            assertTrue(repository.removeAttachment(attachment.attachmentId))
            assertTrue(database.mealPhotoAttachmentDao().observeForMeal(mealId).first().isEmpty())
            assertFalse(File(ApplicationProvider.getApplicationContext<Context>().filesDir, "meal-photos/${attachment.storageKey}").exists())
        } finally { database.close(); ApplicationProvider.getApplicationContext<Context>().filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun invalidMealReferenceCompensatesPromotedFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val fileStore = MealPhotoFileStore(context); val repository = MealPhotoRepository(database, fileStore)
        try {
            val failure = runCatching { repository.attachPhoto(999L, ByteArrayInputStream(validPng())) }.exceptionOrNull()
            assertTrue("Expected foreign key failure", failure != null)
            assertTrue(database.mealPhotoAttachmentDao().observeForMeal(999L).first().isEmpty())
            assertEquals(0, context.filesDir.resolve("meal-photos").walkTopDown().count { it.isFile })
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun failedReplacementPreservesOldAttachmentAndFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val fileStore = MealPhotoFileStore(context); val repository = MealPhotoRepository(database, fileStore)
        try {
            val mealId = database.mealDao().insert(meal()); val old = repository.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val bad = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2)
            assertTrue(runCatching { repository.replacePhoto(mealId, old.attachmentId, ByteArrayInputStream(bad)) }.isFailure)
            assertEquals(listOf(old), database.mealPhotoAttachmentDao().observeForMeal(mealId).first())
            assertTrue(fileStore.verify(old.storageKey, old.byteLength, old.sha256))
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun successfulReplacementCommitsNewReferenceThenDeletesOldFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val fileStore = MealPhotoFileStore(context); val repository = MealPhotoRepository(database, fileStore)
        try {
            val mealId = database.mealDao().insert(meal()); val old = repository.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val replacement = repository.replacePhoto(mealId, old.attachmentId, ByteArrayInputStream(validPng()))
            assertEquals(listOf(replacement), database.mealPhotoAttachmentDao().observeForMeal(mealId).first())
            assertTrue(fileStore.verify(replacement.storageKey, replacement.byteLength, replacement.sha256))
            assertFalse(File(context.filesDir, "meal-photos/${old.storageKey}").exists())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun legacyJsonRestoreRefusesWhenPhotosWouldBeLost() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val fileStore = MealPhotoFileStore(context); val repository = MealPhotoRepository(database, fileStore)
        try {
            val mealId = database.mealDao().insert(meal()); val attachment = repository.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val backupRepository = UserRecordsBackupRepository(database); val snapshot = backupRepository.snapshot()
            val failure = runCatching { backupRepository.replaceUserRecords(snapshot) }.exceptionOrNull()
            assertEquals("BACKUP_V1_CANNOT_RESTORE_WITH_MEAL_PHOTO_ATTACHMENTS", failure?.message)
            assertEquals(listOf(attachment), database.mealPhotoAttachmentDao().observeForMeal(mealId).first())
            assertTrue(fileStore.verify(attachment.storageKey, attachment.byteLength, attachment.sha256))
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ExportHoldsPhotoMutationGateUntilPayloadStreamIsConsumed() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            val attachment = photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val exportRepository = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database))
            val payloadOpen = CountDownLatch(1)
            val allowPayloadOpen = CountDownLatch(1)
            val mutationStarted = CompletableDeferred<Unit>()
            val archive = ByteArrayOutputStream()

            val export = async(Dispatchers.IO) {
                MealPhotoBackupExportWriter.write(
                    snapshot = {
                        exportRepository.snapshot().let { snapshot ->
                            snapshot.copy(payloads = snapshot.payloads.map { source ->
                                source.copy(open = {
                                    payloadOpen.countDown()
                                    check(allowPayloadOpen.await(15, TimeUnit.SECONDS))
                                    source.open()
                                })
                            })
                        }
                    },
                    openOutput = { archive },
                )
            }
            assertTrue("Export should reach the payload open barrier", payloadOpen.await(15, TimeUnit.SECONDS))
            val remove = async(Dispatchers.IO) {
                mutationStarted.complete(Unit)
                photos.removeAttachment(attachment.attachmentId)
            }
            mutationStarted.await()
            yield()
            assertFalse("Photo removal must wait while export consumes the snapshotted file", remove.isCompleted)
            assertTrue(File(context.filesDir, "meal-photos/${attachment.storageKey}").exists())

            allowPayloadOpen.countDown()
            export.await()
            assertTrue(remove.await())
            val restored = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            try {
                assertEquals(1, restored.stagedPhotos.size)
                assertEquals(validPng().size.toLong(), restored.stagedPhotos.single().byteLength)
            } finally { restored.stagedPhotos.forEach(store::discard) }
            assertTrue(database.mealPhotoAttachmentDao().getAll().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ExportCancellationDuringBlockingProviderWriteClosesStreamAndReleasesMutationGate() = runBlocking<Unit> {
        val backup = UserRecordsBackupV1(
            createdAtEpochMillis = 1, meals = emptyList(), hydration = emptyList(), weights = emptyList(), moods = emptyList(),
            heartRates = emptyList(), steps = emptyList(), sleep = emptyList(), trainingSessions = emptyList(),
        )
        val records = MealPhotoBackupContainerV2.createPortableRecords(backup).json
        val enteredWrite = CountDownLatch(1)
        val releaseWrite = CountDownLatch(1)
        var closed = false
        val blockedOutput = object : java.io.OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(bytes: ByteArray, offset: Int, length: Int) {
                enteredWrite.countDown()
                check(releaseWrite.await(15, TimeUnit.SECONDS))
            }
            override fun close() { closed = true }
        }
        val writer = async(Dispatchers.IO) {
            MealPhotoBackupExportWriter.write(
                snapshot = { MealPhotoBackupExportRepository.Snapshot(records, emptyList()) },
                openOutput = { blockedOutput },
            )
        }
        try {
            assertTrue("Writer should enter the blocking provider write", enteredWrite.await(15, TimeUnit.SECONDS))
            writer.cancel()
            assertFalse("A blocking provider call cannot be preempted; writer remains in call", writer.isCompleted)
            val gateAcquired = CompletableDeferred<Unit>()
            val waitingMutation = async(Dispatchers.IO) {
                MealPhotoMutationGate.withLock { gateAcquired.complete(Unit) }
            }
            yield()
            assertFalse("Mutation gate remains held while provider call is blocked", gateAcquired.isCompleted)
            releaseWrite.countDown()
            val failure = runCatching { writer.await() }.exceptionOrNull()
            assertTrue("Cancellation is observed at the next stream checkpoint", failure is CancellationException)
            assertTrue("Destination stream must close after cancellation unwinds", closed)
            waitingMutation.await()
            assertTrue("Mutation proceeds after export releases its gate", gateAcquired.isCompleted)
        } finally {
            releaseWrite.countDown()
            runCatching { writer.await() }
        }
    }

    @Test
    fun v2ExportCancellationDuringCloseCannotReturnFalseSuccessAndReleasesGate() = runBlocking<Unit> {
        val backup = UserRecordsBackupV1(
            createdAtEpochMillis = 1, meals = emptyList(), hydration = emptyList(), weights = emptyList(), moods = emptyList(),
            heartRates = emptyList(), steps = emptyList(), sleep = emptyList(), trainingSessions = emptyList(),
        )
        val records = MealPhotoBackupContainerV2.createPortableRecords(backup).json
        val enteredClose = CountDownLatch(1)
        val releaseClose = CountDownLatch(1)
        var closed = false
        val closingOutput = object : java.io.OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
            override fun close() {
                enteredClose.countDown()
                check(releaseClose.await(15, TimeUnit.SECONDS))
                closed = true
            }
        }
        val writer = async(Dispatchers.IO) {
            MealPhotoBackupExportWriter.write(
                snapshot = { MealPhotoBackupExportRepository.Snapshot(records, emptyList()) },
                openOutput = { closingOutput },
            )
        }
        try {
            assertTrue("Writer should reach destination close", enteredClose.await(15, TimeUnit.SECONDS))
            writer.cancel()
            releaseClose.countDown()
            val failure = runCatching { writer.await() }.exceptionOrNull()
            assertTrue("Cancellation during close must be observed after output.use", failure is CancellationException)
            assertTrue(closed)
            val gateAcquired = CompletableDeferred<Unit>()
            MealPhotoMutationGate.withLock { gateAcquired.complete(Unit) }
            assertTrue(gateAcquired.isCompleted)
        } finally {
            releaseClose.countDown()
            runCatching { writer.await() }
        }
    }

    @Test
    fun v2ExportWriterValidatesBeforeOpeningDestination() = runBlocking {
        var opened = false
        val failure = runCatching {
            MealPhotoBackupExportWriter.write(
                snapshot = { MealPhotoBackupExportRepository.Snapshot("not-json", emptyList()) },
                openOutput = { opened = true; ByteArrayOutputStream() },
            )
        }.exceptionOrNull()
        assertTrue(failure != null)
        assertFalse(opened)
    }

    @Test
    fun v2ExportWriterRejectsUnavailableDestinationStream() = runBlocking {
        val backup = UserRecordsBackupV1(
            createdAtEpochMillis = 1, meals = emptyList(), hydration = emptyList(), weights = emptyList(), moods = emptyList(),
            heartRates = emptyList(), steps = emptyList(), sleep = emptyList(), trainingSessions = emptyList(),
        )
        val records = MealPhotoBackupContainerV2.createPortableRecords(backup).json
        val failure = runCatching {
            MealPhotoBackupExportWriter.write(
                snapshot = { MealPhotoBackupExportRepository.Snapshot(records, emptyList()) },
                openOutput = { null },
            )
        }.exceptionOrNull()
        assertEquals("PHOTO_BACKUP_OUTPUT_UNAVAILABLE", failure?.message)
    }

    @Test
    fun v2ExportWriterClosesPartialDestinationWhenWriteFails() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            var bytesWritten = 0
            var closed = false
            val failingOutput = object : java.io.OutputStream() {
                override fun write(value: Int) {
                    if (bytesWritten >= 128) throw java.io.IOException("synthetic provider write failure")
                    bytesWritten++
                }
                override fun write(bytes: ByteArray, offset: Int, length: Int) {
                    val accepted = minOf(length, 128 - bytesWritten)
                    if (accepted > 0) bytesWritten += accepted
                    if (accepted < length || bytesWritten >= 128) throw java.io.IOException("synthetic provider write failure")
                }
                override fun close() { closed = true }
            }
            val repository = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database))
            val failure = runCatching {
                MealPhotoBackupExportWriter.write(repository::snapshot) { failingOutput }
            }.exceptionOrNull()
            assertTrue(failure is java.io.IOException)
            assertTrue("Expected a synthetic partial document prefix", bytesWritten > 0)
            assertTrue("Output is closed even after write failure", closed)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ExportSnapshotMapsAttachmentByMealForeignKeyAndVerifiesPrivateFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val fileStore = MealPhotoFileStore(context); val repository = MealPhotoRepository(database, fileStore)
        try {
            database.mealDao().insert(meal()); repository.attachPhoto(1L, ByteArrayInputStream(validPng()))
            val export = MealPhotoBackupExportRepository(database, fileStore, UserRecordsBackupRepository(database)).snapshot()
            assertEquals(1, export.payloads.size)
            val descriptor = export.payloads.single().descriptor
            assertTrue(descriptor.mealRef.matches(Regex("^[0-9a-f]{32}$")))
            val decoded = MealPhotoBackupContainerV2.decodePortableRecords(export.recordsJson, listOf(descriptor)).first
            assertEquals(1, decoded.meals.size)
            val output = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(export.recordsJson, export.payloads, output)
            assertTrue(output.size() > validPng().size)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreStagesValidatesMapsMealsAndReplacesDatabaseAndPhotos() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "old"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged)
            val meals = database.mealDao().getAllForBackup()
            assertEquals(listOf("old"), meals.map { it.title })
            val refs = database.mealPhotoAttachmentDao().getForMeal(meals.single().id)
            assertEquals(1, refs.size)
            assertTrue(store.verify(refs.single().storageKey, refs.single().byteLength, refs.single().sha256))
            assertFalse(File(context.filesDir, "meal-photos/${oldAttachment.storageKey}").exists())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreJournalDeleteFailureRollsBackReplacementAndKeepsJournalWhenFileCleanupFails() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "atomic journal source"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_restore_journal_delete BEFORE DELETE ON photo_restore_operations BEGIN SELECT RAISE(ABORT, 'synthetic journal delete failure'); END",
            )

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(
                    database, store, UserRecordsBackupRepository(database), deleteStorageKey = { false },
                ).restore(staged)
            }.exceptionOrNull()

            assertTrue("Journal deletion failure must abort the entire Room replacement", failure != null)
            assertEquals(listOf("atomic journal source"), database.mealDao().getAllForBackup().map { it.title })
            assertEquals(listOf(oldAttachment.storageKey), database.mealPhotoAttachmentDao().getAllStorageKeys())
            assertTrue(store.verify(oldAttachment.storageKey, oldAttachment.byteLength, oldAttachment.sha256))
            assertTrue(File(context.filesDir, "meal-photos/$promotedKey").exists())
            val pending = database.photoRestoreJournalDao().getPendingOperations().single()
            assertEquals("ROLLING_BACK", pending.state)
            val intent = database.photoRestoreJournalDao().getFiles(pending.operationId).single()
            assertEquals(promotedKey, intent.finalStorageKey)
            assertEquals(staged.stagedPhotos.single().byteLength, intent.byteLength)
            assertEquals(staged.stagedPhotos.single().sha256, intent.sha256)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreDoesNotCompensateWhenRollingBackStateUpdateFails() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "rollback state source"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_photo_restore BEFORE INSERT ON meal_photo_attachments BEGIN SELECT RAISE(ABORT, 'synthetic restore failure'); END",
            )
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_restore_rollback_state BEFORE UPDATE ON photo_restore_operations WHEN NEW.state = 'ROLLING_BACK' BEGIN SELECT RAISE(ABORT, 'synthetic rollback-state failure'); END",
            )

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged)
            }.exceptionOrNull()

            assertTrue("Failed ROLLING_BACK persistence must surface the restore error", failure != null)
            assertEquals(listOf("rollback state source"), database.mealDao().getAllForBackup().map { it.title })
            assertEquals(listOf(oldAttachment.storageKey), database.mealPhotoAttachmentDao().getAllStorageKeys())
            assertTrue(store.verify(oldAttachment.storageKey, oldAttachment.byteLength, oldAttachment.sha256))
            assertTrue("No promoted file may be removed before rollback state is durable", File(context.filesDir, "meal-photos/$promotedKey").exists())
            val pending = database.photoRestoreJournalDao().getPendingOperations().single()
            assertEquals("PROMOTING", pending.state)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreRoomTransactionFailureRollsBackRowsAndDeletesPromotedFiles() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "rollback source"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_photo_restore BEFORE INSERT ON meal_photo_attachments BEGIN SELECT RAISE(ABORT, 'synthetic restore failure'); END",
            )

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged)
            }.exceptionOrNull()

            assertTrue("Room trigger should abort the transaction", failure != null)
            val meals = database.mealDao().getAllForBackup()
            assertEquals(listOf("rollback source"), meals.map { it.title })
            assertEquals(listOf(oldAttachment.storageKey), database.mealPhotoAttachmentDao().getAllStorageKeys())
            assertTrue(store.verify(oldAttachment.storageKey, oldAttachment.byteLength, oldAttachment.sha256))
            assertFalse(File(context.filesDir, "meal-photos/$promotedKey").exists())
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreRoomFailureWithFailedCompensationPreservesRowsAndLeavesUnreferencedFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "rollback source"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            database.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_photo_restore BEFORE INSERT ON meal_photo_attachments BEGIN SELECT RAISE(ABORT, 'synthetic restore failure'); END",
            )

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(
                    database, store, UserRecordsBackupRepository(database), deleteStorageKey = { false },
                ).restore(staged)
            }.exceptionOrNull()

            assertTrue("Room trigger should abort the transaction", failure != null)
            assertEquals(listOf("rollback source"), database.mealDao().getAllForBackup().map { it.title })
            assertEquals(listOf(oldAttachment.storageKey), database.mealPhotoAttachmentDao().getAllStorageKeys())
            assertTrue(store.verify(oldAttachment.storageKey, oldAttachment.byteLength, oldAttachment.sha256))
            assertTrue(File(context.filesDir, "meal-photos/$promotedKey").exists())
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            val pending = database.photoRestoreJournalDao().getPendingOperations().single()
            assertEquals("ROLLING_BACK", pending.state)
            assertEquals(1, database.photoRestoreJournalDao().getFiles(pending.operationId).size)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun regularPhotoStagingHonorsAggregateQuotaAndCleansRejectedTemp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context, stagingQuotaBytes = 1L)
        try {
            val failure = runCatching { store.stage(ByteArrayInputStream(validPng())) }.exceptionOrNull()
            assertEquals("MEAL_PHOTO_STAGING_QUOTA_EXCEEDED", failure?.message)
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
        } finally { context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun unexpectedDirectoryInStagingFailsClosedBeforeAllocatingTemp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val staging = context.filesDir.resolve("meal-photos/.staging")
        val unexpected = staging.resolve("unexpected-child")
        val store = MealPhotoFileStore(context)
        try {
            assertTrue(unexpected.mkdirs())
            val failure = runCatching { store.stage(ByteArrayInputStream(validPng())) }.exceptionOrNull()
            assertEquals("MEAL_PHOTO_STORAGE_UNAVAILABLE", failure?.message)
            assertEquals(setOf(unexpected), staging.listFiles().orEmpty().toSet())
        } finally { context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun concurrentPhotoStagingReservationsCannotExceedAggregateQuota() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val payload = validPng()
        val store = MealPhotoFileStore(context, stagingQuotaBytes = payload.size.toLong())
        val ready = CountDownLatch(2)
        val startRead = CountDownLatch(1)
        val tasks = mutableListOf<kotlinx.coroutines.Deferred<Result<MealPhotoFileStore.StagedPhoto>>>()
        fun synchronizedInput() = object : ByteArrayInputStream(payload) {
            private var waited = false
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (!waited) {
                    waited = true
                    ready.countDown()
                    check(startRead.await(15, TimeUnit.SECONDS))
                }
                return super.read(buffer, offset, length)
            }
        }
        try {
            (1..2).forEach { tasks.add(async(Dispatchers.IO) { runCatching { store.stage(synchronizedInput()) } }) }
            val bothReachedRead = ready.await(15, TimeUnit.SECONDS)
            startRead.countDown()
            val outcomes = tasks.awaitAll()
            assertTrue(
                "Both photo inputs should reach the write barrier (remaining=${ready.count}, errors=${outcomes.map { it.exceptionOrNull()?.stackTraceToString() }})",
                bothReachedRead,
            )
            assertEquals(1, outcomes.count { it.isSuccess })
            assertEquals(1, outcomes.count { it.exceptionOrNull()?.message == "MEAL_PHOTO_STAGING_QUOTA_EXCEEDED" })
            val staged = outcomes.single { it.isSuccess }.getOrThrow()
            assertEquals(payload.size.toLong(), context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().sumOf { it.length() })
            assertTrue(store.discard(staged))
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
        } finally {
            startRead.countDown()
            tasks.forEach { task ->
                runCatching { task.await() }.getOrNull()?.getOrNull()?.let { staged -> runCatching { store.discard(staged) } }
            }
            context.filesDir.resolve("meal-photos").deleteRecursively()
        }
    }

    @Test
    fun v2AggregateStagingQuotaRejectsSecondImportWithoutDeletingExistingPreview() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val sourceStore = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, sourceStore)
        try {
            val firstMeal = database.mealDao().insert(meal().copy(title = "quota one"))
            val secondMeal = database.mealDao().insert(meal().copy(title = "quota two"))
            photos.attachPhoto(firstMeal, ByteArrayInputStream(validPng()))
            photos.attachPhoto(secondMeal, ByteArrayInputStream(validPng()))
            val repository = MealPhotoBackupExportRepository(database, sourceStore, UserRecordsBackupRepository(database))
            val snapshot = repository.snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, archive)
            val perPhotoBytes = snapshot.payloads.first().descriptor.byteLength
            val quotaStore = MealPhotoFileStore(context, stagingQuotaBytes = perPhotoBytes * 3)

            val activePreview = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), quotaStore)
            val activeFiles = activePreview.stagedPhotos.map { it.file }.toSet()
            assertEquals(2, activeFiles.size)
            assertEquals(perPhotoBytes * 2, activeFiles.sumOf { it.length() })
            activeFiles.forEach { assertTrue(it.setLastModified(1L)) }
            val janitor = quotaStore.reconcileOrphans(emptyList(), System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000)
            assertEquals(0, janitor.deletedStagingFiles)
            assertEquals(activeFiles, context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().toSet())

            val failure = runCatching {
                MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), quotaStore)
            }.exceptionOrNull()

            assertEquals("MEAL_PHOTO_STAGING_QUOTA_EXCEEDED", failure?.message)
            assertEquals(activeFiles, context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().toSet())
            activePreview.stagedPhotos.forEach { staged ->
                assertTrue(staged.file.exists())
                assertTrue(staged.file.readBytes().contentEquals(validPng()))
            }
            assertEquals(2, database.mealPhotoAttachmentDao().getAll().size)
            activePreview.stagedPhotos.forEach(quotaStore::discard)
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun previewDisposalCannotDeleteFilesOwnedByRestoreWaitingForMutationGate() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        val gateHeld = CompletableDeferred<Unit>()
        val releaseGate = CompletableDeferred<Unit>()
        try {
            val mealId = database.mealDao().insert(meal().copy(title = "queued restore source"))
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val stageFiles = staged.stagedPhotos.map { it.file }
            val restoreRepository = MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database))

            val gateOwner = async {
                MealPhotoMutationGate.withLock {
                    gateHeld.complete(Unit)
                    releaseGate.await()
                }
            }
            gateHeld.await()
            val restore = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { restoreRepository.restore(staged) }
            assertFalse("Preview disposal must not take files from an active restore", staged.discardPreview(store))
            assertTrue(stageFiles.all { it.exists() })
            releaseGate.complete(Unit)
            gateOwner.await()
            restore.await()

            assertEquals("queued restore source", database.mealDao().getAllForBackup().single().title)
            assertEquals(1, database.mealPhotoAttachmentDao().getAll().size)
            assertTrue(stageFiles.all { !it.exists() })
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            assertFalse("A consumed restore candidate cannot be restored again", staged.claimForRestore())
        } finally {
            releaseGate.complete(Unit)
            database.close()
            context.filesDir.resolve("meal-photos").deleteRecursively()
        }
    }

    @Test
    fun cancellingRestoreWhileQueuedOnMutationGateDiscardsStagingWithoutChangingRoom() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        val gateHeld = CompletableDeferred<Unit>()
        val releaseGate = CompletableDeferred<Unit>()
        try {
            val mealId = database.mealDao().insert(meal().copy(title = "cancel queued restore"))
            val original = photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val stageFiles = staged.stagedPhotos.map { it.file }
            val gateOwner = async {
                MealPhotoMutationGate.withLock {
                    gateHeld.complete(Unit)
                    releaseGate.await()
                }
            }
            gateHeld.await()
            val restore = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged)
            }
            restore.cancel()
            restore.join()

            assertEquals("cancel queued restore", database.mealDao().getAllForBackup().single().title)
            assertEquals(listOf(original), database.mealPhotoAttachmentDao().getAll())
            assertTrue(File(context.filesDir, "meal-photos/${original.storageKey}").exists())
            assertTrue(stageFiles.all { !it.exists() })
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            assertFalse("Cancelled restore ownership cannot be reclaimed", staged.claimForRestore())
            assertFalse("Preview disposal cannot reclaim an already-consumed container", staged.discardPreview(store))

            releaseGate.complete(Unit)
            gateOwner.await()
            MealPhotoMutationGate.withLock { assertTrue(true) }
        } finally {
            releaseGate.complete(Unit)
            database.close()
            context.filesDir.resolve("meal-photos").deleteRecursively()
        }
    }

    @Test
    fun cancellationAfterPartialRestorePromotionCompensatesFilesBeforeRoomReplace() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val firstMealId = database.mealDao().insert(meal().copy(title = "cancel promotion first"))
            val secondMealId = database.mealDao().insert(meal().copy(title = "cancel promotion second"))
            val firstOld = photos.attachPhoto(firstMealId, ByteArrayInputStream(validPng()))
            val secondOld = photos.attachPhoto(secondMealId, ByteArrayInputStream(validPng()))
            val originalKeys = setOf(firstOld.storageKey, secondOld.storageKey)
            val originalTitles = database.mealDao().getAllForBackup().map { it.title }.toSet()
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val stagedKeys = staged.stagedPhotos.map { it.storageKey }
            val stagedFiles = staged.stagedPhotos.map { it.file }
            var firstPromotedKey: String? = null

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(
                    database, store, UserRecordsBackupRepository(database),
                    afterPromote = { count ->
                        if (count == 1) {
                            firstPromotedKey = stagedKeys.first()
                            throw CancellationException("synthetic cancellation after first promotion")
                        }
                    },
                ).restore(staged)
            }.exceptionOrNull()

            assertTrue(failure is CancellationException)
            assertEquals(originalTitles, database.mealDao().getAllForBackup().map { it.title }.toSet())
            assertEquals(originalKeys, database.mealPhotoAttachmentDao().getAllStorageKeys().toSet())
            originalKeys.forEach { key -> assertTrue(File(context.filesDir, "meal-photos/$key").exists()) }
            firstPromotedKey?.let { key -> assertFalse(File(context.filesDir, "meal-photos/$key").exists()) }
            assertTrue(stagedFiles.all { !it.exists() })
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            assertFalse("Cancelled candidate ownership cannot be reclaimed", staged.claimForRestore())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestorePromoteCollisionAfterPartialPromotionCompensatesFilesAndPreservesRoom() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val firstMealId = database.mealDao().insert(meal().copy(title = "partial promote first"))
            val secondMealId = database.mealDao().insert(meal().copy(title = "partial promote second"))
            val firstOld = photos.attachPhoto(firstMealId, ByteArrayInputStream(validPng()))
            val secondOld = photos.attachPhoto(secondMealId, ByteArrayInputStream(validPng()))
            val originalKeys = setOf(firstOld.storageKey, secondOld.storageKey)
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            assertEquals(2, staged.stagedPhotos.size)
            val firstPromotedKey = staged.stagedPhotos.first().storageKey
            val collisionKey = staged.stagedPhotos.last().storageKey
            val collisionFile = File(context.filesDir, "meal-photos/$collisionKey")
            // Same bytes as the staged payload: cleanup must use staging ownership, not hash equality alone,
            // to distinguish this pre-existing collision sentinel from a promoted restore file.
            val sentinel = validPng()
            assertTrue(collisionFile.createNewFile())
            collisionFile.writeBytes(sentinel)

            val failure = runCatching {
                MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged)
            }.exceptionOrNull()

            assertTrue(failure is IllegalStateException)
            assertEquals("MEAL_PHOTO_STORAGE_KEY_COLLISION", failure?.message)
            assertEquals(setOf("partial promote first", "partial promote second"), database.mealDao().getAllForBackup().map { it.title }.toSet())
            assertEquals(originalKeys, database.mealPhotoAttachmentDao().getAllStorageKeys().toSet())
            assertFalse(File(context.filesDir, "meal-photos/$firstPromotedKey").exists())
            assertTrue(collisionFile.readBytes().contentEquals(sentinel))
            originalKeys.forEach { key -> assertTrue(File(context.filesDir, "meal-photos/$key").exists()) }
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
            assertEquals(originalKeys + collisionKey, context.filesDir.resolve("meal-photos").listFiles().orEmpty().filter { it.isFile }.map { it.name }.toSet())
            assertTrue(database.photoRestoreJournalDao().getPendingOperations().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreRetainsPromotedFilesWhenRoomCommittedBeforeFailureWasReported() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "ambiguous commit source"))
            photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            val failure = runCatching {
                MealPhotoBackupRestoreRepository(
                    database, store, UserRecordsBackupRepository(database),
                    afterRoomReplace = { throw IOException("synthetic failure after Room commit") },
                ).restore(staged)
            }.exceptionOrNull()

            assertTrue("Synthetic post-commit failure should be surfaced", failure is IOException)
            val restoredMeal = database.mealDao().getAllForBackup().single()
            assertEquals("ambiguous commit source", restoredMeal.title)
            val restoredAttachment = database.mealPhotoAttachmentDao().getForMeal(restoredMeal.id).single()
            assertEquals(promotedKey, restoredAttachment.storageKey)
            assertTrue(store.verify(restoredAttachment.storageKey, restoredAttachment.byteLength, restoredAttachment.sha256))
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreRetainsFilesWhenCommitOutcomeQueryFails() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "query failure source"))
            photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val promotedKey = staged.stagedPhotos.single().storageKey
            val failure = runCatching {
                MealPhotoBackupRestoreRepository(
                    database, store, UserRecordsBackupRepository(database),
                    afterRoomReplace = { throw IOException("synthetic failure after Room commit") },
                    readReferencedStorageKeys = { throw IOException("synthetic reference query failure") },
                ).restore(staged)
            }.exceptionOrNull()

            assertTrue("Synthetic post-commit failure should be surfaced", failure is IOException)
            val restoredMeal = database.mealDao().getAllForBackup().single()
            val restoredAttachment = database.mealPhotoAttachmentDao().getForMeal(restoredMeal.id).single()
            assertEquals(promotedKey, restoredAttachment.storageKey)
            assertTrue("Conservative cleanup must retain files if reference query fails", store.verify(
                restoredAttachment.storageKey, restoredAttachment.byteLength, restoredAttachment.sha256,
            ))
            assertTrue(context.filesDir.resolve("meal-photos/.staging").listFiles().orEmpty().isEmpty())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreKeepsCommittedDatabaseWhenOldFileCleanupFails() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val oldMealId = database.mealDao().insert(meal().copy(title = "synthetic old"))
            val oldAttachment = photos.attachPhoto(oldMealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val restore = MealPhotoBackupRestoreRepository(
                database, store, UserRecordsBackupRepository(database),
                deleteStorageKey = { key -> if (key == oldAttachment.storageKey) false else store.delete(key) },
            )
            restore.restore(staged)
            val meals = database.mealDao().getAllForBackup()
            assertEquals(listOf("synthetic old"), meals.map { it.title })
            val newAttachment = database.mealPhotoAttachmentDao().getForMeal(meals.single().id).single()
            assertTrue(store.verify(newAttachment.storageKey, newAttachment.byteLength, newAttachment.sha256))
            assertTrue(File(context.filesDir, "meal-photos/${oldAttachment.storageKey}").exists())
            assertEquals(setOf(oldAttachment.storageKey, newAttachment.storageKey),
                context.filesDir.resolve("meal-photos").listFiles().orEmpty().filter { it.isFile }.map { it.name }.toSet())
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2RestoreWaitsForPhotoMutationGateAndPreservesFileReferenceInvariant() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            val staged = MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store)
            val entered = CompletableDeferred<Unit>(); val release = CompletableDeferred<Unit>()
            val holder = launch { MealPhotoMutationGate.withLock { entered.complete(Unit); release.await() } }
            entered.await()
            val restore = async { MealPhotoBackupRestoreRepository(database, store, UserRecordsBackupRepository(database)).restore(staged) }
            yield()
            val attachment = async {
                restore.await()
                val restoredMealId = database.mealDao().getAllForBackup().single().id
                photos.attachPhoto(restoredMealId, ByteArrayInputStream(validPng()))
            }
            yield()
            assertTrue(!restore.isCompleted && !attachment.isCompleted)
            release.complete(Unit)
            holder.join(); restore.await(); attachment.await()
            val referenced = database.mealPhotoAttachmentDao().getAllStorageKeys().toSet()
            val finalFiles = context.filesDir.resolve("meal-photos").listFiles().orEmpty().filter { it.isFile }.map { it.name }.toSet()
            assertEquals(referenced, finalFiles)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ImportCallerClosesSafStreamAfterParsing() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val source = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(source.recordsJson, source.payloads, archive)
            var closed = false
            val tracked = object : ByteArrayInputStream(archive.toByteArray()) { override fun close() { closed = true; super.close() } }
            val staged = tracked.use { MealPhotoBackupContainerV2.readToStaging(it, store) }
            assertTrue(closed)
            staged.stagedPhotos.forEach(store::discard)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ImportParseAndCloseFailuresKeepParseFailurePrimary() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context)
        try {
            val broken = object : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
                override fun close() { throw IOException("synthetic close failure") }
            }
            val failure = runCatching { MealPhotoBackupContainerV2.readToStagingAndClose(broken, store) }.exceptionOrNull()
            assertTrue(failure is java.io.EOFException)
            assertEquals(1, failure?.suppressed?.size)
            assertEquals("synthetic close failure", failure?.suppressed?.single()?.message)
        } finally { context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ImportCloseFailureAfterSuccessfulParseDiscardsOwnedStagingFiles() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, archive)
            val closeFailing = object : ByteArrayInputStream(archive.toByteArray()) {
                override fun close() { throw IOException("synthetic provider close failure") }
            }
            val failure = runCatching {
                MealPhotoBackupContainerV2.readToStagingAndClose(closeFailing, store) { throw SecurityException("synthetic cleanup failure") }
            }.exceptionOrNull()
            assertTrue(failure is IOException)
            assertEquals("synthetic provider close failure", failure?.message)
            assertEquals("synthetic cleanup failure", failure?.suppressed?.single()?.message)
            assertEquals(1, context.filesDir.resolve("meal-photos/.staging").listFiles()?.size ?: 0)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2DecodeFailureAfterValidLengthHashAndSignatureRemovesStagingFile() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val invalidImage = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 1, 2, 3)
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(invalidImage).joinToString("") { "%02x".format(it) }
            val descriptor = snapshot.payloads.single().descriptor.copy(byteLength = invalidImage.size.toLong(), sha256 = digest)
            val output = ByteArrayOutputStream()
            MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor) { ByteArrayInputStream(invalidImage) }), output)
            val failure = runCatching { MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(output.toByteArray()), store) }.exceptionOrNull()
            assertTrue(failure is IllegalArgumentException)
            assertEquals("MEAL_PHOTO_INVALID_IMAGE", failure?.message)
            assertEquals(0, context.filesDir.resolve("meal-photos/.staging").listFiles()?.size ?: 0)
            assertEquals(1, database.mealPhotoAttachmentDao().getForMeal(mealId).size)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun failedV2ReadDiscardsEveryStagingFileAndLeavesExistingReferencesUntouched() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal()); val existing = photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val output = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, output)
            val corrupt = output.toByteArray().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
            assertTrue(runCatching { MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(corrupt), store) }.isFailure)
            assertEquals(listOf(existing), database.mealPhotoAttachmentDao().getForMeal(mealId))
            assertEquals(0, context.filesDir.resolve("meal-photos/.staging").listFiles()?.size ?: 0)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun stagedCleanupContinuesAfterOneDeleteFailure() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context)
        try {
            val first = store.stage(ByteArrayInputStream(validPng()))
            val second = store.stage(ByteArrayInputStream(validPng()))
            val visited = mutableListOf<MealPhotoFileStore.StagedPhoto>()
            val failures = store.discardAllBestEffort(listOf(first, second)) { photo ->
                visited += photo
                if (photo === first) throw SecurityException("synthetic delete denied")
                store.discard(photo)
            }
            assertEquals(1, failures)
            assertEquals(listOf(first, second), visited)
            assertTrue(first.file.exists())
            assertFalse(second.file.exists())
        } finally { context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun v2ReadCancellationDuringPayloadCopyClosesSinkAndRemovesStage() = runBlocking {
        val database = newDatabase(); val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context); val photos = MealPhotoRepository(database, store)
        try {
            val mealId = database.mealDao().insert(meal())
            photos.attachPhoto(mealId, ByteArrayInputStream(validPng()))
            val snapshot = MealPhotoBackupExportRepository(database, store, UserRecordsBackupRepository(database)).snapshot()
            val archive = ByteArrayOutputStream(); MealPhotoBackupContainerV2.writeTo(snapshot.recordsJson, snapshot.payloads, archive)
            var cancellationChecks = 0
            val failure = runCatching {
                MealPhotoBackupContainerV2.readToStaging(ByteArrayInputStream(archive.toByteArray()), store) {
                    cancellationChecks++
                    if (cancellationChecks == 2) throw CancellationException("test import cancellation")
                }
            }.exceptionOrNull()
            assertTrue(failure is CancellationException)
            assertTrue(cancellationChecks >= 2)
            assertEquals(0, context.filesDir.resolve("meal-photos/.staging").listFiles()?.size ?: 0)
        } finally { database.close(); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun reconciliationSummaryPersistsOnlyLatestVersionedCounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val preferences = context.getSharedPreferences(PhotoStoreReconciliationDiagnostics.PREFERENCES_NAME, Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        try {
            val report = MealPhotoFileStore.ReconcileReport(
                deletedStagingFiles = 2,
                deletedOrphanFiles = 3,
                failedStagingDeletes = 1,
                failedOrphanDeletes = 0,
                missingReferencedKeys = listOf("missing-key-secret"),
                invalidReferencedKeys = listOf("invalid-key-secret"),
                checkedReferenceCount = 7,
            )
            assertTrue(PhotoStoreReconciliationDiagnostics.record(preferences, 12345L, report))
            assertEquals(PhotoStoreReconciliationDiagnostics.Summary(12345L, 7, 1, 1, 2, 3, 1, 0), PhotoStoreReconciliationDiagnostics.read(preferences))
            assertFalse(preferences.all.values.any { it == "missing-key-secret" || it == "invalid-key-secret" })
            preferences.edit().clear().putInt("schema_version", 1).commit()
            assertEquals(null, PhotoStoreReconciliationDiagnostics.read(preferences))
        } finally { preferences.edit().clear().commit() }
    }

    @Test
    fun promoteRefusesExistingDestinationWithoutOverwritingIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context)
        val staged = store.stage(ByteArrayInputStream(validPng()))
        val destination = context.filesDir.resolve("meal-photos/${staged.storageKey}").apply { writeBytes(byteArrayOf(7, 7, 7)) }
        try {
            assertTrue(runCatching { store.promote(staged) }.isFailure)
            assertEquals(listOf<Byte>(7, 7, 7), destination.readBytes().toList())
        } finally { store.discard(staged); context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun finalizeRejectsTamperedStagingFileHash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context)
        try {
            val payload = validPng()
            val descriptor = MealPhotoBackupContainerV2.AttachmentDescriptor(
                mealRef = "a".repeat(32), mimeType = "image/png", byteLength = payload.size.toLong(),
                sha256 = java.security.MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) },
            )
            val temp = store.createPayloadTemp(descriptor.byteLength).apply { writeBytes(payload.clone().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }) }
            assertTrue(runCatching { store.finalizePayloadTemp(temp, descriptor) }.isFailure)
            assertFalse(temp.exists())
        } finally { context.filesDir.resolve("meal-photos").deleteRecursively() }
    }

    @Test
    fun orphanReconcilerFailsClosedWhenStagingPathCannotBeEnumerated() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val root = context.filesDir.resolve("meal-photos")
        val store = MealPhotoFileStore(context)
        try {
            assertTrue(root.mkdirs())
            val protectedOrphan = root.resolve("${"b".repeat(32)}.jpg").apply { writeBytes(byteArrayOf(7)); setLastModified(1L) }
            val invalidStagingPath = root.resolve(".staging")
            invalidStagingPath.writeBytes(byteArrayOf(9))
            assertTrue(invalidStagingPath.isFile)

            val failure = runCatching { store.reconcileOrphans(emptyList(), System.currentTimeMillis()) }.exceptionOrNull()

            assertEquals("MEAL_PHOTO_STAGING_SCAN_UNAVAILABLE", failure?.message)
            assertTrue("Uncertainty must not be reported as a clean scan or delete unrelated files", protectedOrphan.exists())
            assertTrue(invalidStagingPath.isFile)
        } finally { root.deleteRecursively() }
    }

    @Test
    fun orphanReconcilerDeletesOnlyOldOwnedUnreferencedFilesAndReportsMissingRows() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = MealPhotoFileStore(context)
        val root = context.filesDir.resolve("meal-photos").apply { mkdirs() }
        val staging = root.resolve(".staging").apply { mkdirs() }
        try {
            val keepKey = "a".repeat(32) + ".png"
            val corruptKey = "d".repeat(32) + ".png"
            val orphanKey = "b".repeat(32) + ".jpg"
            val goodBytes = byteArrayOf(1)
            val goodHash = java.security.MessageDigest.getInstance("SHA-256").digest(goodBytes).joinToString("") { "%02x".format(it) }
            val keep = root.resolve(keepKey).apply { writeBytes(goodBytes); setLastModified(1L) }
            val corrupt = root.resolve(corruptKey).apply { writeBytes(byteArrayOf(9)); setLastModified(1L) }
            val orphan = root.resolve(orphanKey).apply { writeBytes(byteArrayOf(2)); setLastModified(1L) }
            val stagedOld = staging.resolve("12345678-1234-1234-1234-123456789abc").apply { writeBytes(byteArrayOf(3)); setLastModified(1L) }
            val unrecognized = root.resolve("user-file.txt").apply { writeBytes(byteArrayOf(4)); setLastModified(1L) }
            fun attachment(key: String, length: Long, hash: String) = MealPhotoAttachment("attachment-$key", 1, key, "image/png", length, hash, 1L)
            val missingKey = "c".repeat(32) + ".png"
            val references = listOf(attachment(keepKey, 1, goodHash), attachment(corruptKey, 1, "0".repeat(64)), attachment(missingKey, 1, goodHash))
            val report = store.reconcileOrphans(references, System.currentTimeMillis())
            assertTrue(keep.exists())
            assertTrue(corrupt.exists())
            assertFalse(orphan.exists())
            assertFalse(stagedOld.exists())
            assertTrue(unrecognized.exists())
            assertEquals(listOf(missingKey), report.missingReferencedKeys)
            assertEquals(listOf(corruptKey), report.invalidReferencedKeys)
            assertEquals(3, report.checkedReferenceCount)
            assertEquals(0, report.failedStagingDeletes)
            assertEquals(0, report.failedOrphanDeletes)
            assertEquals(1, report.deletedOrphanFiles)
            assertEquals(1, report.deletedStagingFiles)
        } finally { root.deleteRecursively() }
    }

    private fun newDatabase(): OmniDatabase = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OmniDatabase::class.java).allowMainThreadQueries().build()
    private fun meal() = MealEntity(title = "synthetic meal", note = "", mealType = "午餐", occurredAtEpochMillis = 1_700_000_000_000, localDate = "2023-11-14", timeZoneId = "UTC")
    private fun validPng(): ByteArray = ByteArrayOutputStream().use { output ->
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        try { bitmap.compress(Bitmap.CompressFormat.PNG, 100, output) } finally { bitmap.recycle() }
        output.toByteArray()
    }
}
