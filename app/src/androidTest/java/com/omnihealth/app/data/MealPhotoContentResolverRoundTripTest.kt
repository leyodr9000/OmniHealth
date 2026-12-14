package com.omnihealth.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Exercises production export/parse/restore through Android ContentResolver URI streams. */
class MealPhotoContentResolverRoundTripTest {
    @Test
    fun resolverUriExportImportAndRestoreRoundTrip() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val resolver = context.contentResolver
        val sourceDb = newDatabase(context)
        val targetDb = newDatabase(context)
        val isolatedStorageDirectory = context.cacheDir.resolve("photo-uri-roundtrip-storage")
        isolatedStorageDirectory.deleteRecursively()
        val fileStore = MealPhotoFileStore(context, storageDirectory = isolatedStorageDirectory)
        val sourcePhotoRepository = MealPhotoRepository(sourceDb, fileStore)
        try {
            val mealId = sourceDb.mealDao().insert(
                MealEntity(title = "resolver round trip", note = "provider stream", mealType = "午餐", occurredAtEpochMillis = 1_700_000_000_000, localDate = "2023-11-14", timeZoneId = "UTC"),
            )
            val image = validPng()
            sourcePhotoRepository.attachPhoto(mealId, image.inputStream())
            MealPhotoBackupExportWriter.write(
                snapshot = { MealPhotoBackupExportRepository(sourceDb, fileStore, UserRecordsBackupRepository(sourceDb)).snapshot() },
                openOutput = { resolver.openOutputStream(RoundTripContentProvider.URI, "wt") },
            )
            assertTrue(context.cacheDir.resolve(RoundTripContentProvider.FILE_NAME).isFile)

            val archive = requireNotNull(resolver.openInputStream(RoundTripContentProvider.URI)).use { input ->
                MealPhotoBackupContainerV2.readToStagingAndClose(input, fileStore)
            }
            try {
                assertEquals(1, archive.backup.meals.size)
                assertEquals("resolver round trip", archive.backup.meals.single().title)
                assertEquals(1, archive.parsed.attachments.size)
                assertEquals(image.size.toLong(), archive.parsed.attachments.single().byteLength)
                MealPhotoBackupRestoreRepository(targetDb, fileStore, UserRecordsBackupRepository(targetDb)).restore(archive)

                assertEquals("resolver round trip", targetDb.mealDao().getAllForBackup().single().title)
                val restored = targetDb.mealPhotoAttachmentDao().getAll().single()
                assertTrue(fileStore.verify(restored.storageKey, restored.byteLength, restored.sha256))
                assertArrayEquals(image, fileStore.open(restored.storageKey).use { it.readBytes() })
            } finally {
                archive.discardPreview(fileStore)
            }
        } finally {
            sourceDb.close()
            targetDb.close()
            context.cacheDir.resolve(RoundTripContentProvider.FILE_NAME).delete()
            isolatedStorageDirectory.deleteRecursively()
        }
    }

    private fun newDatabase(context: Context): OmniDatabase =
        Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java).allowMainThreadQueries().build()

    private fun validPng(): ByteArray = java.io.ByteArrayOutputStream().use { output ->
        val bitmap = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        try { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output) } finally { bitmap.recycle() }
        output.toByteArray()
    }
}
