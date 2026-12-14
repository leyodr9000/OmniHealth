package com.omnihealth.app.domain

import com.omnihealth.app.data.MoodEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class MoodSummary(val entryCount: Int, val latestLevel: Int?)

val moodLabels = mapOf(1 to "很低落", 2 to "不太好", 3 to "一般", 4 to "不错", 5 to "很好")

fun newMoodEntry(
    moodLevel: Int,
    note: String,
    selectedDate: LocalDate,
    zoneId: ZoneId,
    now: Instant,
): MoodEntry {
    require(moodLevel in 1..5) { "moodLevel must be between 1 and 5" }
    val normalizedNote = note.trim()
    require(normalizedNote.length <= 500) { "note must be at most 500 characters" }
    val occurredAt = if (selectedDate == now.atZone(zoneId).toLocalDate()) {
        now
    } else {
        selectedDate.atTime(12, 0).atZone(zoneId).toInstant()
    }
    return MoodEntry(
        moodLevel = moodLevel,
        note = normalizedNote,
        occurredAtEpochMillis = occurredAt.toEpochMilli(),
        localDate = selectedDate.toString(),
        timeZoneId = zoneId.id,
    )
}

fun summarizeMood(entries: List<MoodEntry>): MoodSummary = MoodSummary(
    entryCount = entries.size,
    latestLevel = entries.maxByOrNull { it.occurredAtEpochMillis }?.moodLevel,
)
