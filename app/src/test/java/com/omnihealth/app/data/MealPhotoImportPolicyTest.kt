package com.omnihealth.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPhotoImportPolicyTest {
    @Test
    fun copiesPngIncrementallyAndRecordsSizeHashAndOpaqueStorageKey() {
        val bytes = PNG_SIGNATURE + byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        val photo = MealPhotoImportPolicy.copyAndValidate(ByteArrayInputStream(bytes), output)
        assertEquals(bytes.toList(), output.toByteArray().toList())
        assertEquals(bytes.size.toLong(), photo.byteLength)
        assertEquals("image/png", photo.mimeType)
        assertEquals(64, photo.sha256.length)
        assertTrue(photo.storageKey.matches(Regex("^[0-9a-f]{32}\\.png$")))
        MealPhotoImportPolicy.validateMetadata(photo.mimeType, photo.byteLength, photo.sha256, photo.storageKey)
    }

    @Test
    fun rejectsEmptyBadSignatureAndOverflowWithoutAcceptingExternalPath() {
        assertFailure("MEAL_PHOTO_EMPTY") { MealPhotoImportPolicy.copyAndValidate(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream()) }
        assertFailure("MEAL_PHOTO_UNSUPPORTED_FORMAT") { MealPhotoImportPolicy.copyAndValidate(ByteArrayInputStream("not image".toByteArray()), ByteArrayOutputStream()) }
        val tooLarge = ByteArray(MealPhotoImportPolicy.MAX_PHOTO_BYTES + 1).also { PNG_SIGNATURE.copyInto(it) }
        assertFailure("MEAL_PHOTO_TOO_LARGE") { MealPhotoImportPolicy.copyAndValidate(ByteArrayInputStream(tooLarge), ByteArrayOutputStream()) }
        assertFailure("MEAL_PHOTO_INVALID_STORAGE_KEY") { MealPhotoImportPolicy.validateStorageKey("../escape.png") }
        assertFailure("MEAL_PHOTO_INVALID_STORAGE_KEY") { MealPhotoImportPolicy.validateStorageKey("C:\\escape.jpg") }
    }

    private fun assertFailure(message: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("Expected $message, got $error", error is IllegalArgumentException && error.message == message)
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    }
}
