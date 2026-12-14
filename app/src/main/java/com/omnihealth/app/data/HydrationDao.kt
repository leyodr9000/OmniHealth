package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface HydrationDao {
    @Query("SELECT * FROM hydration_entries WHERE localDate BETWEEN :first AND :last")
    fun week(first: String, last: String): Flow<List<HydrationEntry>>

    @Query("SELECT * FROM hydration_entries WHERE localDate = :date ORDER BY occurredAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<HydrationEntry>>

    @Query("SELECT COUNT(*) FROM hydration_entries WHERE source = 'MANUAL'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM hydration_entries WHERE source = 'MANUAL' ORDER BY occurredAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<HydrationEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<HydrationEntry>)

    @Query("DELETE FROM hydration_entries WHERE source = 'MANUAL'")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(entry: HydrationEntry): Long

    @Update
    suspend fun update(entry: HydrationEntry)

    @Query("DELETE FROM hydration_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entry: HydrationEntry): Long
}

