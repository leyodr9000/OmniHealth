package com.omnihealth.app.domain

import androidx.health.connect.client.records.StepsRecord
import com.omnihealth.app.data.HealthConnectStepEntry
import java.time.ZoneId

fun mapHealthConnectSteps(records: List<StepsRecord>, zone: ZoneId): List<HealthConnectStepEntry> =
    records.map { record ->
        HealthConnectStepEntry(
            sourceRecordId = record.metadata.id,
            steps = record.count,
            startAtEpochMillis = record.startTime.toEpochMilli(),
            endAtEpochMillis = record.endTime.toEpochMilli(),
            localDate = record.startTime.atZone(zone).toLocalDate().toString(),
            timeZoneId = zone.id,
        )
    }
