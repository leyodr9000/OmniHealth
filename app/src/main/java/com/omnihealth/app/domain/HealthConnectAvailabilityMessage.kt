package com.omnihealth.app.domain

import com.omnihealth.app.data.HealthConnectAvailability

fun formatHealthConnectPermissionState(
    availability: HealthConnectAvailability,
    permissionsKnown: Boolean,
    canReadSteps: Boolean,
    canReadSleep: Boolean,
): String = when {
    availability != HealthConnectAvailability.Available -> formatHealthConnectAvailability(availability)
    !permissionsKnown -> "正在检查 Health Connect 读取权限…"
    canReadSteps && canReadSleep -> "Health Connect 步数和睡眠读取已授权"
    canReadSteps -> "Health Connect 仅授权步数；睡眠可单独授权，本地数据仍可用"
    canReadSleep -> "Health Connect 仅授权睡眠；步数可单独授权，本地数据仍可用"
    else -> "读取权限未授予；可继续使用本地记录"
}

fun formatHealthConnectSettingsUnavailable(): String =
    "此设备或系统暂时无法打开 Health Connect 设置；本地记录仍可使用"

fun formatHealthConnectAvailability(availability: HealthConnectAvailability): String = when (availability) {
    HealthConnectAvailability.Available -> "Health Connect 可用；导入步数/睡眠需另行授权"
    HealthConnectAvailability.ProviderUpdateRequired -> "请更新 Health Connect 后重试"
    HealthConnectAvailability.Unavailable -> "Health Connect 不可用；本地记录仍可使用"
}
