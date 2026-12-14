package com.omnihealth.app.data

import androidx.room.withTransaction

/** Consistent Room snapshot and validated private-file sources for the v2 photo container. */
internal class MealPhotoBackupExportRepository(
    private val database: OmniDatabase,
    private val fileStore: MealPhotoFileStore,
    private val recordsRepository: UserRecordsBackupRepository,
) {
    data class Snapshot(val recordsJson: String, val payloads: List<MealPhotoBackupContainerV2.PayloadSource>)

    suspend fun snapshot(): Snapshot {
        val candidate = database.withTransaction {
        val backup = recordsRepository.snapshotInTransaction(System.currentTimeMillis())
        UserRecordsBackupCodecV1.validateBackup(backup)
        val meals = database.mealDao().getAllForBackup()
        require(meals.size == backup.meals.size) { "PHOTO_BACKUP_SNAPSHOT_MEAL_MISMATCH" }
        val mealIndexById = meals.mapIndexed { index, meal -> meal.id to index }.toMap()
        val refs = MealPhotoBackupContainerV2.createPortableRecords(backup)
        val attachments = database.mealPhotoAttachmentDao().getAll()
        require(attachments.size <= MealPhotoBackupContainerV2.MAX_ATTACHMENTS) { "PHOTO_BACKUP_INVALID_ATTACHMENT_COUNT" }
        val sorted = attachments.sortedBy { mealIndexById[it.mealId] ?: Int.MAX_VALUE }
        val payloads = sorted.mapIndexed { index, attachment ->
            val mealIndex = mealIndexById[attachment.mealId] ?: error("PHOTO_BACKUP_ATTACHMENT_MEAL_MISSING")
            val key = refs.mealRefs[mealIndex]
            val descriptor = MealPhotoBackupContainerV2.AttachmentDescriptor(
                mealRef = key,
                mimeType = attachment.mimeType,
                byteLength = attachment.byteLength,
                sha256 = attachment.sha256,
                payloadIndex = index,
            )
            MealPhotoImportPolicy.validateMetadata(descriptor.mimeType, descriptor.byteLength, descriptor.sha256, attachment.storageKey)
            MealPhotoBackupContainerV2.PayloadSource(descriptor, attachment.storageKey) { fileStore.open(attachment.storageKey) }
        }
        Snapshot(refs.json, payloads)
        }
        candidate.payloads.forEach { source ->
            val storageKey = source.storageKey ?: error("PHOTO_BACKUP_STORAGE_KEY_MISSING")
            require(fileStore.verify(storageKey, source.descriptor.byteLength, source.descriptor.sha256)) { "PHOTO_BACKUP_ATTACHMENT_FILE_MISSING_OR_CORRUPT" }
        }
        return candidate
    }
}
