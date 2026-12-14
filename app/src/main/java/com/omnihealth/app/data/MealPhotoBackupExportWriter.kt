package com.omnihealth.app.data

import java.io.OutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** SAF-independent lifecycle for v2 destination writes; caller owns URI and snapshot creation. */
internal object MealPhotoBackupExportWriter {
    suspend fun write(
        snapshot: suspend () -> MealPhotoBackupExportRepository.Snapshot,
        openOutput: () -> OutputStream?,
    ) = MealPhotoMutationGate.withLock {
        // Keep the snapshotted private files alive until the destination stream has consumed them.
        // This intentionally serializes photo mutations with provider writes; slow SAF providers can delay mutations.
        val candidate = snapshot()
        MealPhotoBackupContainerV2.validateForWrite(candidate.recordsJson, candidate.payloads)
        val output = openOutput() ?: error("PHOTO_BACKUP_OUTPUT_UNAVAILABLE")
        val coroutineContext = currentCoroutineContext()
        output.use {
            MealPhotoBackupContainerV2.writeTo(candidate.recordsJson, candidate.payloads, it) {
                coroutineContext.ensureActive()
            }
        }
        coroutineContext.ensureActive()
    }
}
