package com.omnihealth.app.data

import java.io.ByteArrayOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRecordsBackupV1Test {
    @Test
    fun roundTripsAllUserRecordCollectionsAndMetadata() {
        val backup = sample()
        val json = UserRecordsBackupCodecV1.encode(backup)
        val root = JSONObject(json)

        assertEquals(UserRecordsBackupCodecV1.FORMAT, root.getString("format"))
        assertEquals(UserRecordsBackupCodecV1.FORMAT_VERSION, root.getInt("formatVersion"))
        assertEquals(UserRecordsBackupCodecV1.ROOM_SCHEMA_VERSION, root.getInt("schemaVersion"))
        assertEquals("user_records_without_health_connect_cache", root.getString("scope"))
        val counts = root.getJSONObject("counts")
        assertEquals(1, counts.getInt("meals"))
        assertEquals(1, counts.getInt("hydration"))
        assertEquals(1, counts.getInt("weights"))
        assertEquals(1, counts.getInt("moods"))
        assertEquals(1, counts.getInt("heartRates"))
        assertEquals(1, counts.getInt("steps"))
        assertEquals(1, counts.getInt("sleep"))
        assertEquals(1, counts.getInt("trainingSessions"))
        val records = root.getJSONObject("records")
        assertTrue(records.getJSONArray("meals").getJSONObject(0).isNull("caloriesKcal"))
        assertEquals(false, records.getJSONArray("meals").getJSONObject(0).has("id"))
        assertEquals(false, root.toString().contains("healthConnectSyncStates"))
        assertEquals(false, root.toString().contains("healthConnectSteps"))
        assertEquals(false, root.toString().contains("sourceRecordId"))
        assertEquals(backup, UserRecordsBackupCodecV1.decode(json))
    }

    @Test
    fun streamingWriterMatchesStringCodecAndMeasuresUtf8Bytes() {
        val backup = sample()
        val encoded = UserRecordsBackupCodecV1.encode(backup)
        val output = ByteArrayOutputStream()
        UserRecordsBackupCodecV1.writeTo(backup, output)
        assertEquals(encoded, output.toString(Charsets.UTF_8.name()))
        assertEquals(encoded.toByteArray(Charsets.UTF_8).size, UserRecordsBackupCodecV1.measureUtf8Bytes(backup))
    }

    @Test
    fun rejectsWrongFormatAndUnsupportedVersions() {
        val original = JSONObject(UserRecordsBackupCodecV1.encode(sample()))
        val wrongFormat = JSONObject(original.toString()).put("format", "other")
        val wrongVersion = JSONObject(original.toString()).put("formatVersion", 2)
        val wrongSchema = JSONObject(original.toString()).put("schemaVersion", 11)

        assertRejected(wrongFormat.toString())
        assertRejected(wrongVersion.toString())
        assertRejected(wrongSchema.toString())
    }

    @Test
    fun rejectsPayloadsContainingUnrecognizedCacheCollections() {
        val root = JSONObject(UserRecordsBackupCodecV1.encode(sample()))
        root.getJSONObject("records").put("healthConnectSyncStates", org.json.JSONArray())
        assertRejected(root.toString())
    }

    @Test
    fun rejectsIncorrectDeclaredRecordCounts() {
        val root = JSONObject(UserRecordsBackupCodecV1.encode(sample()))
        root.getJSONObject("counts").put("meals", 99)
        assertRejected(root.toString())
    }

    @Test
    fun rejectsHealthConnectProvenanceForStepsAndSleepOnExportAndImport() {
        val hcSteps = sample().copy(steps = listOf(sample().steps.single().copy(source = "HEALTH_CONNECT")))
        val hcSleep = sample().copy(sleep = listOf(sample().sleep.single().copy(source = "HEALTH_CONNECT")))
        assertThrowsIllegalArgument { UserRecordsBackupCodecV1.encode(hcSteps) }
        assertThrowsIllegalArgument { UserRecordsBackupCodecV1.encode(hcSleep) }

        val json = UserRecordsBackupCodecV1.encode(sample())
        val stepPayload = JSONObject(json)
        stepPayload.getJSONObject("records").getJSONArray("steps").getJSONObject(0).put("source", "HEALTH_CONNECT")
        assertRejected(stepPayload.toString())

        val sleepPayload = JSONObject(json)
        sleepPayload.getJSONObject("records").getJSONArray("sleep").getJSONObject(0).put("source", "HEALTH_CONNECT")
        assertRejected(sleepPayload.toString())
    }

    @Test
    fun rejectsInvalidRecordValues() {
        val invalid = sample().copy(weights = listOf(sample().weights.single().copy(weightKg = Double.NaN)))
        assertThrowsIllegalArgument { UserRecordsBackupCodecV1.encode(invalid) }
    }

    @Test
    fun rejectsUnknownProvenanceAndMalformedRecordFields() {
        val unknownSource = sample().copy(steps = listOf(sample().steps.single().copy(source = "UNKNOWN_PROVIDER")))
        assertThrowsIllegalArgument { UserRecordsBackupCodecV1.encode(unknownSource) }

        val base = JSONObject(UserRecordsBackupCodecV1.encode(sample()))
        val extraField = JSONObject(base.toString())
        extraField.getJSONObject("records").getJSONArray("trainingSessions").getJSONObject(0).put("secret", "unexpected")
        assertRejected(extraField.toString())

        val missingNullable = JSONObject(base.toString())
        missingNullable.getJSONObject("records").getJSONArray("trainingSessions").getJSONObject(0).remove("pausedAtEpochMillis")
        assertRejected(missingNullable.toString())

        val invalidDate = JSONObject(base.toString())
        invalidDate.getJSONObject("records").getJSONArray("weights").getJSONObject(0).put("localDate", "not-a-date")
        assertRejected(invalidDate.toString())
    }

    private fun assertRejected(json: String) {
        val failure = runCatching { UserRecordsBackupCodecV1.decode(json) }.exceptionOrNull()
        assertTrue("Expected malformed/unsupported backup to be rejected", failure != null)
    }

    private fun assertThrowsIllegalArgument(block: () -> Unit) {
        val failure = runCatching(block).exceptionOrNull()
        assertTrue("Expected IllegalArgumentException", failure is IllegalArgumentException)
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
