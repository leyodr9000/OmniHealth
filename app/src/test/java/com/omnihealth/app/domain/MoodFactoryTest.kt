package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoodFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = Instant.parse("2026-12-10T08:00:00Z")
    private val today = LocalDate.of(2026, 12, 10)

    @Test fun validMoodTrimsNoteAndKeepsDateZoneAndManualSource() {
        val entry = newMoodEntry(4, "  合成测试  ", today, zone, now)
        assertEquals(4, entry.moodLevel)
        assertEquals("合成测试", entry.note)
        assertEquals(today.toString(), entry.localDate)
        assertEquals(now.toEpochMilli(), entry.occurredAtEpochMillis)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("MANUAL", entry.source)
        assertEquals(1, newMoodEntry(1, "", today, zone, now).moodLevel)
        assertEquals(5, newMoodEntry(5, "", today, zone, now).moodLevel)
    }

    @Test fun invalidLevelAndLongNoteAreRejected() {
        listOf(0, 6, -1, 99).forEach { level ->
            assertThrows(IllegalArgumentException::class.java) { newMoodEntry(level, "", today, zone, now) }
        }
        assertThrows(IllegalArgumentException::class.java) { newMoodEntry(3, "x".repeat(501), today, zone, now) }
    }

    @Test fun historicalEntryUsesNoonAndSummaryUsesLatestEntry() {
        val yesterday = today.minusDays(1)
        val historical = newMoodEntry(2, "", yesterday, zone, now)
        assertEquals(yesterday.toString(), historical.localDate)
        assertEquals(yesterday.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(), historical.occurredAtEpochMillis)
        val earlier = newMoodEntry(5, "", today, zone, now.minusSeconds(60))
        val latest = newMoodEntry(3, "", today, zone, now)
        assertEquals(MoodSummary(2, 3), summarizeMood(listOf(earlier, latest)))
        assertEquals(MoodSummary(0, null), summarizeMood(emptyList()))
    }
}
