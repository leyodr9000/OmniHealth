package com.omnihealth.app.domain

import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectStepMapperTest {
    @Test fun crossMidnightRawStepRecordKeepsWholeCountOnStartDate() {
        val zone = ZoneId.of("Asia/Shanghai")
        val start = Instant.parse("2026-12-10T15:59:00Z") // 23:59 local
        val end = start.plusSeconds(120) // 00:01 next local day
        val record = StepsRecord(
            startTime = start,
            startZoneOffset = ZoneOffset.UTC,
            endTime = end,
            endZoneOffset = ZoneOffset.UTC,
            count = 100,
            metadata = Metadata.manualEntry(),
        )

        val mapped = mapHealthConnectSteps(listOf(record), zone).single()

        assertEquals(100L, mapped.steps)
        assertEquals("2026-12-10", mapped.localDate)
        assertEquals(start.toEpochMilli(), mapped.startAtEpochMillis)
        assertEquals(end.toEpochMilli(), mapped.endAtEpochMillis)
    }

    @Test fun stepRecordUsesStartInstantInRequestedZoneAndPreservesSourceInterval() {
        val zone = ZoneId.of("Asia/Shanghai")
        val start = Instant.parse("2026-12-10T16:30:00Z") // 2026-12-11 00:30 local
        val end = Instant.parse("2026-12-10T16:45:00Z")
        val record = StepsRecord(
            startTime = start,
            startZoneOffset = ZoneOffset.UTC,
            endTime = end,
            endZoneOffset = ZoneOffset.UTC,
            count = 1_234L,
            metadata = Metadata.manualEntry(),
        )

        val mapped = mapHealthConnectSteps(listOf(record), zone).single()

        assertEquals(record.metadata.id, mapped.sourceRecordId)
        assertEquals(1_234L, mapped.steps)
        assertEquals(start.toEpochMilli(), mapped.startAtEpochMillis)
        assertEquals(end.toEpochMilli(), mapped.endAtEpochMillis)
        assertEquals("2026-12-11", mapped.localDate)
        assertEquals("Asia/Shanghai", mapped.timeZoneId)
    }
}
