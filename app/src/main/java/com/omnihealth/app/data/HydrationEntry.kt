package com.omnihealth.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "hydration_entries",
    indices = [Index(value = ["localDate", "occurredAtEpochMillis"])],
)
data class HydrationEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val volumeMl: Int,
    val occurredAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val source: String = "MANUAL",
)
