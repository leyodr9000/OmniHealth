package com.omnihealth.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class StepCaptureFactoryTest {
    @Test fun successfulRegistrationRemainsEnabledAndClearsError() {
        assertEquals(
            StepSensorRegistrationState(active = true, enabled = true, errorMessage = null),
            stepSensorRegistrationState(registered = true, hasPermission = true),
        )
    }

    @Test fun failedRegistrationWithPermissionStopsWithSensorError() {
        assertEquals(
            StepSensorRegistrationState(active = false, enabled = false, errorMessage = "无法启动步数传感器"),
            stepSensorRegistrationState(registered = false, hasPermission = true),
        )
    }

    @Test fun revokedPermissionWinsEvenIfRegistrationAppearsSuccessful() {
        assertEquals(
            StepSensorRegistrationState(active = false, enabled = false, errorMessage = "身体活动权限已撤回"),
            stepSensorRegistrationState(registered = true, hasPermission = false),
        )
    }

    @Test fun failedRegistrationWithoutPermissionStopsWithRevokedError() {
        assertEquals(
            StepSensorRegistrationState(active = false, enabled = false, errorMessage = "身体活动权限已撤回"),
            stepSensorRegistrationState(registered = false, hasPermission = false),
        )
    }
}
