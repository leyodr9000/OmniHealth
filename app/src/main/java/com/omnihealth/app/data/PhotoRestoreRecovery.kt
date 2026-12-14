package com.omnihealth.app.data

import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fail-closed recovery for the single durable v2 photo restore operation. */
internal class PhotoRestoreRecovery(
    private val database: OmniDatabase,
    private val fileStore: MealPhotoFileStore,
    private val readReferencedStorageKeys: suspend () -> Set<String> = {
        database.mealPhotoAttachmentDao().getAllStorageKeys().toSet()
    },
    private val deleteStagedBasename: (String) -> Boolean = fileStore::deleteStagedBasename,
    private val deleteFinalStorageKey: (String) -> Boolean = fileStore::delete,
) {
    /** Returns the number of resolved journal operations (currently zero or one). */
    suspend fun recoverPendingOperations(): Int = MealPhotoMutationGate.withLock {
        withContext(Dispatchers.IO) {
            val journal = database.photoRestoreJournalDao()
            val operations = journal.getPendingOperations()
            if (operations.isEmpty()) return@withContext 0
            check(operations.size == 1) { "PHOTO_RESTORE_RECOVERY_MULTIPLE_OPERATIONS" }
            val operation = operations.single()
            check(operation.singletonId == SINGLETON_ID) { "PHOTO_RESTORE_RECOVERY_INVALID_SINGLETON" }
            require(OPERATION_ID_PATTERN.matches(operation.operationId)) { "PHOTO_RESTORE_RECOVERY_INVALID_OPERATION_ID" }
            require(operation.state in KNOWN_STATES) { "PHOTO_RESTORE_RECOVERY_UNKNOWN_STATE" }
            require(operation.createdAtEpochMillis >= 0) { "PHOTO_RESTORE_RECOVERY_INVALID_TIMESTAMP" }

            // Validate the complete intent set and Room references before touching any file.
            val intents = journal.getFiles(operation.operationId)
            require(intents.size <= MealPhotoBackupContainerV2.MAX_ATTACHMENTS) { "PHOTO_RESTORE_RECOVERY_TOO_MANY_FILES" }
            var totalBytes = 0L
            intents.forEach { intent ->
                validateIntent(intent)
                totalBytes = Math.addExact(totalBytes, intent.byteLength)
                require(totalBytes <= MealPhotoBackupContainerV2.MAX_ATTACHMENT_TOTAL_BYTES) {
                    "PHOTO_RESTORE_RECOVERY_TOTAL_BYTES_EXCEEDED"
                }
            }
            require(intents.all { it.operationId == operation.operationId }) { "PHOTO_RESTORE_RECOVERY_OPERATION_MISMATCH" }
            require(intents.map { it.stagedBasename }.distinct().size == intents.size) { "PHOTO_RESTORE_RECOVERY_DUPLICATE_STAGING_PATH" }
            require(intents.map { it.finalStorageKey }.distinct().size == intents.size) { "PHOTO_RESTORE_RECOVERY_DUPLICATE_FINAL_KEY" }

            val referencedKeys = readReferencedStorageKeys()
            check(intents.none { it.finalStorageKey in referencedKeys }) { "PHOTO_RESTORE_RECOVERY_REFERENCED_FINAL_KEY" }
            // Validate every explicit filesystem target before deleting anything, so one malformed later
            // intent cannot cause partial cleanup of earlier entries before fail-closed retention.
            intents.forEach(::validatePaths)

            intents.forEach { intent -> recoverIntent(operation.state, intent) }
            check(journal.deleteOperation(operation.operationId) == 1) { "PHOTO_RESTORE_RECOVERY_JOURNAL_DELETE_FAILED" }
            1
        }
    }

    private fun validateIntent(intent: PhotoRestoreFileIntent) {
        require(OPERATION_ID_PATTERN.matches(intent.operationId)) { "PHOTO_RESTORE_RECOVERY_INVALID_OPERATION_ID" }
        require(STAGED_BASENAME_PATTERN.matches(intent.stagedBasename)) { "PHOTO_RESTORE_RECOVERY_INVALID_STAGED_BASENAME" }
        MealPhotoImportPolicy.validateStorageKey(intent.finalStorageKey)
        require(intent.byteLength in 1..MealPhotoImportPolicy.MAX_PHOTO_BYTES.toLong()) { "PHOTO_RESTORE_RECOVERY_INVALID_LENGTH" }
        require(SHA256_PATTERN.matches(intent.sha256)) { "PHOTO_RESTORE_RECOVERY_INVALID_HASH" }
    }

    private fun validatePaths(intent: PhotoRestoreFileIntent) {
        val staged = File(fileStore.stagingDirectory(), intent.stagedBasename)
        check(staged.canonicalFile.parentFile == fileStore.stagingDirectory().canonicalFile) {
            "PHOTO_RESTORE_RECOVERY_INVALID_STAGING_PATH"
        }
        check(!java.nio.file.Files.isSymbolicLink(staged.toPath())) { "PHOTO_RESTORE_RECOVERY_INVALID_STAGING_PATH" }
        val finalFile = fileStore.getFile(intent.finalStorageKey)
        check(finalFile.canonicalFile.parentFile == finalFile.parentFile?.canonicalFile) {
            "PHOTO_RESTORE_RECOVERY_INVALID_FINAL_PATH"
        }
        check(!java.nio.file.Files.isSymbolicLink(finalFile.toPath())) { "PHOTO_RESTORE_RECOVERY_INVALID_FINAL_PATH" }
    }

    private fun recoverIntent(operationState: String, intent: PhotoRestoreFileIntent) {
        val staged = File(fileStore.stagingDirectory(), intent.stagedBasename)
        val finalFile = fileStore.getFile(intent.finalStorageKey)

        if (operationState == STATE_PREPARED || operationState == STATE_ROLLING_BACK) {
            // Promotion is forbidden before PROMOTING is durable. These states only own listed stage paths;
            // even a matching final file can be an unrelated collision and must remain untouched.
            if (staged.exists()) {
                check(staged.isFile) { "PHOTO_RESTORE_RECOVERY_INVALID_STAGED_FILE" }
                check(deleteStagedBasename(intent.stagedBasename) && !staged.exists()) {
                    "PHOTO_RESTORE_RECOVERY_STAGED_DELETE_FAILED"
                }
            }
            return
        }

        check(operationState == STATE_PROMOTING) { "PHOTO_RESTORE_RECOVERY_UNKNOWN_STATE" }
        if (staged.exists()) {
            check(staged.isFile) { "PHOTO_RESTORE_RECOVERY_INVALID_STAGED_FILE" }
            check(deleteStagedBasename(intent.stagedBasename) && !staged.exists()) {
                "PHOTO_RESTORE_RECOVERY_STAGED_DELETE_FAILED"
            }
            // A final alongside its source staging file may be a pre-existing collision.
            return
        }

        if (!finalFile.exists()) return // Already cleaned: safe to retry.
        check(finalFile.isFile && fileStore.verify(intent.finalStorageKey, intent.byteLength, intent.sha256)) {
            "PHOTO_RESTORE_RECOVERY_FINAL_FILE_UNVERIFIABLE"
        }
        check(deleteFinalStorageKey(intent.finalStorageKey) && !finalFile.exists()) {
            "PHOTO_RESTORE_RECOVERY_FINAL_DELETE_FAILED"
        }
    }

    private companion object {
        const val SINGLETON_ID = 1
        const val STATE_PREPARED = "PREPARED"
        const val STATE_PROMOTING = "PROMOTING"
        const val STATE_ROLLING_BACK = "ROLLING_BACK"
        val KNOWN_STATES = setOf(STATE_PREPARED, STATE_PROMOTING, STATE_ROLLING_BACK)
        val OPERATION_ID_PATTERN = Regex("^[0-9a-f]{32}$")
        val STAGED_BASENAME_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
        val SHA256_PATTERN = Regex("^[0-9a-f]{64}$")
    }
}
