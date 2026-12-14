package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WeightDao {
    @Query("SELECT * FROM weight_entries WHERE localDate BETWEEN :first AND :last")
    fun week(first: String, last: String): Flow<List<WeightEntry>>

    @Query("SELECT * FROM weight_entries WHERE localDate = :date ORDER BY occurredAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<WeightEntry>>

    @Query("SELECT COUNT(*) FROM weight_entries WHERE source = 'MANUAL'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM weight_entries WHERE source = 'MANUAL' ORDER BY occurredAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<WeightEntry>

    @Insert
    suspend fun insertAllForBackup(items: List<WeightEntry>)

    @Query("DELETE FROM weight_entries WHERE source = 'MANUAL'")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(entry: WeightEntry): Long

    @Update
    suspend fun update(entry: WeightEntry)

    @Query("DELETE FROM weight_entries WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(entry: WeightEntry): Long
}

