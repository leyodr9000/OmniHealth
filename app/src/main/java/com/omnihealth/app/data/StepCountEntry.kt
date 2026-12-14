package com.omnihealth.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "step_count_entries",
    indices = [Index(value = ["localDate", "source"], unique = true)],
)
data class StepCountEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val steps: Long,
    val occurredAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val source: String,
    val sourceRecordId: String? = null,
)
