package com.omnihealth.app.data

import androidx.room.withTransaction

/** Consistent Room snapshot and atomic replacement for the JSON v1 user-record scope only. */
internal class UserRecordsBackupRepository(private val database: OmniDatabase) {
    suspend fun countAllActiveTrainingSessions(): Int = database.trainingDao().countActive()

    suspend fun countMealPhotoAttachments(): Int = database.mealPhotoAttachmentDao().countAll()

    suspend fun snapshot(createdAtEpochMillis: Long = System.currentTimeMillis()): UserRecordsBackupV1 {
        val snapshot = database.withTransaction { snapshotInTransaction(createdAtEpochMillis) }
        UserRecordsBackupCodecV1.validateBackup(snapshot)
        return snapshot
    }

    internal suspend fun snapshotInTransaction(createdAtEpochMillis: Long): UserRecordsBackupV1 {
            val recordCount = database.mealDao().countForBackup() +
                database.hydrationDao().countForBackup() +
                database.weightDao().countForBackup() +
                database.moodDao().countForBackup() +
                database.heartRateDao().countForBackup() +
                database.stepCountDao().countForBackup() +
                database.sleepDao().countForBackup() +
                database.trainingDao().countForBackup()
            UserRecordsBackupExportPolicy.requireRecordCount(recordCount)
            return UserRecordsBackupV1(
                createdAtEpochMillis = createdAtEpochMillis,
                meals = database.mealDao().getAllForBackup().map {
                    MealRecordV1(it.title, it.note, it.mealType, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.caloriesKcal, it.nutritionStatus)
                },
                hydration = database.hydrationDao().getAllForBackup().map {
                    HydrationRecordV1(it.volumeMl, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.source)
                },
                weights = database.weightDao().getAllForBackup().map {
                    WeightRecordV1(it.weightKg, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.source)
                },
                moods = database.moodDao().getAllForBackup().map {
                    MoodRecordV1(it.moodLevel, it.note, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.source)
                },
                heartRates = database.heartRateDao().getAllForBackup().map {
                    HeartRateRecordV1(it.beatsPerMinute, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.source)
                },
                steps = database.stepCountDao().getAllForBackup().map {
                    StepsRecordV1(it.steps, it.occurredAtEpochMillis, it.localDate, it.timeZoneId, it.source)
                },
                sleep = database.sleepDao().getAllForBackup().map {
                    SleepRecordV1(it.startAtEpochMillis, it.endAtEpochMillis, it.durationMinutes, it.sleepDate, it.timeZoneId, it.source)
                },
                trainingSessions = database.trainingDao().getAllForBackup().map {
                    TrainingRecordV1(it.title, it.startedAtEpochMillis, it.endedAtEpochMillis, it.durationSeconds, it.pausedAtEpochMillis, it.totalPausedMillis, it.localDate, it.timeZoneId, it.source)
                },
            )
    }

    internal suspend fun replaceUserRecordsV2(backup: UserRecordsBackupV1, mealRefs: List<String>, attachments: List<Pair<String, MealPhotoBackupContainerV2.AttachmentDescriptor>>, storageKeys: List<String>, restoreOperationId: String) {
        UserRecordsBackupCodecV1.validateBackup(backup)
        require(backup.meals.size == mealRefs.size && mealRefs.distinct().size == mealRefs.size) { "PHOTO_BACKUP_MEAL_MAPPING_MISMATCH" }
        require(attachments.size == storageKeys.size && attachments.all { it.first in mealRefs }) { "PHOTO_BACKUP_DANGLING_MEAL_REF" }
        database.withTransaction {
            // Caller handles old file cleanup after commit; cascade removes only old metadata.
            database.mealDao().deleteAllForBackup()
            database.hydrationDao().deleteAllForBackup()
            database.weightDao().deleteAllForBackup()
            database.moodDao().deleteAllForBackup()
            database.heartRateDao().deleteAllForBackup()
            database.stepCountDao().deleteAllForBackup()
            database.sleepDao().deleteAllForBackup()
            database.trainingDao().deleteAllForBackup()
            val newIds = HashMap<String, Long>()
            backup.meals.forEachIndexed { index, meal -> newIds[mealRefs[index]] = database.mealDao().insert(meal.toEntity()) }
            database.hydrationDao().insertAllForBackup(backup.hydration.map { it.toEntity() })
            database.weightDao().insertAllForBackup(backup.weights.map { it.toEntity() })
            database.moodDao().insertAllForBackup(backup.moods.map { it.toEntity() })
            database.heartRateDao().insertAllForBackup(backup.heartRates.map { it.toEntity() })
            database.stepCountDao().insertAllForBackup(backup.steps.map { it.toEntity() })
            database.sleepDao().insertAllForBackup(backup.sleep.map { it.toEntity() })
            require(database.trainingDao().countActive() + backup.trainingSessions.count { it.endedAtEpochMillis == null } <= 1) { "PHOTO_BACKUP_ACTIVE_TRAINING_CONFLICT" }
            database.trainingDao().insertAllForBackup(backup.trainingSessions.map { it.toEntity() })
            attachments.forEachIndexed { index, (mealRef, descriptor) ->
                database.mealPhotoAttachmentDao().insert(MealPhotoAttachment(
                    attachmentId = java.util.UUID.randomUUID().toString().replace("-", ""),
                    mealId = newIds[mealRef] ?: error("PHOTO_BACKUP_DANGLING_MEAL_REF"),
                    storageKey = storageKeys[index], mimeType = descriptor.mimeType,
                    byteLength = descriptor.byteLength, sha256 = descriptor.sha256,
                    createdAtEpochMillis = backup.createdAtEpochMillis,
                ))
            }
            check(database.photoRestoreJournalDao().deleteOperation(restoreOperationId) == 1) {
                "PHOTO_BACKUP_RESTORE_JOURNAL_MISSING_AT_COMMIT"
            }
        }
    }

    /** Replaces only the user-record scope. Provider caches and sync metadata remain untouched. */
    suspend fun replaceUserRecords(backup: UserRecordsBackupV1) {
        val recordCount = backup.meals.size.toLong() + backup.hydration.size + backup.weights.size + backup.moods.size +
            backup.heartRates.size + backup.steps.size + backup.sleep.size + backup.trainingSessions.size
        UserRecordsBackupExportPolicy.requireRecordCount(recordCount)
        // Revalidate even when called outside the SAF decoder, before opening the write transaction.
        val validated = backup
        UserRecordsBackupCodecV1.validateBackup(validated)
        require(validated.trainingSessions.count { it.endedAtEpochMillis == null } <= 1) {
            "Backup contains multiple active training sessions"
        }

        database.withTransaction {
            require(database.mealPhotoAttachmentDao().countAll() == 0) {
                "BACKUP_V1_CANNOT_RESTORE_WITH_MEAL_PHOTO_ATTACHMENTS"
            }
            database.mealDao().deleteAllForBackup()
            database.hydrationDao().deleteAllForBackup()
            database.weightDao().deleteAllForBackup()
            database.moodDao().deleteAllForBackup()
            database.heartRateDao().deleteAllForBackup()
            database.stepCountDao().deleteAllForBackup()
            database.sleepDao().deleteAllForBackup()
            database.trainingDao().deleteAllForBackup()

            database.mealDao().insertAllForBackup(validated.meals.map { it.toEntity() })
            database.hydrationDao().insertAllForBackup(validated.hydration.map { it.toEntity() })
            database.weightDao().insertAllForBackup(validated.weights.map { it.toEntity() })
            database.moodDao().insertAllForBackup(validated.moods.map { it.toEntity() })
            database.heartRateDao().insertAllForBackup(validated.heartRates.map { it.toEntity() })
            database.stepCountDao().insertAllForBackup(validated.steps.map { it.toEntity() })
            database.sleepDao().insertAllForBackup(validated.sleep.map { it.toEntity() })

            val existingActiveCount = database.trainingDao().countActive()
            val restoredActiveCount = validated.trainingSessions.count { it.endedAtEpochMillis == null }
            require(existingActiveCount + restoredActiveCount <= 1) { "Restore would create multiple active training sessions" }
            database.trainingDao().insertAllForBackup(validated.trainingSessions.map { it.toEntity() })
        }
    }

    private fun MealRecordV1.toEntity() = MealEntity(
        title = title, note = note, mealType = mealType, occurredAtEpochMillis = occurredAtEpochMillis,
        localDate = localDate, timeZoneId = timeZoneId, caloriesKcal = caloriesKcal, nutritionStatus = nutritionStatus,
    )

    private fun HydrationRecordV1.toEntity() = HydrationEntry(
        volumeMl = volumeMl, occurredAtEpochMillis = occurredAtEpochMillis, localDate = localDate, timeZoneId = timeZoneId, source = source,
    )

    private fun WeightRecordV1.toEntity() = WeightEntry(
        weightKg = weightKg, occurredAtEpochMillis = occurredAtEpochMillis, localDate = localDate, timeZoneId = timeZoneId, source = source,
    )

    private fun MoodRecordV1.toEntity() = MoodEntry(
        moodLevel = moodLevel, note = note, occurredAtEpochMillis = occurredAtEpochMillis, localDate = localDate, timeZoneId = timeZoneId, source = source,
    )

    private fun HeartRateRecordV1.toEntity() = HeartRateEntry(
        beatsPerMinute = beatsPerMinute, occurredAtEpochMillis = occurredAtEpochMillis, localDate = localDate, timeZoneId = timeZoneId, source = source,
    )

    private fun StepsRecordV1.toEntity() = StepCountEntry(
        steps = steps, occurredAtEpochMillis = occurredAtEpochMillis, localDate = localDate, timeZoneId = timeZoneId,
        source = source, sourceRecordId = null,
    )

    private fun SleepRecordV1.toEntity() = SleepEntry(
        startAtEpochMillis = startAtEpochMillis, endAtEpochMillis = endAtEpochMillis, durationMinutes = durationMinutes,
        sleepDate = sleepDate, timeZoneId = timeZoneId, source = source, sourceRecordId = null,
    )

    private fun TrainingRecordV1.toEntity() = TrainingSession(
        title = title, startedAtEpochMillis = startedAtEpochMillis, endedAtEpochMillis = endedAtEpochMillis,
        durationSeconds = durationSeconds, pausedAtEpochMillis = pausedAtEpochMillis, totalPausedMillis = totalPausedMillis,
        localDate = localDate, timeZoneId = timeZoneId, source = source,
    )
}
