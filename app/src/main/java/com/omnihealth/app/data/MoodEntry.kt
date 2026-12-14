package com.omnihealth.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "mood_entries",
    indices = [Index(value = ["localDate", "occurredAtEpochMillis"])],
)
data class MoodEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val moodLevel: Int,
    val note: String,
    val occurredAtEpochMillis: Long,
    val localDate: String,
    val timeZoneId: String,
    val source: String = "MANUAL",
)
