package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HeartRateFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-10T08:00:00Z")
    private val today = LocalDate.of(2026, 12, 10)

    @Test fun validValuesKeepBpmDateZoneAndManualSource() {
        val entry = newHeartRateEntry(72, today, zone, now)
        assertEquals(72, entry.beatsPerMinute)
        assertEquals(today.toString(), entry.localDate)
        assertEquals(now.toEpochMilli(), entry.occurredAtEpochMillis)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("MANUAL", entry.source)
        assertEquals(20, newHeartRateEntry(20, today, zone, now).beatsPerMinute)
        assertEquals(250, newHeartRateEntry(250, today, zone, now).beatsPerMinute)
    }

    @Test fun valuesOutsideDeclaredManualInputRangeAreRejected() {
        listOf(-1, 0, 19, 251, 300).forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { newHeartRateEntry(value, today, zone, now) }
        }
    }

    @Test fun historicalEntryUsesNoonAndSummaryUsesLatestReading() {
        val yesterday = today.minusDays(1)
        val historical = newHeartRateEntry(68, yesterday, zone, now)
        assertEquals(yesterday.toString(), historical.localDate)
        assertEquals(yesterday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), historical.occurredAtEpochMillis)
        val earlier = newHeartRateEntry(75, today, zone, now.minusSeconds(60))
        val latest = newHeartRateEntry(72, today, zone, now)
        assertEquals(HeartRateSummary(2, 72), summarizeHeartRate(listOf(latest, earlier)))
        assertEquals(HeartRateSummary(0, null), summarizeHeartRate(emptyList()))
    }
}
