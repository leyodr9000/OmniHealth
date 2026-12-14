package com.omnihealth.app.data

import androidx.room.withTransaction
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Restores a fully staged v2 container; pre-commit file changes are compensated best-effort on failure. */
internal class MealPhotoBackupRestoreRepository(
    private val database: OmniDatabase,
    private val fileStore: MealPhotoFileStore,
    private val recordsRepository: UserRecordsBackupRepository,
    private val deleteStorageKey: (String) -> Boolean = fileStore::delete,
    private val afterRoomReplace: () -> Unit = {},
    private val afterPromote: (Int) -> Unit = {},
    private val readReferencedStorageKeys: suspend () -> Set<String> = { database.mealPhotoAttachmentDao().getAllStorageKeys().toSet() },
) {
    suspend fun restore(container: MealPhotoBackupContainerV2.StagedContainer) {
        check(container.claimForRestore()) { "PHOTO_BACKUP_STAGING_ALREADY_CLAIMED" }
        var enteredMutation = false
        try {
            MealPhotoMutationGate.withLock {
                withContext(Dispatchers.IO) {
                    enteredMutation = true
                    val promoted = ArrayList<MealPhotoFileStore.StagedPhoto>()
                    var committed = false
                    var roomReplaceAttempted = false
                    var journalOperationId: String? = null
                    try {
                        val (backup, mealRefs) = MealPhotoBackupContainerV2.decodePortableRecords(
                            container.parsed.recordsJson,
                            container.parsed.attachments,
                        )
                        require(container.stagedPhotos.size == container.parsed.attachments.size) { "PHOTO_BACKUP_STAGING_MISMATCH" }
                        require(
                            container.stagedPhotos.map { it.storageKey }.distinct().size == container.stagedPhotos.size &&
                                container.stagedPhotos.map { it.file.name }.distinct().size == container.stagedPhotos.size &&
                                container.parsed.attachments.map { it.mealRef }.distinct().size == container.parsed.attachments.size,
                        ) { "PHOTO_BACKUP_STAGING_INTENT_DUPLICATE" }
                        val oldAttachments = database.mealPhotoAttachmentDao().getAll()
                        require(container.stagedPhotos.indices.all { index ->
                            val photo = container.stagedPhotos[index]
                            val descriptor = container.parsed.attachments[index]
                            photo.mimeType == descriptor.mimeType && photo.byteLength == descriptor.byteLength && photo.sha256 == descriptor.sha256 &&
                                photo.file.parentFile?.name == ".staging" && photo.file.name.matches(STAGED_BASENAME_PATTERN) &&
                                runCatching { MealPhotoImportPolicy.validateStorageKey(photo.storageKey) }.isSuccess
                        }) { "PHOTO_BACKUP_STAGING_INTENT_INVALID" }
                        val operationId = UUID.randomUUID().toString().replace("-", "")
                        val journal = database.photoRestoreJournalDao()
                        database.withTransaction {
                            check(journal.getPendingOperations().isEmpty()) { "PHOTO_BACKUP_RESTORE_ALREADY_PENDING" }
                            journal.insertOperation(PhotoRestoreOperation(
                                singletonId = 1,
                                operationId = operationId,
                                state = JOURNAL_PREPARED,
                                createdAtEpochMillis = System.currentTimeMillis(),
                            ))
                            journal.insertFiles(container.stagedPhotos.map { photo ->
                                PhotoRestoreFileIntent(
                                    operationId = operationId,
                                    stagedBasename = photo.file.name,
                                    finalStorageKey = photo.storageKey,
                                    byteLength = photo.byteLength,
                                    sha256 = photo.sha256,
                                )
                            })
                        }
                        journalOperationId = operationId
                        check(journal.updateState(operationId, JOURNAL_PROMOTING) == 1) { "PHOTO_BACKUP_RESTORE_JOURNAL_STATE_UPDATE_FAILED" }
                        val restoreContext = currentCoroutineContext()
                        container.stagedPhotos.forEachIndexed { index, photo ->
                            restoreContext.ensureActive()
                            fileStore.promote(photo)
                            promoted += photo
                            afterPromote(index + 1)
                        }
                        restoreContext.ensureActive()
                        val descriptorsAndRefs = container.parsed.attachments.map { descriptor -> descriptor.mealRef to descriptor }
                        roomReplaceAttempted = true
                        withContext(NonCancellable) {
                            recordsRepository.replaceUserRecordsV2(
                                backup,
                                mealRefs,
                                descriptorsAndRefs,
                                container.stagedPhotos.map { it.storageKey },
                                restoreOperationId = operationId,
                            )
                            afterRoomReplace()
                            committed = true
                        }
                        runCatching {
                            val currentAttachments = database.mealPhotoAttachmentDao().getAll()
                            val currentKeys = currentAttachments.map { it.storageKey }.toSet()
                            var failedOldFileDeletes = 0
                            oldAttachments.filterNot { it.storageKey in currentKeys }.forEach { old ->
                                val deleted = runCatching { deleteStorageKey(old.storageKey) }.getOrDefault(false)
                                if (!deleted) failedOldFileDeletes++
                            }
                            val invalidCurrentFiles = currentAttachments.count { attachment ->
                                !runCatching { fileStore.verify(attachment.storageKey, attachment.byteLength, attachment.sha256) }.getOrDefault(false)
                            }
                            if (failedOldFileDeletes > 0 || invalidCurrentFiles > 0) {
                                android.util.Log.w("OmniHealthPhotoRestore", "Post-commit diagnostics failedOldDeletes=$failedOldFileDeletes invalidReferencedFiles=$invalidCurrentFiles")
                            }
                        }.onFailure { android.util.Log.w("OmniHealthPhotoRestore", "Post-commit file reconciliation failed; Room restore already committed", it) }
                    } catch (error: Throwable) {
                        if (!committed) withContext(NonCancellable + Dispatchers.IO) {
                            val operationId = journalOperationId
                            if (operationId == null) {
                                // The journal transaction did not return successfully. If it committed ambiguously,
                                // leave the staged files alone; startup recovery can inspect any durable intent.
                                android.util.Log.w("OmniHealthPhotoRestore", "Restore journal creation outcome uncertain; retaining staged files", error)
                            } else {
                                val pendingState = runCatching {
                                    val operations = database.photoRestoreJournalDao().getPendingOperations()
                                    when {
                                        operations.isEmpty() -> null
                                        operations.size == 1 && operations.single().singletonId == 1 && operations.single().operationId == operationId -> operations.single().state
                                        else -> JOURNAL_QUERY_UNCERTAIN
                                    }
                                }.onFailure {
                                    android.util.Log.w("OmniHealthPhotoRestore", "Could not inspect restore journal after failure; retaining owned files", it)
                                }.getOrElse { JOURNAL_QUERY_UNCERTAIN }
                                val referencedKeysAfterFailure = runCatching { readReferencedStorageKeys() }.onFailure {
                                    android.util.Log.w("OmniHealthPhotoRestore", "Could not determine whether Room references restore files; retaining them", it)
                                }.getOrNull()
                                when {
                                    pendingState == null && roomReplaceAttempted && referencedKeysAfterFailure != null &&
                                        container.stagedPhotos.all { it.storageKey in referencedKeysAfterFailure } -> {
                                        // The operation row is deleted in the same Room transaction as replacement;
                                        // the DB key check is an additional conservative guard before retaining.
                                        committed = true
                                    }
                                    pendingState == null -> {
                                        android.util.Log.w("OmniHealthPhotoRestore", "Restore journal missing or outcome uncertain; retaining files")
                                    }
                                    pendingState != JOURNAL_PREPARED && pendingState != JOURNAL_PROMOTING && pendingState != JOURNAL_ROLLING_BACK -> {
                                        android.util.Log.w("OmniHealthPhotoRestore", "Unknown restore journal state; retaining files state=$pendingState")
                                    }
                                    referencedKeysAfterFailure == null -> {
                                        android.util.Log.w("OmniHealthPhotoRestore", "Reference query failed; retaining restore files and journal")
                                    }
                                    else -> {
                                        val rollbackReady = if (pendingState == JOURNAL_ROLLING_BACK) {
                                            true
                                        } else {
                                            runCatching {
                                                database.photoRestoreJournalDao().updateState(operationId, JOURNAL_ROLLING_BACK) == 1
                                            }.onFailure {
                                                android.util.Log.w("OmniHealthPhotoRestore", "Could not persist ROLLING_BACK; retaining owned files and journal", it)
                                            }.getOrDefault(false)
                                        }
                                        if (!rollbackReady) {
                                            android.util.Log.w("OmniHealthPhotoRestore", "ROLLING_BACK state update failed or uncertain; retaining owned files and journal")
                                        } else {
                                            val cleaned = cleanupUncommittedFiles(container.stagedPhotos, referencedKeysAfterFailure)
                                            if (cleaned) {
                                                runCatching {
                                                    check(database.photoRestoreJournalDao().deleteOperation(operationId) == 1) {
                                                        "PHOTO_BACKUP_RESTORE_JOURNAL_DELETE_FAILED"
                                                    }
                                                }.onFailure {
                                                    android.util.Log.w("OmniHealthPhotoRestore", "Could not clear cleaned restore journal; retaining it for recovery", it)
                                                }
                                            } else {
                                                android.util.Log.w("OmniHealthPhotoRestore", "Could not prove all restore-owned files absent; keeping journal for recovery")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        throw error
                    }
                }
            }
        } catch (error: Throwable) {
            if (!enteredMutation) withContext(NonCancellable + Dispatchers.IO) {
                container.stagedPhotos.forEach { photo ->
                    if (!runCatching { fileStore.discard(photo) }.getOrDefault(false)) {
                        android.util.Log.w("OmniHealthPhotoRestore", "Restore cancelled before mutation gate; staged photo cleanup failed")
                    }
                }
            }
            throw error
        } finally {
            container.finishRestore()
        }
    }

    /**
     * Compensates only files provably owned by this restore. Atomic promotion removes the staged basename;
     * if the basename still exists, a same-key final file may be a pre-existing collision and is preserved.
     */
    private fun cleanupUncommittedFiles(photos: List<MealPhotoFileStore.StagedPhoto>, referencedKeys: Set<String>): Boolean {
        var complete = true
        photos.forEach { photo ->
            if (photo.storageKey in referencedKeys) {
                complete = false
                android.util.Log.w("OmniHealthPhotoRestore", "Retaining file referenced by Room during compensation")
                return@forEach
            }
            val stagedExists = runCatching { photo.file.exists() }.getOrElse {
                complete = false
                return@forEach
            }
            val finalFile = runCatching { fileStore.getFile(photo.storageKey) }.getOrElse {
                complete = false
                return@forEach
            }
            if (!stagedExists && finalFile.exists()) {
                val validOwnedFile = runCatching { fileStore.verify(photo.storageKey, photo.byteLength, photo.sha256) }.getOrDefault(false)
                if (!validOwnedFile || !runCatching { deleteStorageKey(photo.storageKey) }.getOrDefault(false) || finalFile.exists()) {
                    complete = false
                    return@forEach
                }
            }
            if (stagedExists) {
                if (!runCatching { fileStore.discard(photo) }.getOrDefault(false) || photo.file.exists()) {
                    complete = false
                }
            }
        }
        return complete
    }

    private companion object {
        const val JOURNAL_PREPARED = "PREPARED"
        const val JOURNAL_PROMOTING = "PROMOTING"
        const val JOURNAL_ROLLING_BACK = "ROLLING_BACK"
        const val JOURNAL_QUERY_UNCERTAIN = "JOURNAL_QUERY_UNCERTAIN"
        val STAGED_BASENAME_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    }
}
