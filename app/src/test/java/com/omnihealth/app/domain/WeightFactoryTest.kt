package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WeightFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-10T08:00:00Z")
    private val today = LocalDate.of(2026, 12, 10)

    @Test fun validWeightKeepsLocalDateAndTimestamp() {
        val entry = newWeightEntry(62.35, today, zone, now)
        assertEquals(62.35, entry.weightKg, 0.0001)
        assertEquals(today.toString(), entry.localDate)
        assertEquals(now.toEpochMilli(), entry.occurredAtEpochMillis)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("MANUAL", entry.source)
    }

    @Test fun invalidBoundsAndNonFiniteValuesAreRejected() {
        listOf(0.99, 500.01, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY).forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { newWeightEntry(value, today, zone, now) }
        }
        assertEquals(1.0, newWeightEntry(1.0, today, zone, now).weightKg, 0.0)
        assertEquals(500.0, newWeightEntry(500.0, today, zone, now).weightKg, 0.0)
    }

    @Test fun historicalEntryUsesLocalNoonAndSummaryUsesLatestMeasurement() {
        val yesterday = today.minusDays(1)
        val historical = newWeightEntry(63.0, yesterday, zone, now)
        assertEquals(yesterday.toString(), historical.localDate)
        assertEquals(yesterday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), historical.occurredAtEpochMillis)
        val earlier = newWeightEntry(64.0, today, zone, now.minusSeconds(60))
        val later = newWeightEntry(62.5, today, zone, now)
        assertEquals(WeightSummary(2, 62.5), summarizeWeight(listOf(later, earlier)))
        assertEquals(WeightSummary(0, null), summarizeWeight(emptyList()))
    }
}
