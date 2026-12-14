package com.omnihealth.app.domain

import com.omnihealth.app.data.HealthConnectSyncState
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthConnectSyncStatusTest {
    @Test fun statusExplainsFreshnessWithoutHidingRetainedSnapshots() {
        val base = HealthConnectSyncState(
            recordType = "STEPS",
            localDate = "2026-12-11",
            lastAttemptAtEpochMillis = 100,
            status = "RUNNING",
        )
        assertNull(formatHealthConnectSyncStatus("STEPS", null))
        assertEquals("步数 同步中", formatHealthConnectSyncStatus("STEPS", base))
        assertEquals(
            "步数 同步中",
            formatHealthConnectSyncStatus("STEPS", base.copy(recordCount = 3, lastSuccessfulSyncAtEpochMillis = 90)),
        )
        assertEquals(
            "步数 最近同步于 1970-01-01 00:00 · 3 条来源记录",
            formatHealthConnectSyncStatus("STEPS", base.copy(status = "SUCCESS", recordCount = 3, lastSuccessfulSyncAtEpochMillis = 110), ZoneId.of("UTC")),
        )
        assertEquals(
            "睡眠 同步已完成；时间未知 · 0 条来源记录",
            formatHealthConnectSyncStatus("SLEEP", base.copy(recordType = "SLEEP", status = "SUCCESS", recordCount = 0), ZoneId.of("UTC")),
        )
        assertEquals(
            "步数 首次同步失败；暂无此前快照",
            formatHealthConnectSyncStatus("STEPS", base.copy(status = "FAILED")),
        )
        assertEquals(
            "步数 本次同步失败；保留 1970-01-01 00:00 的本地快照",
            formatHealthConnectSyncStatus("STEPS", base.copy(status = "FAILED", lastSuccessfulSyncAtEpochMillis = 90), ZoneId.of("UTC")),
        )
        assertEquals(
            "睡眠 同步未完成；尚无成功快照",
            formatHealthConnectSyncStatus("SLEEP", base.copy(recordType = "SLEEP", status = "CANCELLED")),
        )
        assertEquals(
            "睡眠 同步未完成；保留 1970-01-01 00:00 的本地快照",
            formatHealthConnectSyncStatus("SLEEP", base.copy(recordType = "SLEEP", status = "CANCELLED", lastSuccessfulSyncAtEpochMillis = 90), ZoneId.of("UTC")),
        )
    }
}
