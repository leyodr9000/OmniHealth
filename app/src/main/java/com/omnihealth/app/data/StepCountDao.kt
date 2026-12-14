package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface StepCountDao {
    @Query("SELECT * FROM step_count_entries WHERE localDate = :date AND source = 'LOCAL_SENSOR' LIMIT 1")
    suspend fun localForDate(date: String): StepCountEntry?

    @Query("SELECT * FROM step_count_entries WHERE localDate = :date ORDER BY source")
    fun observeByDate(date: String): Flow<List<StepCountEntry>>

    @Query("SELECT COUNT(*) FROM step_count_entries WHERE source = 'LOCAL_SENSOR'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM step_count_entries WHERE source = 'LOCAL_SENSOR' ORDER BY occurredAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<StepCountEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<StepCountEntry>)

    @Query("DELETE FROM step_count_entries WHERE source = 'LOCAL_SENSOR'")
    suspend fun deleteAllForBackup()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: StepCountEntry)

    @Transaction
    suspend fun recordStep(entry: StepCountEntry) {
        if (increment(entry.localDate, entry.source, entry.occurredAtEpochMillis, entry.timeZoneId, entry.steps) == 0) {
            upsert(entry)
        }
    }

    @Query("""
        UPDATE step_count_entries
        SET steps = steps + :amount, occurredAtEpochMillis = :timestamp, timeZoneId = :zone
        WHERE localDate = :date AND source = :source
    """)
    suspend fun increment(date: String, source: String, timestamp: Long, zone: String, amount: Long): Int

    @Query("DELETE FROM step_count_entries WHERE localDate = :date AND source = :source")
    suspend fun deleteByDateAndSource(date: String, source: String)

    @Query("DELETE FROM step_count_entries WHERE source = :source")
    suspend fun deleteBySource(source: String)
}
