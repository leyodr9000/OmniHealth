package com.omnihealth.app.data

import android.content.Context
import android.content.SharedPreferences

/** Latest startup reconciliation summary only; not a crash journal or proof of recovery. */
internal object PhotoStoreReconciliationDiagnostics {
    const val PREFERENCES_NAME = "photo_store_reconciliation"
    private const val SCHEMA_VERSION = 1
    private const val VERSION = "schema_version"
    private const val LAST_RUN = "last_run_epoch_ms"
    private const val CHECKED_REFERENCES = "checked_references"
    private const val MISSING_REFERENCES = "missing_references"
    private const val INVALID_REFERENCES = "invalid_references"
    private const val DELETED_STAGING = "deleted_staging"
    private const val DELETED_ORPHANS = "deleted_orphans"
    private const val FAILED_STAGING = "failed_staging_deletes"
    private const val FAILED_ORPHANS = "failed_orphan_deletes"

    data class Summary(
        val lastRunEpochMillis: Long,
        val checkedReferences: Int,
        val missingReferences: Int,
        val invalidReferences: Int,
        val deletedStagingFiles: Int,
        val deletedOrphanFiles: Int,
        val failedStagingDeletes: Int,
        val failedOrphanDeletes: Int,
    )

    fun record(context: Context, timestamp: Long, report: MealPhotoFileStore.ReconcileReport): Boolean =
        record(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE), timestamp, report)

    @Suppress("UseKtx")
    internal fun record(preferences: SharedPreferences, timestamp: Long, report: MealPhotoFileStore.ReconcileReport): Boolean =
        preferences.edit()
            .putInt(VERSION, SCHEMA_VERSION)
            .putLong(LAST_RUN, timestamp)
            .putInt(CHECKED_REFERENCES, report.checkedReferenceCount)
            .putInt(MISSING_REFERENCES, report.missingReferencedKeys.size)
            .putInt(INVALID_REFERENCES, report.invalidReferencedKeys.size)
            .putInt(DELETED_STAGING, report.deletedStagingFiles)
            .putInt(DELETED_ORPHANS, report.deletedOrphanFiles)
            .putInt(FAILED_STAGING, report.failedStagingDeletes)
            .putInt(FAILED_ORPHANS, report.failedOrphanDeletes)
            .commit()

    fun read(context: Context): Summary? =
        read(context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE))

    internal fun read(preferences: SharedPreferences): Summary? {
        if (preferences.getInt(VERSION, -1) != SCHEMA_VERSION) return null
        val required = listOf(LAST_RUN, CHECKED_REFERENCES, MISSING_REFERENCES, INVALID_REFERENCES, DELETED_STAGING, DELETED_ORPHANS, FAILED_STAGING, FAILED_ORPHANS)
        if (required.any { !preferences.contains(it) }) return null
        if (preferences.getLong(LAST_RUN, 0L) <= 0L) return null
        return Summary(
            lastRunEpochMillis = preferences.getLong(LAST_RUN, 0L),
            checkedReferences = preferences.getInt(CHECKED_REFERENCES, 0),
            missingReferences = preferences.getInt(MISSING_REFERENCES, 0),
            invalidReferences = preferences.getInt(INVALID_REFERENCES, 0),
            deletedStagingFiles = preferences.getInt(DELETED_STAGING, 0),
            deletedOrphanFiles = preferences.getInt(DELETED_ORPHANS, 0),
            failedStagingDeletes = preferences.getInt(FAILED_STAGING, 0),
            failedOrphanDeletes = preferences.getInt(FAILED_ORPHANS, 0),
        )
    }
}
