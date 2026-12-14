package com.omnihealth.app.domain

import com.omnihealth.app.data.StepCountEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class StepCountSummary(val localSteps: Long?, val healthConnectSteps: Long?, val totalSteps: Long?)

/** Each source is a daily total. Never sum independent providers: source selection is conservative. */
fun summarizeStepSources(entries: List<StepCountEntry>): StepCountSummary {
    val local = entries.filter { it.source == "LOCAL_SENSOR" }.maxByOrNull { it.occurredAtEpochMillis }?.steps
    val health = entries.filter { it.source == "HEALTH_CONNECT" }.maxByOrNull { it.occurredAtEpochMillis }?.steps
    val total = when {
        local != null -> local
        health != null -> health
        else -> null
    }
    return StepCountSummary(localSteps = local, healthConnectSteps = health, totalSteps = total)
}

fun localStepSnapshot(steps: Long, instant: Instant, zone: ZoneId): StepCountEntry {
    require(steps >= 0) { "Steps cannot be negative" }
    return StepCountEntry(
        steps = steps,
        occurredAtEpochMillis = instant.toEpochMilli(),
        localDate = instant.atZone(zone).toLocalDate().toString(),
        timeZoneId = zone.id,
        source = "LOCAL_SENSOR",
    )
}

fun formatLocalSensorStepLabel(steps: Long?, date: LocalDate, isActive: Boolean, hasPermission: Boolean): String? =
    steps?.let {
        when {
            !hasPermission -> "本机历史快照 · $date · 当前未获活动识别权限"
            isActive -> "本机传感器前台记录中 · $date"
            else -> "本机历史快照 · $date · 仅前台采集"
        }
    }

fun formatHealthConnectStepSnapshot(steps: Long?, date: LocalDate, canReadSteps: Boolean?): String? =
    steps?.let {
        if (canReadSteps == false) {
            "Health Connect 本地保留快照 · $date · 当前未授权 · ${formatSteps(it)}"
        } else {
            "Health Connect 本地快照 · $date · ${formatSteps(it)}"
        }
    }

fun formatSteps(steps: Long?): String = steps?.let { "%,d 步".format(it) } ?: "未记录"
