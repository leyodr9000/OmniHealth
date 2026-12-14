package com.omnihealth.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Metadata for an app-managed private image copy; never persists external SAF URIs or absolute paths. */
@Entity(
    tableName = "meal_photo_attachments",
    foreignKeys = [
        ForeignKey(
            entity = MealEntity::class,
            parentColumns = ["id"],
            childColumns = ["mealId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["mealId"]),
        Index(value = ["storageKey"], unique = true),
    ],
)
data class MealPhotoAttachment(
    @PrimaryKey val attachmentId: String,
    val mealId: Long,
    val storageKey: String,
    val mimeType: String,
    val byteLength: Long,
    val sha256: String,
    val createdAtEpochMillis: Long,
)

@Dao
interface MealPhotoAttachmentDao {
    @Query("SELECT * FROM meal_photo_attachments WHERE mealId = :mealId ORDER BY createdAtEpochMillis")
    fun observeForMeal(mealId: Long): Flow<List<MealPhotoAttachment>>

    @Query("SELECT * FROM meal_photo_attachments WHERE attachmentId = :attachmentId LIMIT 1")
    suspend fun getById(attachmentId: String): MealPhotoAttachment?

    @Query("SELECT * FROM meal_photo_attachments WHERE mealId = :mealId ORDER BY createdAtEpochMillis")
    suspend fun getForMeal(mealId: Long): List<MealPhotoAttachment>

    @Query("SELECT COUNT(*) FROM meal_photo_attachments")
    suspend fun countAll(): Int

    @Query("SELECT * FROM meal_photo_attachments ORDER BY mealId, createdAtEpochMillis")
    suspend fun getAll(): List<MealPhotoAttachment>

    @Query("SELECT storageKey FROM meal_photo_attachments")
    suspend fun getAllStorageKeys(): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(attachment: MealPhotoAttachment)

    @Query("DELETE FROM meal_photo_attachments WHERE mealId = :mealId")
    suspend fun deleteForMeal(mealId: Long): Int

    @Query("DELETE FROM meal_photo_attachments WHERE attachmentId = :attachmentId")
    suspend fun deleteById(attachmentId: String): Int
}
