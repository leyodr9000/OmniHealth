package com.omnihealth.app.domain

import com.omnihealth.app.data.HealthConnectAvailability
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectAvailabilityMessageTest {
    @Test fun permissionQueryPendingDoesNotReuseOldGrantedMessage() {
        assertEquals(
            "正在检查 Health Connect 读取权限…",
            formatHealthConnectPermissionState(HealthConnectAvailability.Available, false, true, true),
        )
        assertEquals(
            "Health Connect 不可用；本地记录仍可使用",
            formatHealthConnectPermissionState(HealthConnectAvailability.Unavailable, false, true, true),
        )
        assertEquals(
            "Health Connect 仅授权步数；睡眠可单独授权，本地数据仍可用",
            formatHealthConnectPermissionState(HealthConnectAvailability.Available, true, true, false),
        )
    }

    @Test fun failedSettingsLaunchHasLocalOnlyFallbackGuidance() {
        assertEquals("此设备或系统暂时无法打开 Health Connect 设置；本地记录仍可使用", formatHealthConnectSettingsUnavailable())
    }

    @Test fun providerStatesHaveDistinctRecoveryGuidance() {
        assertEquals(
            "Health Connect 可用；导入步数/睡眠需另行授权",
            formatHealthConnectAvailability(HealthConnectAvailability.Available),
        )
        assertEquals(
            "请更新 Health Connect 后重试",
            formatHealthConnectAvailability(HealthConnectAvailability.ProviderUpdateRequired),
        )
        assertEquals(
            "Health Connect 不可用；本地记录仍可使用",
            formatHealthConnectAvailability(HealthConnectAvailability.Unavailable),
        )
    }
}
