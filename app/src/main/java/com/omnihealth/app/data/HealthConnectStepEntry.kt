package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "health_connect_steps",
    indices = [Index(value = ["sourceRecordId"], unique = true), Index(value = ["localDate"])],
)
data class HealthConnectStepEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceRecordId: String,
    val steps: Long,
    val startAtEpochMillis: Long,
    val endAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val source: String = "HEALTH_CONNECT",
)

@Dao
interface HealthConnectStepDao {
    @Query("SELECT * FROM health_connect_steps WHERE localDate = :date ORDER BY startAtEpochMillis")
    fun observeByDate(date: String): Flow<List<HealthConnectStepEntry>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entry: HealthConnectStepEntry): Long

    @Query("""
        UPDATE health_connect_steps SET steps = :steps, startAtEpochMillis = :start,
        endAtEpochMillis = :end, localDate = :date, timeZoneId = :zone, source = :source
        WHERE sourceRecordId = :recordId
    """)
    suspend fun updateBySourceRecordId(
        recordId: String, steps: Long, start: Long, end: Long, date: String, zone: String, source: String,
    ): Int

    @Transaction
    suspend fun upsertAll(entries: List<HealthConnectStepEntry>) {
        for (entry in entries) {
            if (insertIgnore(entry) == -1L) {
                updateBySourceRecordId(
                    entry.sourceRecordId, entry.steps, entry.startAtEpochMillis, entry.endAtEpochMillis,
                    entry.localDate, entry.timeZoneId, entry.source,
                )
            }
        }
    }

    @Query("DELETE FROM health_connect_steps WHERE sourceRecordId = :recordId")
    suspend fun deleteByRecordId(recordId: String)

    @Query("DELETE FROM health_connect_steps")
    suspend fun deleteAll()

    @Query("DELETE FROM health_connect_steps WHERE startAtEpochMillis < :end AND endAtEpochMillis > :start")
    suspend fun deleteInWindow(start: Long, end: Long)

    @Query("DELETE FROM health_connect_steps WHERE localDate = :date")
    suspend fun deleteByLocalDate(date: String)

    @Transaction
    suspend fun replaceDateSnapshot(date: String, entries: List<HealthConnectStepEntry>) {
        deleteByLocalDate(date)
        upsertAll(entries)
    }

    @Transaction
    suspend fun replaceWindow(start: Long, end: Long, entries: List<HealthConnectStepEntry>) {
        deleteInWindow(start, end)
        upsertAll(entries)
    }
}
