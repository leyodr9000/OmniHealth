package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MoodDao {
    @Query("SELECT * FROM mood_entries WHERE localDate = :date ORDER BY occurredAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<MoodEntry>>

    @Query("SELECT COUNT(*) FROM mood_entries WHERE source = 'MANUAL'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM mood_entries WHERE source = 'MANUAL' ORDER BY occurredAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<MoodEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<MoodEntry>)

    @Query("DELETE FROM mood_entries WHERE source = 'MANUAL'")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(entry: MoodEntry): Long

    @Update
    suspend fun update(entry: MoodEntry)

    @Query("DELETE FROM mood_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entry: MoodEntry): Long
}
