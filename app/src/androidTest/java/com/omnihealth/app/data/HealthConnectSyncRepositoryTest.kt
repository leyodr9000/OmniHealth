package com.omnihealth.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectSyncRepositoryTest {
    @Test
    fun stepSnapshotCommitIsAtomicAndRejectsSupersededGeneration() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-10"
            val oldEntry = step("old-provider-id", date, 3, 1_000)
            val oldSummary = summary(date, 3, 2_000)
            database.healthConnectStepDao().upsertAll(listOf(oldEntry))
            database.stepCountDao().upsert(oldSummary)
            val attempt = repository.recordAttempt("STEPS", date, 10, isCurrent = { true })
            var checks = 0

            val staleFailure = runCatching {
                repository.commitStepsSnapshot(
                    entries = listOf(step("new-provider-id", date, 8, 3_000)),
                    dailyEntry = summary(date, 8, 4_000),
                    date = date,
                    attemptAtEpochMillis = attempt,
                    syncedAtEpochMillis = 20,
                    isCurrent = { ++checks < 4 },
                )
            }.exceptionOrNull()
            assertTrue(staleFailure is kotlinx.coroutines.CancellationException)
            assertEquals(listOf("old-provider-id"), database.healthConnectStepDao().observeByDate(date).first().map { it.sourceRecordId })
            assertEquals(3L, database.stepCountDao().observeByDate(date).first().single().steps)
            assertEquals("RUNNING", database.healthConnectSyncStateDao().get("STEPS", date)?.status)

            assertTrue(repository.commitStepsSnapshot(
                entries = listOf(step("new-provider-id", date, 8, 3_000)),
                dailyEntry = summary(date, 8, 4_000),
                date = date,
                attemptAtEpochMillis = attempt,
                syncedAtEpochMillis = 30,
                isCurrent = { true },
            ))
            assertEquals(listOf("new-provider-id"), database.healthConnectStepDao().observeByDate(date).first().map { it.sourceRecordId })
            assertEquals(8L, database.stepCountDao().observeByDate(date).first().single().steps)
            assertEquals("SUCCESS", database.healthConnectSyncStateDao().get("STEPS", date)?.status)
            assertEquals(30L, database.healthConnectSyncStateDao().get("STEPS", date)?.lastSuccessfulSyncAtEpochMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun processRecoveryRunsOnceAndDoesNotCancelLaterInProcessAttempt() = runBlocking {
        val database = newDatabase()
        try {
            val dao = database.healthConnectSyncStateDao()
            val repository = HealthConnectSyncRepository(database)
            val gate = HealthConnectSyncRecoveryGate()
            val date = "2026-12-11"
            repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            gate.recoverOnce { repository.cancelInterruptedAttempts() }
            assertEquals("CANCELLED", dao.get("STEPS", date)?.status)

            var recordedBeforeReturn: Long? = null
            val current = repository.recordAttempt("STEPS", date, 200, isCurrent = { true }, onRecorded = { recordedBeforeReturn = it })
            assertEquals(current, recordedBeforeReturn)
            gate.recoverOnce { repository.cancelInterruptedAttempts() }
            assertEquals("RUNNING", dao.get("STEPS", date)?.status)
            assertEquals(current, dao.get("STEPS", date)?.lastAttemptAtEpochMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun interruptedAndSupersededAttemptsCannotOverwriteNewerSyncState() = runBlocking {
        val database = newDatabase()
        try {
            val dao = database.healthConnectSyncStateDao()
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-11"
            val old = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            assertEquals(1, dao.recordSuccessIfAttemptMatches("STEPS", date, old, 110, 4))
            val latest = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            assertTrue(latest > old)

            repository.recordFailure("STEPS", date, old, "OldRequestFailure")
            var state = dao.get("STEPS", date)
            assertEquals("RUNNING", state?.status)
            assertEquals(latest, state?.lastAttemptAtEpochMillis)
            assertEquals(110L, state?.lastSuccessfulSyncAtEpochMillis)

            repository.cancelInterruptedAttempts()
            state = dao.get("STEPS", date)
            assertEquals("CANCELLED", state?.status)
            assertEquals("INTERRUPTED", state?.errorType)
            assertEquals(110L, state?.lastSuccessfulSyncAtEpochMillis)
            val staleAttemptFailure = runCatching {
                repository.recordAttempt("STEPS", date, 120, isCurrent = { false })
            }.exceptionOrNull()
            assertTrue(staleAttemptFailure is kotlinx.coroutines.CancellationException)
            assertEquals("CANCELLED", dao.get("STEPS", date)?.status)
        } finally {
            database.close()
        }
    }

    @Test
    fun staleAttemptCannotCommitSnapshotOrMarkNewAttemptSuccessful() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dao = database.healthConnectSyncStateDao()
            val date = "2026-12-11"
            database.healthConnectStepDao().upsertAll(listOf(step("old", date, 4, 10)))
            database.stepCountDao().upsert(summary(date, 4, 20))
            val old = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            val latest = repository.recordAttempt("STEPS", date, 200, isCurrent = { true })

            assertFalse(repository.commitStepsSnapshot(
                entries = listOf(step("stale", date, 99, 30)),
                dailyEntry = summary(date, 99, 40),
                date = date,
                attemptAtEpochMillis = old,
                syncedAtEpochMillis = 300,
                isCurrent = { true },
            ))
            repository.recordFailure("STEPS", date, old, "OldRequestFailure")
            assertEquals(listOf("old"), database.healthConnectStepDao().observeByDate(date).first().map { it.sourceRecordId })
            assertEquals(4L, database.stepCountDao().observeByDate(date).first().single().steps)
            assertEquals("RUNNING", dao.get("STEPS", date)?.status)
            assertEquals(latest, dao.get("STEPS", date)?.lastAttemptAtEpochMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun staleSleepAttemptCannotReplaceProviderOrManualSnapshot() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dao = database.healthConnectSyncStateDao()
            val date = "2026-12-11"
            val manual = SleepEntry(startAtEpochMillis = 10, endAtEpochMillis = 3_610_000, durationMinutes = 60, sleepDate = date, timeZoneId = "UTC")
            val provider = SleepEntry(startAtEpochMillis = 20, endAtEpochMillis = 7_220_000, durationMinutes = 120, sleepDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "old-provider")
            database.sleepDao().insert(manual)
            database.sleepDao().insert(provider)
            val old = repository.recordAttempt("SLEEP", date, 100, isCurrent = { true })
            val latest = repository.recordAttempt("SLEEP", date, 200, isCurrent = { true })

            assertFalse(repository.commitSleepSnapshot(
                date,
                listOf(SleepEntry(startAtEpochMillis = 30, endAtEpochMillis = 10_830_000, durationMinutes = 180, sleepDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "stale")),
                old,
                300,
                isCurrent = { true },
            ))
            assertEquals(1, database.sleepDao().observeByDate(date).first().count { it.source == "MANUAL" })
            assertEquals(listOf("old-provider"), database.sleepDao().observeByDate(date).first().filter { it.source == "HEALTH_CONNECT" }.map { it.sourceRecordId })
            assertEquals("RUNNING", dao.get("SLEEP", date)?.status)
            assertEquals(latest, dao.get("SLEEP", date)?.lastAttemptAtEpochMillis)
        } finally {
            database.close()
        }
    }

    @Test
    fun successfulDateRefreshRemovesOldZoneRowsOutsideCurrentInstantWindow() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-11"
            val adjacentDate = "2026-12-12"
            database.healthConnectStepDao().upsertAll(
                listOf(step("old-target", date, 2, 1_000), step("adjacent", adjacentDate, 3, 90_000_000)),
            )
            database.stepCountDao().upsert(summary(date, 2, 86_399_999))
            val attempt = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            val adjacentUpdated = step("adjacent", adjacentDate, 5, 90_000_000)
            assertTrue(repository.commitStepsSnapshot(
                entries = listOf(step("new-target", date, 7, 2_000), adjacentUpdated),
                dailyEntry = summary(date, 7, 86_399_999),
                date = date,
                attemptAtEpochMillis = attempt,
                syncedAtEpochMillis = 200,
                isCurrent = { true },
            ))
            assertEquals(listOf("new-target"), database.healthConnectStepDao().observeByDate(date).first().map { it.sourceRecordId })
            assertEquals(5L, database.healthConnectStepDao().observeByDate(adjacentDate).first().single().steps)
        } finally {
            database.close()
        }
    }

    @Test
    fun clearingHealthConnectLocalDateRemovesImportedRowsButPreservesManualRows() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-11"
            database.healthConnectStepDao().upsertAll(listOf(step("hc-step", date, 12, 100)))
            database.stepCountDao().upsert(summary(date, 12, 200))
            val stateDao = database.healthConnectSyncStateDao()
            val attempt = repository.recordAttempt("STEPS", date, 300, isCurrent = { true })
            assertEquals(1, stateDao.recordSuccessIfAttemptMatches("STEPS", date, attempt, 400, 1))
            val sleepAttempt = repository.recordAttempt("SLEEP", date, 300, isCurrent = { true })
            assertEquals(1, stateDao.recordSuccessIfAttemptMatches("SLEEP", date, sleepAttempt, 400, 1))
            database.sleepDao().insert(SleepEntry(startAtEpochMillis = 10, endAtEpochMillis = 3_610_000, durationMinutes = 60, sleepDate = date, timeZoneId = "UTC"))
            database.sleepDao().insert(SleepEntry(startAtEpochMillis = 20, endAtEpochMillis = 7_220_000, durationMinutes = 120, sleepDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep"))

            repository.clearHealthConnectLocalDate(date)

            assertEquals(emptyList<HealthConnectStepEntry>(), database.healthConnectStepDao().observeByDate(date).first())
            assertEquals(emptyList<StepCountEntry>(), database.stepCountDao().observeByDate(date).first())
            assertEquals(listOf("MANUAL"), database.sleepDao().observeByDate(date).first().map { it.source })
            assertEquals(null, stateDao.get("STEPS", date))
            assertEquals(null, stateDao.get("SLEEP", date))
        } finally {
            database.close()
        }
    }

    @Test
    fun clearingAllHealthConnectLocalDataPreservesManualRecords() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dateA = "2026-12-10"
            val dateB = "2026-12-11"
            database.healthConnectStepDao().upsertAll(listOf(step("hc-a", dateA, 12, 100), step("hc-b", dateB, 14, 200)))
            database.stepCountDao().upsert(summary(dateA, 12, 300))
            database.stepCountDao().upsert(summary(dateB, 14, 400))
            database.stepCountDao().upsert(StepCountEntry(steps = 5, occurredAtEpochMillis = 500, localDate = dateA, timeZoneId = "UTC", source = "MANUAL"))
            database.sleepDao().insert(SleepEntry(startAtEpochMillis = 10, endAtEpochMillis = 3_610_000, durationMinutes = 60, sleepDate = dateA, timeZoneId = "UTC"))
            database.sleepDao().insert(SleepEntry(startAtEpochMillis = 20, endAtEpochMillis = 7_220_000, durationMinutes = 120, sleepDate = dateB, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep"))
            val stateDao = database.healthConnectSyncStateDao()
            val attempt = repository.recordAttempt("STEPS", dateA, 600, isCurrent = { true })
            val sleepAttempt = repository.recordAttempt("SLEEP", dateB, 601, isCurrent = { true })

            repository.clearAllHealthConnectLocalData()
            assertEquals(false, repository.commitStepsSnapshot(listOf(step("hc-a", dateA, 12, 100)), summary(dateA, 12, 300), dateA, attempt, 800, isCurrent = { true }))
            assertEquals(false, repository.commitSleepSnapshot(dateB, listOf(SleepEntry(startAtEpochMillis = 20, endAtEpochMillis = 7_220_000, durationMinutes = 120, sleepDate = dateB, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep")), sleepAttempt, 801, isCurrent = { true }))

            assertEquals(emptyList<HealthConnectStepEntry>(), database.healthConnectStepDao().observeByDate(dateA).first())
            assertEquals(emptyList<HealthConnectStepEntry>(), database.healthConnectStepDao().observeByDate(dateB).first())
            assertEquals(listOf("MANUAL"), database.stepCountDao().observeByDate(dateA).first().map { it.source })
            assertEquals(listOf("MANUAL"), database.sleepDao().observeByDate(dateA).first().map { it.source })
            assertEquals(emptyList<SleepEntry>(), database.sleepDao().observeByDate(dateB).first())
            assertEquals(null, stateDao.get("STEPS", dateA))
        } finally {
            database.close()
        }
    }

    @Test
    fun clearingThenReattemptingAtSameTimestampCannotReuseOldAttemptToken() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-11"
            val oldEpoch = repository.currentSyncEpoch()
            val oldAttempt = repository.recordAttempt("STEPS", date, 1_000, isCurrent = { repository.isCurrentSyncEpoch(oldEpoch) })
            repository.beginLocalDataClear()
            val epochDuringClear = repository.currentSyncEpoch()
            repository.clearAllHealthConnectLocalData()
            repository.endLocalDataClear()
            val newEpoch = repository.currentSyncEpoch()
            assertEquals(null, epochDuringClear)
            assertFalse(repository.isCurrentSyncEpoch(oldEpoch))
            assertTrue(repository.isCurrentSyncEpoch(newEpoch))
            val blockedLateAttempt = runCatching {
                repository.recordAttempt("SLEEP", date, 1_000, isCurrent = { repository.isCurrentSyncEpoch(epochDuringClear) })
            }
            assertTrue(blockedLateAttempt.exceptionOrNull() is kotlinx.coroutines.CancellationException)
            val newAttempt = repository.recordAttempt("STEPS", date, 1_000, isCurrent = { repository.isCurrentSyncEpoch(newEpoch) })
            assertTrue(newAttempt > oldAttempt)

            assertFalse(repository.commitStepsSnapshot(
                entries = listOf(step("old-token-row", date, 1, 1_100)),
                dailyEntry = summary(date, 1, 1_200),
                date = date,
                attemptAtEpochMillis = oldAttempt,
                syncedAtEpochMillis = 1_300,
                isCurrent = { true },
            ))
            assertTrue(repository.commitStepsSnapshot(
                entries = listOf(step("new-token-row", date, 2, 1_400)),
                dailyEntry = summary(date, 2, 1_500),
                date = date,
                attemptAtEpochMillis = newAttempt,
                syncedAtEpochMillis = 1_600,
                isCurrent = { true },
            ))
            assertEquals(listOf("new-token-row"), database.healthConnectStepDao().observeByDate(date).first().map { it.sourceRecordId })
        } finally {
            database.close()
        }
    }

    @Test
    fun overlappingLocalClearGatesRemainClosedUntilEveryClearFinishes() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val secondRepository = HealthConnectSyncRepository(database)
            val before = requireNotNull(repository.currentSyncEpoch())

            repository.beginLocalDataClear()
            secondRepository.beginLocalDataClear()
            assertEquals(null, repository.currentSyncEpoch())
            repository.endLocalDataClear()
            assertEquals(null, secondRepository.currentSyncEpoch())

            secondRepository.endLocalDataClear()
            val after = requireNotNull(repository.currentSyncEpoch())
            assertTrue(after > before)
            secondRepository.endLocalDataClear() // A duplicate release must not underflow the active count.
            assertEquals(after, repository.currentSyncEpoch())
        } finally {
            database.close()
        }
    }

    @Test
    fun deletingHealthConnectSleepOnlyRemovesLocalCopyAndUndoRestoresItsSourceMetadata() = runBlocking {
        val database = newDatabase()
        try {
            val dao = database.sleepDao()
            val date = "2026-12-11"
            dao.insert(SleepEntry(startAtEpochMillis = 10, endAtEpochMillis = 3_610_000, durationMinutes = 60, sleepDate = date, timeZoneId = "UTC"))
            val providerCopy = SleepEntry(
                startAtEpochMillis = 20,
                endAtEpochMillis = 7_220_000,
                durationMinutes = 120,
                sleepDate = date,
                timeZoneId = "UTC",
                source = "HEALTH_CONNECT",
                sourceRecordId = "external-read-only-id",
            )
            val localId = dao.insert(providerCopy)
            val storedCopy = dao.observeByDate(date).first().single { it.id == localId }

            assertEquals(1, dao.deleteById(localId))
            assertEquals(listOf("MANUAL"), dao.observeByDate(date).first().map { it.source })
            assertEquals(localId, dao.restore(storedCopy))
            val restored = dao.observeByDate(date).first().single { it.id == localId }
            assertEquals("HEALTH_CONNECT", restored.source)
            assertEquals("external-read-only-id", restored.sourceRecordId)
            assertEquals(1, dao.observeByDate(date).first().count { it.source == "MANUAL" })
        } finally {
            database.close()
        }
    }

    @Test
    fun sleepSnapshotCommitIsAtomicAndPreservesManualRows() = runBlocking {
        val database = newDatabase()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dao = database.healthConnectSyncStateDao()
            val date = "2026-12-11"
            val manual = SleepEntry(startAtEpochMillis = 10, endAtEpochMillis = 3_610_000, durationMinutes = 60, sleepDate = date, timeZoneId = "UTC")
            val oldProvider = SleepEntry(startAtEpochMillis = 20, endAtEpochMillis = 7_220_000, durationMinutes = 120, sleepDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "old")
            val manualId = database.sleepDao().insert(manual)
            database.sleepDao().insert(oldProvider)
            val attempt = repository.recordAttempt("SLEEP", date, 100, isCurrent = { true })
            val replacement = SleepEntry(startAtEpochMillis = 30, endAtEpochMillis = 10_830_000, durationMinutes = 180, sleepDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT", sourceRecordId = "new")
            var checks = 0

            val staleFailure = runCatching {
                repository.commitSleepSnapshot(date, listOf(replacement), attempt, 200, isCurrent = { ++checks < 3 })
            }.exceptionOrNull()
            assertTrue(staleFailure is kotlinx.coroutines.CancellationException)
            var rows = database.sleepDao().observeByDate(date).first()
            assertEquals(1, rows.count { it.source == "MANUAL" })
            assertEquals(listOf("old"), rows.filter { it.source == "HEALTH_CONNECT" }.map { it.sourceRecordId })
            assertEquals("RUNNING", dao.get("SLEEP", date)?.status)

            assertTrue(repository.commitSleepSnapshot(date, listOf(replacement), attempt, 300, isCurrent = { true }))
            rows = database.sleepDao().observeByDate(date).first()
            assertEquals(1, rows.count { it.source == "MANUAL" })
            assertEquals(listOf("new"), rows.filter { it.source == "HEALTH_CONNECT" }.map { it.sourceRecordId })
            assertEquals("SUCCESS", dao.get("SLEEP", date)?.status)
            assertEquals(300L, dao.get("SLEEP", date)?.lastSuccessfulSyncAtEpochMillis)
            assertEquals(1, dao.get("SLEEP", date)?.recordCount)
            assertEquals(manualId, rows.single { it.source == "MANUAL" }.id)
            assertEquals("UTC", rows.single { it.source == "MANUAL" }.timeZoneId)
        } finally {
            database.close()
        }
    }

    private fun newDatabase(): OmniDatabase = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        OmniDatabase::class.java,
    ).allowMainThreadQueries().build()

    private fun step(recordId: String, date: String, count: Long, start: Long) = HealthConnectStepEntry(
        sourceRecordId = recordId,
        steps = count,
        startAtEpochMillis = start,
        endAtEpochMillis = start + 100,
        localDate = date,
        timeZoneId = "UTC",
    )

    private fun summary(date: String, count: Long, at: Long) = StepCountEntry(
        steps = count,
        occurredAtEpochMillis = at,
        localDate = date,
        timeZoneId = "UTC",
        source = "HEALTH_CONNECT",
        sourceRecordId = "daily:$date",
    )
}
