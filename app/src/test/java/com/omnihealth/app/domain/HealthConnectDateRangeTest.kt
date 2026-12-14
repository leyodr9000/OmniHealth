package com.omnihealth.app.domain

import java.time.LocalDate
import java.time.ZoneId
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectDateRangeTest {
    @Test fun overnightHealthConnectSessionMapsToOneClippedRowPerLocalDay() {
        val zone = ZoneId.of("Asia/Shanghai")
        val sourceId = "hc-overnight-session"
        val sessionStart = Instant.parse("2026-12-10T15:00:00Z") // Dec 10 23:00 local
        val sessionEnd = Instant.parse("2026-12-10T23:00:00Z") // Dec 11 07:00 local
        val firstWindow = localDayWindow(LocalDate.parse("2026-12-10"), zone)
        val secondWindow = localDayWindow(LocalDate.parse("2026-12-11"), zone)

        val firstDay = mapHealthConnectSleepInterval(sessionStart, sessionEnd, sourceId, firstWindow.first, firstWindow.second, zone)
        val secondDay = mapHealthConnectSleepInterval(sessionStart, sessionEnd, sourceId, secondWindow.first, secondWindow.second, zone)

        assertEquals("2026-12-10", firstDay?.sleepDate)
        assertEquals(sourceId, firstDay?.sourceRecordId)
        assertEquals(60L, firstDay?.durationMinutes)
        assertEquals(sessionStart.toEpochMilli(), firstDay?.startAtEpochMillis)
        assertEquals("2026-12-11", secondDay?.sleepDate)
        assertEquals(sourceId, secondDay?.sourceRecordId)
        assertEquals(420L, secondDay?.durationMinutes)
        assertEquals(secondWindow.first.toEpochMilli(), secondDay?.startAtEpochMillis)
    }

    @Test fun healthConnectSleepMapperIgnoresNonOverlappingAndSubMinuteRanges() {
        val zone = ZoneId.of("Asia/Shanghai")
        val day = localDayWindow(LocalDate.parse("2026-12-11"), zone)
        assertEquals(null, mapHealthConnectSleepInterval(day.first.minusSeconds(120), day.first.minusSeconds(60), "before", day.first, day.second, zone))
        assertEquals(null, mapHealthConnectSleepInterval(day.first, day.first.plusSeconds(59), "short", day.first, day.second, zone))
    }

    @Test fun overnightSleepClipsToFallbackDayUsingRealInstants() {
        val zone = ZoneId.of("America/Los_Angeles")
        val date = LocalDate.parse("2026-11-01")
        val day = localDayWindow(date, zone)
        val sessionStart = Instant.parse("2026-11-01T06:30:00Z") // Oct 31 23:30 PDT
        val sessionEnd = Instant.parse("2026-11-01T09:30:00Z") // Nov 1 01:30 PST after fallback

        val mapped = mapHealthConnectSleepInterval(sessionStart, sessionEnd, "dst-fallback-session", day.first, day.second, zone)

        assertEquals(day.first, mapped?.startAtEpochMillis?.let(Instant::ofEpochMilli))
        assertEquals(sessionEnd, mapped?.endAtEpochMillis?.let(Instant::ofEpochMilli))
        assertEquals(150L, mapped?.durationMinutes)
        assertEquals("2026-11-01", mapped?.sleepDate)
        assertEquals("dst-fallback-session", mapped?.sourceRecordId)
    }

    @Test fun localDayUsesCalendarBoundariesAcrossDaylightSavingChanges() {
        val zone = ZoneId.of("America/Los_Angeles")
        val springForward = localDayWindow(LocalDate.parse("2026-03-08"), zone)
        val fallBack = localDayWindow(LocalDate.parse("2026-11-01"), zone)
        assertEquals(23L, Duration.between(springForward.first, springForward.second).toHours())
        assertEquals(25L, Duration.between(fallBack.first, fallBack.second).toHours())
    }
}
