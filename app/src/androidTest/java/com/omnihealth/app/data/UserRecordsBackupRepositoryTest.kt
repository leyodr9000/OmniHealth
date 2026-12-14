package com.omnihealth.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UserRecordsBackupRepositoryTest {
    @Test
    fun snapshotUsesOneUserScopeAndExcludesHealthConnectCopiesAndSyncState() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            val repository = UserRecordsBackupRepository(database)
            val snapshot = repository.snapshot(createdAtEpochMillis = 1_700_000_000_000L)

            assertEquals(1, snapshot.meals.size)
            assertEquals(1, snapshot.hydration.size)
            assertEquals(1, snapshot.weights.size)
            assertEquals(1, snapshot.moods.size)
            assertEquals(1, snapshot.heartRates.size)
            assertEquals(1, snapshot.steps.size)
            assertEquals("LOCAL_SENSOR", snapshot.steps.single().source)
            assertEquals(1, snapshot.sleep.size)
            assertEquals(1, snapshot.trainingSessions.size)
            assertEquals("MANUAL", snapshot.sleep.single().source)
            val decoded = UserRecordsBackupCodecV1.decode(UserRecordsBackupCodecV1.encode(snapshot))
            assertEquals(snapshot, decoded)
            assertEquals("SUCCESS", database.healthConnectSyncStateDao().get("STEPS", DATE)?.status)
        } finally {
            database.close()
        }
    }

    @Test
    fun replacementPreservesProviderCachesAndSyncMetadataWhileReplacingUserRows() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            val repository = UserRecordsBackupRepository(database)
            val replacement = backup(
                meals = listOf(MealRecordV1("replacement", "", "午餐", 1_700_000_100_000, DATE, "UTC", null, "NOT_ESTIMATED")),
                hydration = listOf(HydrationRecordV1(500, 1_700_000_102_000, DATE, "UTC", "MANUAL")),
                weights = listOf(WeightRecordV1(70.0, 1_700_000_103_000, DATE, "UTC", "MANUAL")),
                moods = listOf(MoodRecordV1(4, "fine", 1_700_000_104_000, DATE, "UTC", "MANUAL")),
                heartRates = listOf(HeartRateRecordV1(80, 1_700_000_105_000, DATE, "UTC", "MANUAL")),
                steps = listOf(StepsRecordV1(900, 1_700_000_101_000, DATE, "UTC", "LOCAL_SENSOR")),
                sleep = listOf(SleepRecordV1(1_700_000_000_000, 1_700_010_800_000, 180, DATE, "UTC", "MANUAL")),
                trainingSessions = listOf(TrainingRecordV1("Replacement", 1_700_000_000_000, 1_700_000_060_000, 60, null, 0, DATE, "UTC", "MANUAL_TIMER")),
            )

            repository.replaceUserRecords(replacement)

            assertEquals("replacement", database.mealDao().observeByDate(DATE).first().single().title)
            assertEquals(500, database.hydrationDao().observeByDate(DATE).first().single().volumeMl)
            assertEquals(70.0, database.weightDao().observeByDate(DATE).first().single().weightKg, 0.0)
            assertEquals(4, database.moodDao().observeByDate(DATE).first().single().moodLevel)
            assertEquals(80, database.heartRateDao().observeByDate(DATE).first().single().beatsPerMinute)
            assertEquals(900L, database.stepCountDao().observeByDate(DATE).first().single { it.source == "LOCAL_SENSOR" }.steps)
            assertEquals(1, database.stepCountDao().observeByDate(DATE).first().count { it.source == "HEALTH_CONNECT" })
            assertEquals(listOf("hc-step-id"), database.healthConnectStepDao().observeByDate(DATE).first().map { it.sourceRecordId })
            val sleep = database.sleepDao().observeByDate(DATE).first()
            assertEquals(setOf("MANUAL", "HEALTH_CONNECT"), sleep.map { it.source }.toSet())
            assertEquals("Replacement", database.trainingDao().observeByDate(DATE).first().single { it.source == "MANUAL_TIMER" }.title)
            assertEquals("SUCCESS", database.healthConnectSyncStateDao().get("STEPS", DATE)?.status)
        } finally {
            database.close()
        }
    }

    @Test
    fun failedReplacementRollsBackDeletedUserRowsAndLeavesProviderRowsUntouched() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            // Force a real failure after the meal replacement, even with early duplicate checks.
            database.openHelper.writableDatabase.execSQL(
                """CREATE TRIGGER fail_step_restore BEFORE INSERT ON step_count_entries
                    BEGIN SELECT RAISE(ABORT, 'injected_step_failure'); END"""
            )
            val validSteps = listOf(
                StepsRecordV1(10, 1_700_000_100_000, DATE, "UTC", "LOCAL_SENSOR"),
            )
            val invalidForDatabase = backup(
                meals = listOf(MealRecordV1("must rollback", "", "晚餐", 1_700_000_100_000, DATE, "UTC", null, "NOT_ESTIMATED")),
                steps = validSteps,
            )
            val failure = runCatching { UserRecordsBackupRepository(database).replaceUserRecords(invalidForDatabase) }.exceptionOrNull()
            assertTrue("Must reach the injected write failure", failure?.message?.contains("injected_step_failure") == true)

            assertEquals("before", database.mealDao().observeByDate(DATE).first().single().title)
            assertEquals(321L, database.stepCountDao().observeByDate(DATE).first().single { it.source == "LOCAL_SENSOR" }.steps)
            assertEquals(1, database.stepCountDao().observeByDate(DATE).first().count { it.source == "HEALTH_CONNECT" })
            assertEquals(listOf("hc-step-id"), database.healthConnectStepDao().observeByDate(DATE).first().map { it.sourceRecordId })
            assertEquals("SUCCESS", database.healthConnectSyncStateDao().get("STEPS", DATE)?.status)
        } finally {
            database.close()
        }
    }

    @Test
    fun rejectsMultipleActiveSessionsBeforeMutatingExistingRecords() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            val activeSessions = listOf(
                TrainingRecordV1("Active one", 1_700_000_100_000, null, null, null, 0, DATE, "UTC", "MANUAL_TIMER"),
                TrainingRecordV1("Active two", 1_700_000_200_000, null, null, null, 0, DATE, "UTC", "MANUAL_TIMER"),
            )
            val failure = runCatching {
                UserRecordsBackupRepository(database).replaceUserRecords(backup(trainingSessions = activeSessions))
            }.exceptionOrNull()
            assertTrue("Only one active training session is supported", failure != null)
            assertEquals("before", database.mealDao().observeByDate(DATE).first().single().title)
        } finally {
            database.close()
        }
    }

    @Test
    fun emptyBackupClearsOnlyUserScopeAndPreservesProviderData() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            UserRecordsBackupRepository(database).replaceUserRecords(backup())
            assertTrue(database.mealDao().observeByDate(DATE).first().isEmpty())
            assertTrue(database.hydrationDao().observeByDate(DATE).first().isEmpty())
            assertTrue(database.stepCountDao().observeByDate(DATE).first().any { it.source == "HEALTH_CONNECT" })
            assertEquals(listOf("hc-step-id"), database.healthConnectStepDao().observeByDate(DATE).first().map { it.sourceRecordId })
            assertEquals("SUCCESS", database.healthConnectSyncStateDao().get("STEPS", DATE)?.status)
            assertEquals("HEALTH_CONNECT", database.sleepDao().observeByDate(DATE).first().single().source)
        } finally {
            database.close()
        }
    }

    @Test
    fun repeatedRestoreReplacesScopeWithoutAccumulationAndGeneratesNewIds() = runBlocking {
        val database = newDatabase()
        try {
            val incoming = backup(meals = listOf(MealRecordV1("repeat", "", "午餐", 1_700_000_100_000, DATE, "UTC", null, "NOT_ESTIMATED")))
            val repository = UserRecordsBackupRepository(database)
            repository.replaceUserRecords(incoming)
            val first = database.mealDao().observeByDate(DATE).first().single()
            repository.replaceUserRecords(incoming)
            val second = database.mealDao().observeByDate(DATE).first().single()
            assertEquals(1, database.mealDao().observeByDate(DATE).first().size)
            assertTrue(first.id != second.id)
            assertEquals("repeat", second.title)
        } finally {
            database.close()
        }
    }

    @Test
    fun rejectsActiveSessionConflictWithOutOfScopeActiveTrainingAndRollsBack() = runBlocking {
        val database = newDatabase()
        try {
            seedMixedSources(database)
            database.trainingDao().insert(TrainingSession(
                title = "External active", startedAtEpochMillis = 1_700_000_100_000, localDate = DATE,
                timeZoneId = "UTC", source = "EXTERNAL",
            ))
            val incoming = backup(trainingSessions = listOf(
                TrainingRecordV1("Backup active", 1_700_000_200_000, null, null, null, 0, DATE, "UTC", "MANUAL_TIMER"),
            ))

            val failure = runCatching { UserRecordsBackupRepository(database).replaceUserRecords(incoming) }.exceptionOrNull()
            assertTrue("Out-of-scope active session must block another active session", failure != null)
            assertEquals("before", database.mealDao().observeByDate(DATE).first().single().title)
            assertEquals("External active", database.trainingDao().observeByDate(DATE).first().single { it.source == "EXTERNAL" }.title)
            assertEquals("Before", database.trainingDao().observeByDate(DATE).first().single { it.source == "MANUAL_TIMER" }.title)
        } finally {
            database.close()
        }
    }

    private suspend fun seedMixedSources(database: OmniDatabase) {
        database.mealDao().insert(MealEntity(title = "before", note = "", mealType = "午餐", occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC"))
        database.hydrationDao().insert(HydrationEntry(volumeMl = 250, occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC"))
        database.weightDao().insert(WeightEntry(weightKg = 62.5, occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC"))
        database.moodDao().insert(MoodEntry(moodLevel = 3, note = "", occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC"))
        database.heartRateDao().insert(HeartRateEntry(beatsPerMinute = 72, occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC"))
        database.trainingDao().insert(TrainingSession(title = "Before", startedAtEpochMillis = 1_700_000_000_000, endedAtEpochMillis = 1_700_000_060_000, durationSeconds = 60, localDate = DATE, timeZoneId = "UTC"))
        database.stepCountDao().upsert(StepCountEntry(steps = 321, occurredAtEpochMillis = 1_700_000_000_000, localDate = DATE, timeZoneId = "UTC", source = "LOCAL_SENSOR"))
        database.stepCountDao().upsert(StepCountEntry(steps = 654, occurredAtEpochMillis = 1_700_000_000_100, localDate = DATE, timeZoneId = "UTC", source = "HEALTH_CONNECT"))
        database.healthConnectStepDao().upsertAll(listOf(HealthConnectStepEntry(sourceRecordId = "hc-step-id", steps = 654, startAtEpochMillis = 1_700_000_000_000, endAtEpochMillis = 1_700_000_000_100, localDate = DATE, timeZoneId = "UTC")))
        database.sleepDao().insert(SleepEntry(startAtEpochMillis = 1_700_000_000_000, endAtEpochMillis = 1_700_010_800_000, durationMinutes = 180, sleepDate = DATE, timeZoneId = "UTC", source = "MANUAL"))
        database.sleepDao().insert(SleepEntry(startAtEpochMillis = 1_700_020_000_000, endAtEpochMillis = 1_700_030_800_000, durationMinutes = 180, sleepDate = DATE, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep-id"))
        database.healthConnectSyncStateDao().upsert(HealthConnectSyncState(recordType = "STEPS", localDate = DATE, lastAttemptAtEpochMillis = 1_700_000_000_000, lastSuccessfulSyncAtEpochMillis = 1_700_000_000_000, status = "SUCCESS", recordCount = 1))
    }

    private fun backup(
        meals: List<MealRecordV1> = emptyList(),
        hydration: List<HydrationRecordV1> = emptyList(),
        weights: List<WeightRecordV1> = emptyList(),
        moods: List<MoodRecordV1> = emptyList(),
        heartRates: List<HeartRateRecordV1> = emptyList(),
        steps: List<StepsRecordV1> = emptyList(),
        sleep: List<SleepRecordV1> = emptyList(),
        trainingSessions: List<TrainingRecordV1> = emptyList(),
    ) = UserRecordsBackupV1(
        createdAtEpochMillis = 1_700_000_500_000,
        meals = meals,
        hydration = hydration,
        weights = weights,
        moods = moods,
        heartRates = heartRates,
        steps = steps,
        sleep = sleep,
        trainingSessions = trainingSessions,
    )

    private fun newDatabase(): OmniDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), OmniDatabase::class.java,
    ).allowMainThreadQueries().build()

    private companion object {
        const val DATE = "2023-11-14"
    }
}
