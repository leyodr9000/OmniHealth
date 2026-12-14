package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HeartRateDao {
    @Query("SELECT * FROM heart_rate_entries WHERE localDate = :date ORDER BY occurredAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<HeartRateEntry>>

    @Query("SELECT COUNT(*) FROM heart_rate_entries WHERE source = 'MANUAL'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM heart_rate_entries WHERE source = 'MANUAL' ORDER BY occurredAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<HeartRateEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<HeartRateEntry>)

    @Query("DELETE FROM heart_rate_entries WHERE source = 'MANUAL'")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(entry: HeartRateEntry): Long

    @Update
    suspend fun update(entry: HeartRateEntry)

    @Query("DELETE FROM heart_rate_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entry: HeartRateEntry): Long
}
