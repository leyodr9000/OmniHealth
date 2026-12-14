package com.omnihealth.app.data

import androidx.room.withTransaction
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Coordinates private-file promotion and Room reference insertion with compensation on DB failure. */
internal object MealPhotoMutationGate {
    private val mutex = Mutex()
    suspend fun <T> withLock(block: suspend () -> T): T = mutex.withLock { block() }
}

internal class MealPhotoRepository(
    private val database: OmniDatabase,
    private val fileStore: MealPhotoFileStore,
) {
    suspend fun attachPhoto(mealId: Long, source: InputStream, createdAtEpochMillis: Long = System.currentTimeMillis()): MealPhotoAttachment =
        MealPhotoMutationGate.withLock { attachPhotoLocked(mealId, source, createdAtEpochMillis) }

    private suspend fun attachPhotoLocked(mealId: Long, source: InputStream, createdAtEpochMillis: Long): MealPhotoAttachment =
        withContext(Dispatchers.IO) {
            val context = currentCoroutineContext()
            var staged: MealPhotoFileStore.StagedPhoto? = null
            var promoted = false
            var committed = false
            try {
                val stagedPhoto = fileStore.stage(source) { context.ensureActive() }
                staged = stagedPhoto
                context.ensureActive()
                val promotedFile = fileStore.promote(stagedPhoto)
                promoted = true
                val decoded = MealPhotoThumbnail.decode(promotedFile)
                    ?: throw IllegalArgumentException("MEAL_PHOTO_INVALID_IMAGE")
                decoded.recycle()
                val attachment = MealPhotoAttachment(
                    attachmentId = stagedPhoto.storageKey.substringBefore('.'),
                    mealId = mealId,
                    storageKey = stagedPhoto.storageKey,
                    mimeType = stagedPhoto.mimeType,
                    byteLength = stagedPhoto.byteLength,
                    sha256 = stagedPhoto.sha256,
                    createdAtEpochMillis = createdAtEpochMillis,
                )
                // Keep only the tiny commit non-cancellable so a committed row is never compensated away.
                withContext(NonCancellable) {
                    database.withTransaction { database.mealPhotoAttachmentDao().insert(attachment) }
                    committed = true
                }
                attachment
            } catch (error: Throwable) {
                if (!committed) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        if (promoted) staged?.let { fileStore.delete(it.storageKey) }
                        else staged?.let(fileStore::discard)
                    }
                }
                throw error
            }
        }

    suspend fun replacePhoto(mealId: Long, oldAttachmentId: String?, source: InputStream, createdAtEpochMillis: Long = System.currentTimeMillis()): MealPhotoAttachment =
        MealPhotoMutationGate.withLock { replacePhotoLocked(mealId, oldAttachmentId, source, createdAtEpochMillis) }

    private suspend fun replacePhotoLocked(mealId: Long, oldAttachmentId: String?, source: InputStream, createdAtEpochMillis: Long): MealPhotoAttachment =
        withContext(Dispatchers.IO) {
            val oldAttachments = database.mealPhotoAttachmentDao().getForMeal(mealId)
            require(oldAttachmentId == null || oldAttachments.any { it.attachmentId == oldAttachmentId }) { "MEAL_PHOTO_MEAL_MISMATCH" }
            val staged = fileStore.stage(source)
            var promoted = false
            var committed = false
            try {
                val promotedFile = fileStore.promote(staged)
                promoted = true
                require(MealPhotoThumbnail.decode(promotedFile) != null) { "MEAL_PHOTO_INVALID_IMAGE" }
                val replacement = MealPhotoAttachment(
                    attachmentId = staged.storageKey.substringBefore('.'), mealId = mealId,
                    storageKey = staged.storageKey, mimeType = staged.mimeType,
                    byteLength = staged.byteLength, sha256 = staged.sha256,
                    createdAtEpochMillis = createdAtEpochMillis,
                )
                withContext(NonCancellable) {
                    database.withTransaction {
                        database.mealPhotoAttachmentDao().deleteForMeal(mealId)
                        database.mealPhotoAttachmentDao().insert(replacement)
                    }
                    committed = true
                }
                oldAttachments.forEach { old -> runCatching { fileStore.delete(old.storageKey) } }
                replacement
            } catch (error: Throwable) {
                if (!committed) withContext(NonCancellable + Dispatchers.IO) {
                    if (promoted) fileStore.delete(staged.storageKey) else fileStore.discard(staged)
                }
                throw error
            }
        }

    suspend fun removeAttachment(attachmentId: String): Boolean = MealPhotoMutationGate.withLock {
        withContext(Dispatchers.IO) {
            val attachment = database.mealPhotoAttachmentDao().getById(attachmentId) ?: return@withContext false
            val removed = database.withTransaction { database.mealPhotoAttachmentDao().deleteById(attachmentId) == 1 }
            // A failed file delete leaves only an unreferenced private orphan, never a broken DB reference.
            if (removed) fileStore.delete(attachment.storageKey)
            removed
        }
    }
}
