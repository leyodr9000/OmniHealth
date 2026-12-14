package com.omnihealth.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_13_14 = object : Migration(13, 14) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `photo_restore_operations` (
                `singletonId` INTEGER NOT NULL PRIMARY KEY,
                `operationId` TEXT NOT NULL,
                `state` TEXT NOT NULL,
                `createdAtEpochMillis` INTEGER NOT NULL
            )""".trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_photo_restore_operations_operationId` ON `photo_restore_operations` (`operationId`)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `photo_restore_files` (
                `operationId` TEXT NOT NULL,
                `stagedBasename` TEXT NOT NULL,
                `finalStorageKey` TEXT NOT NULL,
                `byteLength` INTEGER NOT NULL,
                `sha256` TEXT NOT NULL,
                PRIMARY KEY(`operationId`, `stagedBasename`),
                FOREIGN KEY(`operationId`) REFERENCES `photo_restore_operations`(`operationId`) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_photo_restore_files_finalStorageKey` ON `photo_restore_files` (`finalStorageKey`)")
    }
}

val MIGRATION_12_13 = object : Migration(12, 13) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `meal_photo_attachments` (
                `attachmentId` TEXT NOT NULL,
                `mealId` INTEGER NOT NULL,
                `storageKey` TEXT NOT NULL,
                `mimeType` TEXT NOT NULL,
                `byteLength` INTEGER NOT NULL,
                `sha256` TEXT NOT NULL,
                `createdAtEpochMillis` INTEGER NOT NULL,
                PRIMARY KEY(`attachmentId`),
                FOREIGN KEY(`mealId`) REFERENCES `meals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )""".trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_meal_photo_attachments_mealId` ON `meal_photo_attachments` (`mealId`)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_meal_photo_attachments_storageKey` ON `meal_photo_attachments` (`storageKey`)")
    }
}

val MIGRATION_11_12 = object : Migration(11, 12) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE training_sessions ADD COLUMN pausedAtEpochMillis INTEGER")
        db.execSQL("ALTER TABLE training_sessions ADD COLUMN totalPausedMillis INTEGER NOT NULL DEFAULT 0")
    }
}

val MIGRATION_10_11 = object : Migration(10, 11) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP INDEX IF EXISTS `index_sleep_entries_sourceRecordId`")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_sleep_entries_sourceRecordId_sleepDate` " +
                "ON `sleep_entries` (`sourceRecordId`, `sleepDate`)",
        )
    }
}

val MIGRATION_9_10 = object : Migration(9, 10) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sleep_entries ADD COLUMN sourceRecordId TEXT")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sleep_entries_sourceRecordId` ON `sleep_entries` (`sourceRecordId`)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `health_connect_sync_states` (
                `recordType` TEXT NOT NULL,
                `localDate` TEXT NOT NULL,
                `lastAttemptAtEpochMillis` INTEGER NOT NULL,
                `lastSuccessfulSyncAtEpochMillis` INTEGER,
                `status` TEXT NOT NULL,
                `recordCount` INTEGER NOT NULL,
                `errorType` TEXT,
                PRIMARY KEY(`recordType`, `localDate`)
            )""".trimIndent(),
        )
    }
}

val MIGRATION_8_9 = object : Migration(8, 9) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `health_connect_steps` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `sourceRecordId` TEXT NOT NULL,
                `steps` INTEGER NOT NULL,
                `startAtEpochMillis` INTEGER NOT NULL,
                `endAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_health_connect_steps_sourceRecordId` ON `health_connect_steps` (`sourceRecordId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_health_connect_steps_localDate` ON `health_connect_steps` (`localDate`)")
    }
}

val MIGRATION_7_8 = object : Migration(7, 8) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `step_count_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `steps` INTEGER NOT NULL,
                `occurredAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL,
                `sourceRecordId` TEXT
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_step_count_entries_localDate_source` " +
                "ON `step_count_entries` (`localDate`, `source`)",
        )
    }
}

val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `training_sessions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `startedAtEpochMillis` INTEGER NOT NULL,
                `endedAtEpochMillis` INTEGER,
                `durationSeconds` INTEGER,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_training_sessions_localDate_startedAtEpochMillis` " +
                "ON `training_sessions` (`localDate`, `startedAtEpochMillis`)",
        )
    }
}

val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `sleep_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `startAtEpochMillis` INTEGER NOT NULL,
                `endAtEpochMillis` INTEGER NOT NULL,
                `durationMinutes` INTEGER NOT NULL,
                `sleepDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_sleep_entries_sleepDate_startAtEpochMillis` " +
                "ON `sleep_entries` (`sleepDate`, `startAtEpochMillis`)",
        )
    }
}

val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `heart_rate_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `beatsPerMinute` INTEGER NOT NULL,
                `occurredAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_heart_rate_entries_localDate_occurredAtEpochMillis` " +
                "ON `heart_rate_entries` (`localDate`, `occurredAtEpochMillis`)",
        )
    }
}

val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `mood_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `moodLevel` INTEGER NOT NULL,
                `note` TEXT NOT NULL,
                `occurredAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_mood_entries_localDate_occurredAtEpochMillis` " +
                "ON `mood_entries` (`localDate`, `occurredAtEpochMillis`)",
        )
    }
}

val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `weight_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `weightKg` REAL NOT NULL,
                `occurredAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_weight_entries_localDate_occurredAtEpochMillis` " +
                "ON `weight_entries` (`localDate`, `occurredAtEpochMillis`)",
        )
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `hydration_entries` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `volumeMl` INTEGER NOT NULL,
                `occurredAtEpochMillis` INTEGER NOT NULL,
                `localDate` TEXT NOT NULL,
                `timeZoneId` TEXT NOT NULL,
                `source` TEXT NOT NULL
            )""".trimIndent(),
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_hydration_entries_localDate_occurredAtEpochMillis` " +
                "ON `hydration_entries` (`localDate`, `occurredAtEpochMillis`)",
        )
    }
}
