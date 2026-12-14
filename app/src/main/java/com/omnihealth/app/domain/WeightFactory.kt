package com.omnihealth.app.domain

import com.omnihealth.app.data.WeightEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class WeightSummary(val entryCount: Int, val latestKg: Double?)

fun newWeightEntry(
    weightKg: Double,
    selectedDate: LocalDate,
    zoneId: ZoneId,
    now: Instant,
): WeightEntry {
    require(weightKg.isFinite() && weightKg in 1.0..500.0) { "weightKg must be between 1 and 500" }
    val occurredAt = if (selectedDate == now.atZone(zoneId).toLocalDate()) {
        now
    } else {
        selectedDate.atTime(12, 0).atZone(zoneId).toInstant()
    }
    return WeightEntry(
        weightKg = weightKg,
        occurredAtEpochMillis = occurredAt.toEpochMilli(),
        localDate = selectedDate.toString(),
        timeZoneId = zoneId.id,
    )
}

fun summarizeWeight(entries: List<WeightEntry>): WeightSummary = WeightSummary(
    entryCount = entries.size,
    latestKg = entries.maxByOrNull { it.occurredAtEpochMillis }?.weightKg,
)
