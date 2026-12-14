package com.omnihealth.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "sleep_entries",
    indices = [
        Index(value = ["sleepDate", "startAtEpochMillis"]),
        Index(value = ["sourceRecordId", "sleepDate"], unique = true),
    ],
)
data class SleepEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startAtEpochMillis: Long,
    val endAtEpochMillis: Long,
    val durationMinutes: Long,
    val sleepDate: String,
    val timeZoneId: String,
    val source: String = "MANUAL",
    val sourceRecordId: String? = null,
)
