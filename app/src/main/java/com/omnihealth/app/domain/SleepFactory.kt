package com.omnihealth.app.domain

import com.omnihealth.app.data.SleepEntry
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class SleepSummary(val sessionCount: Int, val totalMinutes: Long, val latest: SleepEntry?)

/** Sleep date is the local calendar date on which the sleep interval starts (night-of convention). */
fun newSleepEntry(
    start: LocalDate,
    startTime: LocalTime,
    end: LocalDate,
    endTime: LocalTime,
    zoneId: ZoneId,
): SleepEntry {
    val startInstant = start.atTime(startTime).atZone(zoneId).toInstant()
    val endInstant = end.atTime(endTime).atZone(zoneId).toInstant()
    val minutes = Duration.between(startInstant, endInstant).toMinutes()
    require(minutes in 1..(24 * 60L)) { "Sleep duration must be between 1 minute and 24 hours" }
    return SleepEntry(
        startAtEpochMillis = startInstant.toEpochMilli(),
        endAtEpochMillis = endInstant.toEpochMilli(),
        durationMinutes = minutes,
        sleepDate = start.toString(),
        timeZoneId = zoneId.id,
    )
}

fun editSleepEntry(
    existing: SleepEntry,
    start: LocalDate,
    startTime: LocalTime,
    end: LocalDate,
    endTime: LocalTime,
): SleepEntry {
    val proposed = newSleepEntry(start, startTime, end, endTime, ZoneId.of(existing.timeZoneId))
    return existing.copy(
        startAtEpochMillis = proposed.startAtEpochMillis,
        endAtEpochMillis = proposed.endAtEpochMillis,
        durationMinutes = proposed.durationMinutes,
        sleepDate = proposed.sleepDate,
    )
}

fun formatSleepEntrySource(entry: SleepEntry, canReadHealthConnectSleep: Boolean?): String = when (entry.source) {
    "HEALTH_CONNECT" -> {
        val permission = when (canReadHealthConnectSleep) {
            true -> "当前已授权"
            false -> "当前未授权"
            null -> "授权状态未知"
        }
        "Health Connect 本地副本 · $permission"
    }
    "MANUAL" -> "手工记录"
    else -> "其他本地来源 · ${entry.source}"
}

fun formatSleepSourcesSummary(entries: List<SleepEntry>): String = when {
    entries.isEmpty() -> "按入睡日期归属"
    entries.all { it.source == "MANUAL" } -> "按入睡日期归属 · 手工记录"
    entries.any { it.source == "HEALTH_CONNECT" } -> "按入睡日期归属 · 包含 Health Connect 本地副本"
    else -> "按入睡日期归属 · 混合来源"
}

fun canEditSleepEntry(entry: SleepEntry): Boolean = entry.source == "MANUAL"

fun summarizeSleep(entries: List<SleepEntry>): SleepSummary = SleepSummary(
    sessionCount = entries.size,
    totalMinutes = entries.sumOf { it.durationMinutes },
    latest = entries.maxByOrNull { it.startAtEpochMillis },
)

fun formatSleepDuration(minutes: Long): String = "${minutes / 60} 小时 ${minutes % 60} 分钟"
