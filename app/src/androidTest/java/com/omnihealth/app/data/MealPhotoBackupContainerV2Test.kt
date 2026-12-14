package com.omnihealth.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPhotoBackupContainerV2Test {
    @Test
    fun roundTripsBoundedFramingAndChecksPortableMealReference() {
        val payload = PNG + byteArrayOf(1, 2, 3, 4)
        val (recordsJson, mealRef) = portableRecords()
        val descriptor = descriptor(payload, mealRef)
        val archive = ByteArrayOutputStream()
        MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor) { ByteArrayInputStream(payload) }), archive)
        val restored = ByteArrayOutputStream()
        val parsed = MealPhotoBackupContainerV2.readFrom(ByteArrayInputStream(archive.toByteArray())) { index, metadata ->
            assertEquals(0, index)
            assertEquals(0, metadata.payloadIndex)
            assertEquals(descriptor.mealRef, metadata.mealRef)
            restored
        }
        assertEquals(listOf(mealRef), parsed.mealRefs)
        assertEquals(payload.toList(), restored.toByteArray().toList())
        assertEquals(1, MealPhotoBackupContainerV2.decodePortableRecords(parsed.recordsJson, parsed.attachments).first.meals.size)
    }

    @Test
    fun payloadCopyMakesProgressWhenStreamReturnsZeroOnce() {
        val payload = PNG + byteArrayOf(3, 4, 5)
        val (recordsJson, mealRef) = portableRecords()
        var writeZero = true
        val source = object : ByteArrayInputStream(payload) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (writeZero) { writeZero = false; return 0 }
                return super.read(buffer, offset, length)
            }
        }
        val archive = ByteArrayOutputStream()
        val descriptor = descriptor(payload, mealRef)
        MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor) { source }), archive)

        var readZero = true
        val container = object : ByteArrayInputStream(archive.toByteArray()) {
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (readZero) { readZero = false; return 0 }
                return super.read(buffer, offset, length)
            }
        }
        val restored = ByteArrayOutputStream()
        MealPhotoBackupContainerV2.readFrom(container) { _, _ -> restored }
        assertEquals(payload.toList(), restored.toByteArray().toList())
    }

    @Test
    fun rejectsTruncationTrailingBytesHashMismatchAndDanglingMealReference() {
        val payload = PNG + byteArrayOf(9)
        val (recordsJson, mealRef) = portableRecords()
        val archive = encode(payload, mealRef, recordsJson)
        assertFailure("PHOTO_BACKUP_TRAILING_DATA") {
            MealPhotoBackupContainerV2.readFrom(ByteArrayInputStream(archive + byteArrayOf(0))) { _, _ -> ByteArrayOutputStream() }
        }
        assertFailure("PHOTO_BACKUP_HASH_MISMATCH") {
            val bad = payload.clone().also { it[it.lastIndex] = 8 }
            val descriptor = descriptor(payload, mealRef)
            val bytes = ByteArrayOutputStream()
            MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor) { ByteArrayInputStream(bad) }), bytes)
        }
        assertFailure("PHOTO_BACKUP_PAYLOAD_TRUNCATED") {
            MealPhotoBackupContainerV2.readFrom(ByteArrayInputStream(archive.copyOf(archive.size - 2))) { _, _ -> ByteArrayOutputStream() }
        }
        assertFailure("PHOTO_BACKUP_DANGLING_MEAL_REF") {
            MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor(payload, "f".repeat(32))) { ByteArrayInputStream(payload) }), ByteArrayOutputStream())
        }
    }

    @Test
    fun rejectsManifestStringFieldsWithNumericJsonTypes() {
        val manifest = """{"format":"${UserRecordsBackupCodecV1.FORMAT}","formatVersion":2,"attachments":[{"mealRef":"${"a".repeat(32)}","mimeType":1,"byteLength":9,"sha256":"${"b".repeat(64)}","payloadIndex":0}]}"""
        assertFailure("PHOTO_BACKUP_INVALID_FIELD_TYPE") { MealPhotoBackupContainerV2.parseManifest(manifest) }
    }

    @Test
    fun rejectsNonStringPortableMealRefEvenWhenJsonGetterCouldCoerce() {
        val (recordsJson, mealRef) = portableRecords()
        val malformed = recordsJson.replace("\"mealRef\":\"$mealRef\"", "\"mealRef\":1")
        assertFailure("PHOTO_BACKUP_MEAL_REF_MISSING_OR_INVALID_TYPE") {
            MealPhotoBackupContainerV2.decodePortableRecords(malformed, emptyList())
        }
    }

    @Test
    fun rejectsOversizedPayloadAndInvalidMealReference() {
        val (recordsJson, mealRef) = portableRecords()
        assertFailure("PHOTO_BACKUP_INVALID_PAYLOAD_LENGTH") {
            MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(
                MealPhotoBackupContainerV2.AttachmentDescriptor(mealRef, "image/png", MealPhotoBackupContainerV2.MAX_ATTACHMENT_BYTES + 1L, "a".repeat(64)),
            ) { ByteArrayInputStream(byteArrayOf()) }), ByteArrayOutputStream())
        }
        assertFailure("PHOTO_BACKUP_INVALID_MEAL_REF") {
            MealPhotoBackupContainerV2.writeTo(recordsJson, listOf(MealPhotoBackupContainerV2.PayloadSource(
                descriptor(PNG + byteArrayOf(1), "../bad"),
            ) { ByteArrayInputStream(PNG + byteArrayOf(1)) }), ByteArrayOutputStream())
        }
    }

    private fun portableRecords(): Pair<String, String> {
        val portable = MealPhotoBackupContainerV2.createPortableRecords(backup())
        return portable.json to portable.mealRefs.single()
    }

    private fun backup() = UserRecordsBackupV1(
        createdAtEpochMillis = 1,
        meals = listOf(MealRecordV1("lunch", "", "午餐", 1, "1970-01-01", "UTC", null, "NOT_ESTIMATED")),
        hydration = emptyList(), weights = emptyList(), moods = emptyList(), heartRates = emptyList(), steps = emptyList(), sleep = emptyList(), trainingSessions = emptyList(),
    )

    private fun encode(payload: ByteArray, mealRef: String, records: String): ByteArray = ByteArrayOutputStream().also { output ->
        val descriptor = descriptor(payload, mealRef)
        MealPhotoBackupContainerV2.writeTo(records, listOf(MealPhotoBackupContainerV2.PayloadSource(descriptor) { ByteArrayInputStream(payload) }), output)
    }.toByteArray()

    private fun descriptor(payload: ByteArray, mealRef: String) = MealPhotoBackupContainerV2.AttachmentDescriptor(
        mealRef = mealRef,
        mimeType = "image/png",
        byteLength = payload.size.toLong(),
        sha256 = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) },
    )

    private fun assertFailure(message: String, block: () -> Unit) {
        val error = runCatching(block).exceptionOrNull()
        assertTrue("Expected $message, got $error", error is IllegalArgumentException || error is java.io.EOFException)
        assertEquals(message, error?.message)
    }

    private companion object {
        val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
    }
}
