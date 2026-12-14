package com.omnihealth.app.domain

import com.omnihealth.app.data.HealthConnectSyncState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Reject permission-query results from an older lifecycle/request generation. */
fun isCurrentHealthConnectPermissionQuery(
    requestGeneration: Int,
    currentGeneration: Int,
    lifecycleActive: Boolean,
): Boolean = lifecycleActive && requestGeneration == currentGeneration

/** Launcher results are hints to re-query Health Connect, never permission-state truth themselves. */
fun nextHealthConnectPermissionRefresh(currentRefreshGeneration: Int, lifecycleActive: Boolean): Int? =
    if (lifecycleActive) currentRefreshGeneration + 1 else null

fun formatHealthConnectSyncStatus(
    recordType: String,
    state: HealthConnectSyncState?,
    zone: ZoneId = ZoneId.systemDefault(),
): String? {
    if (state == null) return null
    val kind = when (recordType) {
        "STEPS" -> "步数"
        "SLEEP" -> "睡眠"
        else -> recordType
    }
    return when (state.status) {
        "RUNNING" -> "$kind 同步中"
        "SUCCESS" -> state.lastSuccessfulSyncAtEpochMillis?.let { syncedAt ->
            "$kind 最近同步于 ${formatSyncTime(syncedAt, zone)} · ${state.recordCount} 条来源记录"
        } ?: "$kind 同步已完成；时间未知 · ${state.recordCount} 条来源记录"
        "FAILED" -> state.lastSuccessfulSyncAtEpochMillis?.let { syncedAt ->
            "$kind 本次同步失败；保留 ${formatSyncTime(syncedAt, zone)} 的本地快照"
        } ?: "$kind 首次同步失败；暂无此前快照"
        "CANCELLED" -> state.lastSuccessfulSyncAtEpochMillis?.let { syncedAt ->
            "$kind 同步未完成；保留 ${formatSyncTime(syncedAt, zone)} 的本地快照"
        } ?: "$kind 同步未完成；尚无成功快照"
        else -> "$kind 同步状态 ${state.status}"
    }
}

private fun formatSyncTime(epochMillis: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(epochMillis).atZone(zone).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
