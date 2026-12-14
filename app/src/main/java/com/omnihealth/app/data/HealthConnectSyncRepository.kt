package com.omnihealth.app.data

import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException

/** Commits a provider snapshot and its local summary/status as one Room transaction. */
internal data class HealthConnectSyncAttempt(val recordType: String, val date: String, val attemptAtEpochMillis: Long)

internal class HealthConnectSyncRepository(private val database: OmniDatabase) {
    private companion object {
        // Process-wide monotonic fence: deleting per-date sync rows must not recycle an old token.
        val attemptSequence = java.util.concurrent.atomic.AtomicLong(0L)
        val syncEpoch = java.util.concurrent.atomic.AtomicLong(0L)
        val activeClearOperations = java.util.concurrent.atomic.AtomicInteger(0)
        val clearGateLock = Any()
    }

    /** Synchronous gate that prevents newly starting captures during a local clear. */
    fun beginLocalDataClear() = synchronized(clearGateLock) {
        activeClearOperations.incrementAndGet()
        syncEpoch.incrementAndGet()
    }

    fun endLocalDataClear() = synchronized(clearGateLock) {
        val active = activeClearOperations.get()
        if (active > 0 && activeClearOperations.decrementAndGet() == 0) {
            syncEpoch.incrementAndGet()
        }
    }

    fun currentSyncEpoch(): Long? = synchronized(clearGateLock) {
        if (activeClearOperations.get() == 0) syncEpoch.get() else null
    }

    fun isCurrentSyncEpoch(epoch: Long?): Boolean = synchronized(clearGateLock) {
        epoch != null && activeClearOperations.get() == 0 && syncEpoch.get() == epoch
    }

    suspend fun cancelInterruptedAttempts() {
        database.withTransaction { database.healthConnectSyncStateDao().cancelInterruptedAttempts() }
    }

    /** Removes only this app's imported Health Connect copy for one local date. */
    suspend fun clearHealthConnectLocalDate(date: String) {
        database.withTransaction {
            database.healthConnectStepDao().deleteByLocalDate(date)
            database.stepCountDao().deleteByDateAndSource(date, "HEALTH_CONNECT")
            database.sleepDao().deleteHealthConnectByDate(date)
            database.healthConnectSyncStateDao().delete("STEPS", date)
            database.healthConnectSyncStateDao().delete("SLEEP", date)
        }
    }

    /** Removes all Health Connect-derived copies and their sync metadata, never manual records. */
    suspend fun clearAllHealthConnectLocalData() {
        database.withTransaction {
            database.healthConnectStepDao().deleteAll()
            database.stepCountDao().deleteBySource("HEALTH_CONNECT")
            database.sleepDao().deleteAllHealthConnect()
            database.healthConnectSyncStateDao().deleteAll()
        }
    }

    suspend fun recordAttempt(
        recordType: String,
        date: String,
        candidateAtEpochMillis: Long,
        isCurrent: () -> Boolean,
        onRecorded: (Long) -> Unit = {},
    ): Long {
        val attemptAt = database.withTransaction {
            ensureCurrent(isCurrent)
            val dao = database.healthConnectSyncStateDao()
            val previousAttempt = dao.get(recordType, date)?.lastAttemptAtEpochMillis
            val attemptAt = attemptSequence.updateAndGet { processPrevious ->
                maxOf(candidateAtEpochMillis, (previousAttempt ?: (candidateAtEpochMillis - 1)) + 1, processPrevious + 1)
            }
            dao.recordAttempt(recordType, date, attemptAt)
            ensureCurrent(isCurrent)
            attemptAt
        }
        // No suspension between the committed transaction and publishing the token to its owner.
        onRecorded(attemptAt)
        return attemptAt
    }

    suspend fun cancelAttempts(attempts: List<HealthConnectSyncAttempt>) {
        if (attempts.isEmpty()) return
        database.withTransaction {
            val dao = database.healthConnectSyncStateDao()
            attempts.forEach { attempt ->
                dao.cancelAttemptIfRunning(attempt.recordType, attempt.date, attempt.attemptAtEpochMillis)
            }
        }
    }

    suspend fun recordFailure(recordType: String, date: String, attemptAtEpochMillis: Long, errorType: String) {
        database.healthConnectSyncStateDao().recordFailureIfAttemptMatches(recordType, date, attemptAtEpochMillis, errorType)
    }

    suspend fun commitStepsSnapshot(
        entries: List<HealthConnectStepEntry>,
        dailyEntry: StepCountEntry,
        date: String,
        attemptAtEpochMillis: Long,
        syncedAtEpochMillis: Long,
        isCurrent: () -> Boolean,
    ): Boolean = database.withTransaction {
        ensureCurrent(isCurrent)
        val dao = database.healthConnectSyncStateDao()
        if (dao.get("STEPS", date)?.lastAttemptAtEpochMillis != attemptAtEpochMillis) return@withTransaction false
        database.healthConnectStepDao().replaceDateSnapshot(date, entries)
        ensureCurrent(isCurrent)
        database.stepCountDao().upsert(dailyEntry)
        ensureCurrent(isCurrent)
        if (dao.recordSuccessIfAttemptMatches("STEPS", date, attemptAtEpochMillis, syncedAtEpochMillis, entries.size) != 1) {
            throw CancellationException("Health Connect steps attempt superseded")
        }
        ensureCurrent(isCurrent)
        true
    }

    suspend fun commitSleepSnapshot(
        date: String,
        entries: List<SleepEntry>,
        attemptAtEpochMillis: Long,
        syncedAtEpochMillis: Long,
        isCurrent: () -> Boolean,
    ): Boolean = database.withTransaction {
        ensureCurrent(isCurrent)
        val dao = database.healthConnectSyncStateDao()
        if (dao.get("SLEEP", date)?.lastAttemptAtEpochMillis != attemptAtEpochMillis) return@withTransaction false
        database.sleepDao().replaceHealthConnectRange(date, entries)
        ensureCurrent(isCurrent)
        if (dao.recordSuccessIfAttemptMatches("SLEEP", date, attemptAtEpochMillis, syncedAtEpochMillis, entries.size) != 1) {
            throw CancellationException("Health Connect sleep attempt superseded")
        }
        ensureCurrent(isCurrent)
        true
    }

    private fun ensureCurrent(isCurrent: () -> Boolean) {
        if (!isCurrent()) throw CancellationException("Health Connect sync superseded")
    }
}
