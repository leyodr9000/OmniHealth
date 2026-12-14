package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "health_connect_sync_states", primaryKeys = ["recordType", "localDate"])
data class HealthConnectSyncState(
    val recordType: String,
    val localDate: String,
    val lastAttemptAtEpochMillis: Long,
    val lastSuccessfulSyncAtEpochMillis: Long? = null,
    val status: String,
    val recordCount: Int = 0,
    val errorType: String? = null,
)

@Dao
interface HealthConnectSyncStateDao {
    @Upsert
    suspend fun upsert(state: HealthConnectSyncState)

    @Query("SELECT * FROM health_connect_sync_states WHERE recordType = :recordType AND localDate = :date")
    suspend fun get(recordType: String, date: String): HealthConnectSyncState?

    @Query("SELECT * FROM health_connect_sync_states WHERE recordType = :recordType AND localDate = :date")
    fun observe(recordType: String, date: String): Flow<HealthConnectSyncState?>

    @Query("""
        INSERT INTO health_connect_sync_states
        (recordType, localDate, lastAttemptAtEpochMillis, lastSuccessfulSyncAtEpochMillis, status, recordCount, errorType)
        VALUES (:recordType, :date, :attemptAt, NULL, 'RUNNING', 0, NULL)
        ON CONFLICT(recordType, localDate) DO UPDATE SET
            lastAttemptAtEpochMillis = excluded.lastAttemptAtEpochMillis,
            status = 'RUNNING', errorType = NULL
    """)
    suspend fun recordAttempt(recordType: String, date: String, attemptAt: Long)

    @Query("""
        UPDATE health_connect_sync_states SET
            lastSuccessfulSyncAtEpochMillis = :successAt,
            status = 'SUCCESS', recordCount = :recordCount, errorType = NULL
        WHERE recordType = :recordType AND localDate = :date AND lastAttemptAtEpochMillis = :attemptAt AND status = 'RUNNING'
    """)
    suspend fun recordSuccessIfAttemptMatches(recordType: String, date: String, attemptAt: Long, successAt: Long, recordCount: Int): Int

    @Query("""
        UPDATE health_connect_sync_states SET status = 'FAILED', errorType = :errorType
        WHERE recordType = :recordType AND localDate = :date AND lastAttemptAtEpochMillis = :attemptAt AND status = 'RUNNING'
    """)
    suspend fun recordFailureIfAttemptMatches(recordType: String, date: String, attemptAt: Long, errorType: String): Int

    @Query("UPDATE health_connect_sync_states SET status = 'CANCELLED', errorType = 'INTERRUPTED' WHERE status = 'RUNNING'")
    suspend fun cancelInterruptedAttempts(): Int

    @Query("""
        UPDATE health_connect_sync_states SET status = 'CANCELLED', errorType = 'INTERRUPTED'
        WHERE recordType = :recordType AND localDate = :date
            AND lastAttemptAtEpochMillis = :attemptAt AND status = 'RUNNING'
    """)
    suspend fun cancelAttemptIfRunning(recordType: String, date: String, attemptAt: Long): Int

    @Query("DELETE FROM health_connect_sync_states WHERE recordType = :recordType AND localDate = :date")
    suspend fun delete(recordType: String, date: String): Int

    @Query("DELETE FROM health_connect_sync_states")
    suspend fun deleteAll()
}
