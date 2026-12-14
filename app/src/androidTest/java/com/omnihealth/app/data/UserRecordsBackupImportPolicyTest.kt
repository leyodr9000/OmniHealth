package com.omnihealth.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRecordsBackupImportPolicyTest {
    @Test
    fun acceptsValidEncodedBackupAfterStreamingPreflight() {
        val expected = sample()
        val bytes = UserRecordsBackupCodecV1.encode(expected).toByteArray(Charsets.UTF_8)
        assertEquals(expected, UserRecordsBackupImportPolicy.decodeDocument(bytes))
    }

    @Test
    fun acceptsExponentNotationForFiniteWeightNumbers() {
        val valid = UserRecordsBackupCodecV1.encode(sample()).replace("\"weightKg\":62.5", "\"weightKg\":6.25e1")
        val decoded = UserRecordsBackupImportPolicy.decodeDocument(valid.toByteArray(Charsets.UTF_8))
        assertEquals(62.5, decoded.weights.single().weightKg, 0.0)
    }

    @Test
    fun rejectsMalformedUtf8EmptyAndTrailingDocuments() {
        assertRejected(byteArrayOf())
        assertRejected(byteArrayOf(0xC3.toByte(), 0x28))
        val valid = UserRecordsBackupCodecV1.encode(sample())
        assertRejected((valid + " garbage").toByteArray(Charsets.UTF_8))
        assertRejected(valid.dropLast(1).toByteArray(Charsets.UTF_8))
    }

    @Test
    fun rejectsDecimalAndExponentFormsForIntegerFields() {
        val valid = UserRecordsBackupCodecV1.encode(sample())
        assertRejected(valid.replaceFirst("\"createdAtEpochMillis\":1700000000000", "\"createdAtEpochMillis\":1e-400").toByteArray(Charsets.UTF_8))
        assertRejected(valid.replaceFirst("\"formatVersion\":1", "\"formatVersion\":1.0").toByteArray(Charsets.UTF_8))
    }

    @Test
    fun rejectsDuplicateKeysBeforeObjectTreeDecode() {
        val valid = UserRecordsBackupCodecV1.encode(sample())
        val duplicate = valid.replaceFirst("\"format\":", "\"format\":\"other\",\"format\":")
        assertRejected(duplicate.toByteArray(Charsets.UTF_8))
    }

    @Test
    fun rejectsExcessiveDepthAndStringLengthBeforeCodecDecode() {
        val deeplyNested = "[".repeat(UserRecordsBackupImportPolicy.MAX_NESTING_DEPTH + 1) +
            "0" + "]".repeat(UserRecordsBackupImportPolicy.MAX_NESTING_DEPTH + 1)
        assertRejected(deeplyNested.toByteArray(Charsets.UTF_8))

        val valid = UserRecordsBackupCodecV1.encode(sample())
        val longTitle = valid.replace("Lunch", "x".repeat(UserRecordsBackupImportPolicy.MAX_STRING_CHARS + 1))
        assertRejected(longTitle.toByteArray(Charsets.UTF_8))
    }

    @Test
    fun rejectsRecordArrayCountAboveLimitDuringStreamingPreflight() {
        val tooManyItems = buildString {
            append('[')
            repeat(UserRecordsBackupExportPolicy.MAX_RECORDS + 1) { index ->
                if (index > 0) append(',')
                append('0')
            }
            append(']')
        }
        assertRejected(tooManyItems.toByteArray(Charsets.UTF_8))
    }

    private fun assertRejected(bytes: ByteArray) {
        val failure = runCatching { UserRecordsBackupImportPolicy.decodeDocument(bytes) }.exceptionOrNull()
        assertTrue("Expected invalid/unsupported payload to be rejected", failure != null)
    }

    private fun sample() = UserRecordsBackupV1(
        createdAtEpochMillis = 1_700_000_000_000,
        meals = listOf(MealRecordV1("Lunch", "note", "午餐", 1_700_000_001_000, "2023-11-14", "UTC", null, "NOT_ESTIMATED")),
        hydration = listOf(HydrationRecordV1(250, 1_700_000_002_000, "2023-11-14", "UTC", "MANUAL")),
        weights = listOf(WeightRecordV1(62.5, 1_700_000_003_000, "2023-11-14", "UTC", "MANUAL")),
        moods = listOf(MoodRecordV1(3, "okay", 1_700_000_004_000, "2023-11-14", "UTC", "MANUAL")),
        heartRates = listOf(HeartRateRecordV1(72, 1_700_000_005_000, "2023-11-14", "UTC", "MANUAL")),
        steps = listOf(StepsRecordV1(1000, 1_700_000_006_000, "2023-11-14", "UTC", "LOCAL_SENSOR")),
        sleep = listOf(SleepRecordV1(1_700_000_000_000, 1_700_010_800_000, 180, "2023-11-14", "UTC", "MANUAL")),
        trainingSessions = listOf(TrainingRecordV1("Walk", 1_700_000_000_000, 1_700_000_060_000, 60, null, 0, "2023-11-14", "UTC", "MANUAL_TIMER")),
    )
}
