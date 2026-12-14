package com.omnihealth.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SleepFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test fun crossMidnightSleepBelongsToLocalStartDateAndUsesRealElapsedTime() {
        val entry = newSleepEntry(
            LocalDate.of(2026, 12, 9), LocalTime.of(23, 0),
            LocalDate.of(2026, 12, 10), LocalTime.of(7, 0), zone,
        )
        assertEquals("2026-12-09", entry.sleepDate)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("MANUAL", entry.source)
        assertEquals(8 * 60L, entry.durationMinutes)
        assertEquals(Instant.parse("2026-12-09T15:00:00Z").toEpochMilli(), entry.startAtEpochMillis)
        assertEquals(Instant.parse("2026-12-09T23:00:00Z").toEpochMilli(), entry.endAtEpochMillis)
    }

    @Test fun editingKeepsOriginalTimezoneAndNoOpPreservesInstants() {
        val oldZoneEntry = newSleepEntry(
            LocalDate.of(2026, 12, 9), LocalTime.of(23, 0),
            LocalDate.of(2026, 12, 10), LocalTime.of(7, 0), ZoneId.of("America/Los_Angeles"),
        ).copy(id = 4, source = "MANUAL", sourceRecordId = "synthetic-source")
        val unchanged = editSleepEntry(
            oldZoneEntry,
            LocalDate.of(2026, 12, 9), LocalTime.of(23, 0),
            LocalDate.of(2026, 12, 10), LocalTime.of(7, 0),
        )
        assertEquals(oldZoneEntry, unchanged)

        val changed = editSleepEntry(
            oldZoneEntry,
            LocalDate.of(2026, 12, 9), LocalTime.of(23, 30),
            LocalDate.of(2026, 12, 10), LocalTime.of(7, 30),
        )
        assertEquals("America/Los_Angeles", changed.timeZoneId)
        assertEquals(Instant.parse("2026-12-10T07:30:00Z").toEpochMilli(), changed.startAtEpochMillis)
        assertEquals(Instant.parse("2026-12-10T15:30:00Z").toEpochMilli(), changed.endAtEpochMillis)
        assertEquals(480L, changed.durationMinutes)
        assertEquals("2026-12-09", changed.sleepDate)
        assertEquals("synthetic-source", changed.sourceRecordId)
    }

    @Test fun invalidOrderAndMoreThanOneDayAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            newSleepEntry(LocalDate.of(2026, 12, 10), LocalTime.of(8, 0), LocalDate.of(2026, 12, 10), LocalTime.of(8, 0), zone)
        }
        assertThrows(IllegalArgumentException::class.java) {
            newSleepEntry(LocalDate.of(2026, 12, 10), LocalTime.of(8, 0), LocalDate.of(2026, 12, 10), LocalTime.of(7, 59), zone)
        }
        assertThrows(IllegalArgumentException::class.java) {
            newSleepEntry(LocalDate.of(2026, 12, 10), LocalTime.of(8, 0), LocalDate.of(2026, 12, 11), LocalTime.of(8, 1), zone)
        }
    }

    @Test fun importedSleepIsLabeledAsLocalCopyWithPermissionStateAndIsNotEditable() {
        val imported = newSleepEntry(
            LocalDate.of(2026, 12, 10), LocalTime.of(22, 0),
            LocalDate.of(2026, 12, 11), LocalTime.of(6, 0), zone,
        ).copy(source = "HEALTH_CONNECT", sourceRecordId = "hc-sleep")
        val manual = imported.copy(source = "MANUAL", sourceRecordId = null)

        assertEquals("Health Connect 本地副本 · 当前未授权", formatSleepEntrySource(imported, canReadHealthConnectSleep = false))
        assertEquals("Health Connect 本地副本 · 授权状态未知", formatSleepEntrySource(imported, canReadHealthConnectSleep = null))
        assertEquals("Health Connect 本地副本 · 当前已授权", formatSleepEntrySource(imported, canReadHealthConnectSleep = true))
        assertEquals(false, canEditSleepEntry(imported))
        assertEquals("手工记录", formatSleepEntrySource(manual, canReadHealthConnectSleep = false))
        assertEquals(true, canEditSleepEntry(manual))
        assertEquals("按入睡日期归属 · 包含 Health Connect 本地副本", formatSleepSourcesSummary(listOf(manual, imported)))
        assertEquals("按入睡日期归属 · 手工记录", formatSleepSourcesSummary(listOf(manual)))
        val futureSource = manual.copy(source = "OTHER")
        assertEquals("其他本地来源 · OTHER", formatSleepEntrySource(futureSource, canReadHealthConnectSleep = true))
        assertEquals(false, canEditSleepEntry(futureSource))
        assertEquals("按入睡日期归属 · 混合来源", formatSleepSourcesSummary(listOf(futureSource)))
    }

    @Test fun summariesKeepPerSessionAndLatestAndFormatDuration() {
        val previous = newSleepEntry(LocalDate.of(2026, 12, 8), LocalTime.of(23, 0), LocalDate.of(2026, 12, 9), LocalTime.of(6, 0), zone)
        val latest = newSleepEntry(LocalDate.of(2026, 12, 9), LocalTime.of(23, 0), LocalDate.of(2026, 12, 10), LocalTime.of(7, 0), zone)
        assertEquals(SleepSummary(2, 15 * 60L, latest), summarizeSleep(listOf(previous, latest)))
        assertEquals("8 小时 0 分钟", formatSleepDuration(480))
        assertEquals(SleepSummary(0, 0, null), summarizeSleep(emptyList()))
    }
}
