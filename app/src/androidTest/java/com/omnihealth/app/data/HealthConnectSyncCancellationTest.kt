package com.omnihealth.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectSyncCancellationTest {
    @Test
    fun attemptTokenIsPublishedBeforePostWriteCancellationCanEscape() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = HealthConnectSyncRepository(database)
            val date = "2026-12-11"
            var checks = 0
            val dao = database.healthConnectSyncStateDao()
            dao.recordAttempt("STEPS", date, 1)
            assertEquals(1, dao.recordSuccessIfAttemptMatches("STEPS", date, 1, 50, 3))
            var publishedAttempt: Long? = null
            val failure = runCatching {
                repository.recordAttempt(
                    "STEPS", date, 100,
                    isCurrent = { ++checks == 1 }, 
                    onRecorded = { publishedAttempt = it },
                )
            }.exceptionOrNull()

            assertTrue(failure is kotlinx.coroutines.CancellationException)
            val state = dao.get("STEPS", date)
            assertEquals("SUCCESS", state?.status)
            assertEquals(1L, state?.lastAttemptAtEpochMillis)
            assertEquals(50L, state?.lastSuccessfulSyncAtEpochMillis)
            assertEquals(3, state?.recordCount)
            assertEquals(null, state?.errorType)
            assertEquals(null, publishedAttempt)
        } finally {
            database.close()
        }
    }

    @Test
    fun persistedFailureStaysTerminalAndPreservesLastSuccessfulSnapshot() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dao = database.healthConnectSyncStateDao()
            val date = "2026-12-11"
            val previous = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            assertEquals(1, dao.recordSuccessIfAttemptMatches("STEPS", date, previous, 150, 7))
            val failedAttempt = repository.recordAttempt("STEPS", date, 200, isCurrent = { true })

            repository.recordFailure("STEPS", date, failedAttempt, "IOException")
            repository.cancelAttempts(listOf(HealthConnectSyncAttempt("STEPS", date, failedAttempt)))

            val state = dao.get("STEPS", date)
            assertEquals("FAILED", state?.status)
            assertEquals(failedAttempt, state?.lastAttemptAtEpochMillis)
            assertEquals(150L, state?.lastSuccessfulSyncAtEpochMillis)
            assertEquals(7, state?.recordCount)
            assertEquals("IOException", state?.errorType)
        } finally {
            database.close()
        }
    }

    @Test
    fun lifecycleCancellationIsFencedToMatchingAttemptAndTerminalStatesStayTerminal() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OmniDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repository = HealthConnectSyncRepository(database)
            val dao = database.healthConnectSyncStateDao()
            val date = "2026-12-11"
            val oldSteps = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })
            val sleepAttempt = repository.recordAttempt("SLEEP", date, 100, isCurrent = { true })
            val latestSteps = repository.recordAttempt("STEPS", date, 100, isCurrent = { true })

            repository.cancelAttempts(
                listOf(
                    HealthConnectSyncAttempt("STEPS", date, oldSteps),
                    HealthConnectSyncAttempt("SLEEP", date, sleepAttempt),
                ),
            )
            assertEquals("RUNNING", dao.get("STEPS", date)?.status)
            assertEquals(latestSteps, dao.get("STEPS", date)?.lastAttemptAtEpochMillis)
            assertEquals("CANCELLED", dao.get("SLEEP", date)?.status)
            assertEquals("INTERRUPTED", dao.get("SLEEP", date)?.errorType)

            repository.cancelAttempts(listOf(HealthConnectSyncAttempt("STEPS", date, latestSteps)))
            assertEquals("CANCELLED", dao.get("STEPS", date)?.status)
            assertEquals(0, dao.recordSuccessIfAttemptMatches("STEPS", date, latestSteps, 200, 4))
            assertEquals(0, dao.recordFailureIfAttemptMatches("STEPS", date, latestSteps, "IOException"))
            assertEquals(0, dao.recordSuccessIfAttemptMatches("STEPS", date, latestSteps, 200, 4))
            assertEquals("CANCELLED", dao.get("STEPS", date)?.status)
            val staleCommit = runCatching {
                repository.commitStepsSnapshot(
                    entries = listOf(HealthConnectStepEntry(sourceRecordId = "cancelled", steps = 9, startAtEpochMillis = 1, endAtEpochMillis = 2, localDate = date, timeZoneId = "UTC")),
                    dailyEntry = StepCountEntry(steps = 9, occurredAtEpochMillis = 2, localDate = date, timeZoneId = "UTC", source = "HEALTH_CONNECT"),
                    date = date,
                    attemptAtEpochMillis = latestSteps,
                    syncedAtEpochMillis = 200,
                    isCurrent = { true },
                )
            }.exceptionOrNull()
            assertTrue(staleCommit is kotlinx.coroutines.CancellationException)
            assertEquals(emptyList<HealthConnectStepEntry>(), database.healthConnectStepDao().observeByDate(date).first())
            assertEquals("CANCELLED", dao.get("STEPS", date)?.status)

            val successAttempt = repository.recordAttempt("SLEEP", date, 300, isCurrent = { true })
            assertEquals(1, dao.recordSuccessIfAttemptMatches("SLEEP", date, successAttempt, 400, 2))
            assertEquals(0, dao.recordFailureIfAttemptMatches("SLEEP", date, successAttempt, "IOException"))
            assertEquals("SUCCESS", dao.get("SLEEP", date)?.status)
            assertEquals(0, dao.cancelAttemptIfRunning("SLEEP", date, successAttempt))
            assertEquals("SUCCESS", dao.get("SLEEP", date)?.status)
        } finally {
            database.close()
        }
    }
}
