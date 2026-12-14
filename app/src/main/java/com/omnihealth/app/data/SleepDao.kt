package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SleepDao {
    @Query("SELECT * FROM sleep_entries WHERE sleepDate BETWEEN :first AND :last")
    fun week(first: String, last: String): Flow<List<SleepEntry>>

    @Query("DELETE FROM sleep_entries WHERE sleepDate = :date AND source = 'HEALTH_CONNECT'")
    suspend fun deleteHealthConnectByDate(date: String)

    @Query("DELETE FROM sleep_entries WHERE source = 'HEALTH_CONNECT'")
    suspend fun deleteAllHealthConnect()

    @androidx.room.Transaction
    suspend fun replaceHealthConnectRange(date: String, entries: List<SleepEntry>) {
        deleteHealthConnectByDate(date)
        entries.forEach { insert(it) }
    }

    @Query("SELECT * FROM sleep_entries WHERE sleepDate = :date ORDER BY startAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<SleepEntry>>

    @Query("SELECT COUNT(*) FROM sleep_entries WHERE source = 'MANUAL'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM sleep_entries WHERE source = 'MANUAL' ORDER BY startAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<SleepEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<SleepEntry>)

    @Query("DELETE FROM sleep_entries WHERE source = 'MANUAL'")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(entry: SleepEntry): Long

    @Update
    suspend fun update(entry: SleepEntry)

    @Query("DELETE FROM sleep_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entry: SleepEntry): Long
}

