package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.Index
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "meals")
data class MealEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String,
    val mealType: String,
    val occurredAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val caloriesKcal: Int? = null,
    val nutritionStatus: String = "NOT_ESTIMATED",
)

@Dao
interface MealDao {
    @Query("SELECT * FROM meals WHERE localDate = :date ORDER BY occurredAtEpochMillis DESC")
    fun observeByDate(date: String): Flow<List<MealEntity>>

    @Query("SELECT * FROM meals WHERE localDate BETWEEN :startDate AND :endDate ORDER BY localDate ASC, occurredAtEpochMillis ASC")
    fun observeBetweenDates(startDate: String, endDate: String): Flow<List<MealEntity>>

    @Query("SELECT COUNT(*) FROM meals")
    suspend fun countForBackup(): Long

    @Query("SELECT * FROM meals ORDER BY occurredAtEpochMillis DESC, id ASC")
    suspend fun getAllForBackup(): List<MealEntity>

    @Insert
    suspend fun insertAllForBackup(items: List<MealEntity>)

    @Query("DELETE FROM meals")
    suspend fun deleteAllForBackup()

    @Insert
    suspend fun insert(meal: MealEntity): Long

    @androidx.room.Update
    suspend fun update(meal: MealEntity)

    @Query("DELETE FROM meals WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun restore(meal: MealEntity): Long
}

@Entity(
    tableName = "photo_restore_operations",
    indices = [Index(value = ["operationId"], unique = true)],
)
data class PhotoRestoreOperation(
    /** Fixed primary key enforces exactly one pending operation. */
    @PrimaryKey val singletonId: Int = 1,
    val operationId: String,
    val state: String,
    val createdAtEpochMillis: Long,
)

@Entity(
    tableName = "photo_restore_files",
    primaryKeys = ["operationId", "stagedBasename"],
    indices = [Index(value = ["finalStorageKey"], unique = true)],
    foreignKeys = [
        androidx.room.ForeignKey(
            entity = PhotoRestoreOperation::class,
            parentColumns = ["operationId"],
            childColumns = ["operationId"],
            onDelete = androidx.room.ForeignKey.CASCADE,
        ),
    ],
)
data class PhotoRestoreFileIntent(
    val operationId: String,
    val stagedBasename: String,
    val finalStorageKey: String,
    val byteLength: Long,
    val sha256: String,
)

@Dao
interface PhotoRestoreJournalDao {
    @Query("SELECT * FROM photo_restore_operations ORDER BY singletonId")
    suspend fun getPendingOperations(): List<PhotoRestoreOperation>

    @Query("SELECT * FROM photo_restore_files WHERE operationId = :operationId ORDER BY stagedBasename")
    suspend fun getFiles(operationId: String): List<PhotoRestoreFileIntent>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOperation(operation: PhotoRestoreOperation)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFiles(files: List<PhotoRestoreFileIntent>)

    @Query("UPDATE photo_restore_operations SET state = :state WHERE singletonId = 1 AND operationId = :operationId")
    suspend fun updateState(operationId: String, state: String): Int

    @Query("DELETE FROM photo_restore_operations WHERE singletonId = 1 AND operationId = :operationId")
    suspend fun deleteOperation(operationId: String): Int
}

@Database(entities = [MealEntity::class, HydrationEntry::class, WeightEntry::class, MoodEntry::class, HeartRateEntry::class, SleepEntry::class, TrainingSession::class, StepCountEntry::class, HealthConnectStepEntry::class, HealthConnectSyncState::class, MealPhotoAttachment::class, PhotoRestoreOperation::class, PhotoRestoreFileIntent::class], version = 14, exportSchema = true)
abstract class OmniDatabase : RoomDatabase() {
    abstract fun mealDao(): MealDao
    abstract fun mealPhotoAttachmentDao(): MealPhotoAttachmentDao
    abstract fun photoRestoreJournalDao(): PhotoRestoreJournalDao
    abstract fun hydrationDao(): HydrationDao
    abstract fun weightDao(): WeightDao
    abstract fun moodDao(): MoodDao
    abstract fun heartRateDao(): HeartRateDao
    abstract fun sleepDao(): SleepDao
    abstract fun trainingDao(): TrainingDao
    abstract fun stepCountDao(): StepCountDao
    abstract fun healthConnectStepDao(): HealthConnectStepDao
    abstract fun healthConnectSyncStateDao(): HealthConnectSyncStateDao
}
