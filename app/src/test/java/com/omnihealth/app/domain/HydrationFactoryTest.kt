package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class HydrationFactoryTest {
    private val shanghai = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-10T08:00:00Z")
    private val today = LocalDate.of(2026, 12, 10)

    @Test fun todayEntryKeepsActualInstantAndLocalDate() {
        val entry = newHydrationEntry(250, today, shanghai, now)
        assertEquals(250, entry.volumeMl)
        assertEquals(today.toString(), entry.localDate)
        assertEquals(now.toEpochMilli(), entry.occurredAtEpochMillis)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("MANUAL", entry.source)
    }

    @Test fun historicalEntryUsesLocalNoonAndRejectsOutOfRangeAmounts() {
        val selected = today.minusDays(1)
        val entry = newHydrationEntry(500, selected, shanghai, now)
        assertEquals(selected.toString(), entry.localDate)
        assertEquals(selected.atTime(12, 0).atZone(shanghai).toInstant().toEpochMilli(), entry.occurredAtEpochMillis)
        assertThrows(IllegalArgumentException::class.java) { newHydrationEntry(0, today, shanghai, now) }
        assertThrows(IllegalArgumentException::class.java) { newHydrationEntry(5001, today, shanghai, now) }
    }

    @Test fun dailySummaryDistinguishesEmptyFromRecordedVolumes() {
        assertEquals(HydrationSummary(0, 0), summarizeHydration(emptyList()))
        val entries = listOf(
            newHydrationEntry(250, today, shanghai, now),
            newHydrationEntry(350, today, shanghai, now),
        )
        assertEquals(HydrationSummary(2, 600), summarizeHydration(entries))
    }
}
