package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface TrainingDao {
    @Query("SELECT * FROM training_sessions WHERE localDate = :date ORDER BY startedAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<TrainingSession>>

    @Query("SELECT COUNT(*) FROM training_sessions WHERE source = 'MANUAL_TIMER'")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM training_sessions WHERE source = 'MANUAL_TIMER' ORDER BY startedAtEpochMillis DESC")
    suspend fun getAllForBackup(): List<TrainingSession>

    @Insert
    suspend fun insertAllForBackup(items: List<TrainingSession>)

    @Query("DELETE FROM training_sessions WHERE source = 'MANUAL_TIMER'")
    suspend fun deleteAllForBackup()

    @Query("SELECT * FROM training_sessions WHERE endedAtEpochMillis IS NULL ORDER BY startedAtEpochMillis DESC LIMIT 1")
    fun observeActive(): Flow<TrainingSession?>

    @Insert
    suspend fun insert(session: TrainingSession): Long

    @Query("SELECT * FROM training_sessions WHERE endedAtEpochMillis IS NULL ORDER BY startedAtEpochMillis DESC LIMIT 1")
    suspend fun getActive(): TrainingSession?

    @Query("SELECT COUNT(*) FROM training_sessions WHERE endedAtEpochMillis IS NULL")
    suspend fun countActive(): Int

    @Query("SELECT * FROM training_sessions WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrainingSession?

    @Transaction
    suspend fun insertIfNoActive(session: TrainingSession): TrainingStartResult {
        val active = getActive()
        if (active != null) return TrainingStartResult(inserted = false, session = active)
        val id = insert(session)
        return TrainingStartResult(inserted = true, session = session.copy(id = id))
    }

    @Update
    suspend fun update(session: TrainingSession): Int

    @Transaction
    suspend fun updateWithoutCreatingDuplicateActive(session: TrainingSession, expected: TrainingSession? = null): Boolean {
        val current = getById(session.id) ?: return false
        if (expected != null && current != expected) return false
        if (current.startedAtEpochMillis != session.startedAtEpochMillis || current.source != session.source) return false
        if (current.endedAtEpochMillis != null) {
            // A title edit is allowed, but a delayed finish cannot rewrite the recorded interval.
            if (session != current.copy(title = session.title)) return false
        } else if (session.endedAtEpochMillis != null) {
            val completed = runCatching {
                com.omnihealth.app.domain.finishTraining(current, java.time.Instant.ofEpochMilli(session.endedAtEpochMillis))
            }.getOrNull()
            if (session != completed) return false
        }
        if (session.endedAtEpochMillis == null) {
            val currentActive = getActive()
            if (current.endedAtEpochMillis != null || currentActive?.id != session.id || countActive() != 1) return false
        }
        return update(session) == 1
    }

    @Query("DELETE FROM training_sessions WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restore(session: TrainingSession)

    @Transaction
    suspend fun restoreCompleted(session: TrainingSession): Boolean {
        if (session.endedAtEpochMillis == null || getById(session.id) != null) return false
        restore(session)
        return true
    }
}
