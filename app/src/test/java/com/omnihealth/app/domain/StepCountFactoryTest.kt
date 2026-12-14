package com.omnihealth.app.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class StepCountFactoryTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val instant = Instant.parse("2026-12-10T02:00:00Z")

    @Test fun localSnapshotUsesInstantLocalDateAndSource() {
        val entry = localStepSnapshot(1234, instant, zone)
        assertEquals(1234L, entry.steps)
        assertEquals("2026-12-10", entry.localDate)
        assertEquals("Asia/Shanghai", entry.timeZoneId)
        assertEquals("LOCAL_SENSOR", entry.source)
        assertNull(entry.sourceRecordId)
    }

    @Test fun sourcePriorityPreventsOverlappingDailyCountsBeingAdded() {
        val local = localStepSnapshot(5000, instant, zone)
        val healthConnect = local.copy(id = 2, steps = 7000, source = "HEALTH_CONNECT", sourceRecordId = "hc-synthetic")
        assertEquals(StepCountSummary(5000, 7000, 5000), summarizeStepSources(listOf(local, healthConnect)))
        assertEquals(StepCountSummary(null, 7000, 7000), summarizeStepSources(listOf(healthConnect)))
        assertEquals(StepCountSummary(null, null, null), summarizeStepSources(emptyList()))
    }

    @Test fun localStepSnapshotLabelDistinguishesActiveAndCachedPermissionStates() {
        val date = java.time.LocalDate.parse("2026-12-10")
        assertEquals(null, formatLocalSensorStepLabel(null, date, isActive = true, hasPermission = true))
        assertEquals("本机传感器前台记录中 · 2026-12-10", formatLocalSensorStepLabel(123, date, isActive = true, hasPermission = true))
        assertEquals("本机历史快照 · 2026-12-10 · 仅前台采集", formatLocalSensorStepLabel(123, date, isActive = false, hasPermission = true))
        assertEquals("本机历史快照 · 2026-12-10 · 当前未获活动识别权限", formatLocalSensorStepLabel(123, date, isActive = false, hasPermission = false))
        assertEquals("本机历史快照 · 2026-12-10 · 当前未获活动识别权限", formatLocalSensorStepLabel(123, date, isActive = true, hasPermission = false))
        assertEquals("Health Connect 本地快照 · 2026-12-11 · 123 步", formatHealthConnectStepSnapshot(123, date.plusDays(1), canReadSteps = true))
    }

    @Test fun healthConnectPresentationNamesTheStoredDailySnapshotAndDate() {
        val date = java.time.LocalDate.parse("2026-12-10")
        assertEquals(null, formatHealthConnectStepSnapshot(null, date, canReadSteps = null))
        assertEquals("Health Connect 本地快照 · 2026-12-10 · 12,345 步", formatHealthConnectStepSnapshot(12345, date, canReadSteps = true))
        assertEquals("Health Connect 本地快照 · 2026-12-10 · 0 步", formatHealthConnectStepSnapshot(0, date, canReadSteps = null))
        assertEquals("Health Connect 本地保留快照 · 2026-12-10 · 当前未授权 · 123 步", formatHealthConnectStepSnapshot(123, date, canReadSteps = false))
    }

    @Test fun negativeStepsRejectedAndFormattingDistinguishesMissing() {
        assertThrows(IllegalArgumentException::class.java) { localStepSnapshot(-1, instant, zone) }
        assertEquals("未记录", formatSteps(null))
        assertEquals("12,345 步", formatSteps(12345))
    }
}
