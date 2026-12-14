package com.omnihealth.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "training_sessions",
    indices = [Index(value = ["localDate", "startedAtEpochMillis"])],
)
data class TrainingSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long? = null,
    val durationSeconds: Long? = null,
    val pausedAtEpochMillis: Long? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val totalPausedMillis: Long = 0,
    val localDate: String,
    val timeZoneId: String,
    val source: String = "MANUAL_TIMER",
)
