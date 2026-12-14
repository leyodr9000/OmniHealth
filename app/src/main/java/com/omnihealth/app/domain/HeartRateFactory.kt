package com.omnihealth.app.domain

import com.omnihealth.app.data.HeartRateEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HeartRateSummary(val entryCount: Int, val latestBpm: Int?)

fun newHeartRateEntry(
    beatsPerMinute: Int,
    selectedDate: LocalDate,
    zoneId: ZoneId,
    now: Instant,
): HeartRateEntry {
    require(beatsPerMinute in 20..250) { "beatsPerMinute must be between 20 and 250" }
    val occurredAt = if (selectedDate == now.atZone(zoneId).toLocalDate()) {
        now
    } else {
        selectedDate.atTime(12, 0).atZone(zoneId).toInstant()
    }
    return HeartRateEntry(
        beatsPerMinute = beatsPerMinute,
        occurredAtEpochMillis = occurredAt.toEpochMilli(),
        localDate = selectedDate.toString(),
        timeZoneId = zoneId.id,
    )
}

fun summarizeHeartRate(entries: List<HeartRateEntry>): HeartRateSummary = HeartRateSummary(
    entryCount = entries.size,
    latestBpm = entries.maxByOrNull { it.occurredAtEpochMillis }?.beatsPerMinute,
)
