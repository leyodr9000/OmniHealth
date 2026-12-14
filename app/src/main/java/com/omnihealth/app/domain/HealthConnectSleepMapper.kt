package com.omnihealth.app.domain

import com.omnihealth.app.data.SleepEntry
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Maps a Health Connect session to the selected local day's clipped portion. */
fun mapHealthConnectSleepInterval(
    sessionStart: Instant,
    sessionEnd: Instant,
    sourceRecordId: String,
    dayStart: Instant,
    dayEnd: Instant,
    zone: ZoneId,
): SleepEntry? {
    require(dayStart < dayEnd) { "Local day window must have positive duration" }
    require(sessionStart <= sessionEnd) { "Session end must not precede session start" }
    val clippedStart = maxOf(sessionStart, dayStart)
    val clippedEnd = minOf(sessionEnd, dayEnd)
    val minutes = Duration.between(clippedStart, clippedEnd).toMinutes()
    if (minutes <= 0L) return null
    return SleepEntry(
        startAtEpochMillis = clippedStart.toEpochMilli(),
        endAtEpochMillis = clippedEnd.toEpochMilli(),
        durationMinutes = minutes,
        sleepDate = clippedStart.atZone(zone).toLocalDate().toString(),
        timeZoneId = zone.id,
        source = "HEALTH_CONNECT",
        sourceRecordId = sourceRecordId,
    )
}
