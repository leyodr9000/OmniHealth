package com.omnihealth.app.domain

import com.omnihealth.app.data.HydrationEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class HydrationSummary(val entryCount: Int, val totalMl: Long)

fun newHydrationEntry(
    volumeMl: Int,
    selectedDate: LocalDate,
    zoneId: ZoneId,
    now: Instant,
): HydrationEntry {
    require(volumeMl in 1..5000) { "volumeMl must be between 1 and 5000" }
    val occurredAt = if (selectedDate == now.atZone(zoneId).toLocalDate()) {
        now
    } else {
        selectedDate.atTime(12, 0).atZone(zoneId).toInstant()
    }
    return HydrationEntry(
        volumeMl = volumeMl,
        occurredAtEpochMillis = occurredAt.toEpochMilli(),
        localDate = selectedDate.toString(),
        timeZoneId = zoneId.id,
    )
}

fun summarizeHydration(entries: List<HydrationEntry>): HydrationSummary = HydrationSummary(
    entryCount = entries.size,
    totalMl = entries.sumOf { it.volumeMl.toLong() },
)
