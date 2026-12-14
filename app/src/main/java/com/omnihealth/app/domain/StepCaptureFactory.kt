package com.omnihealth.app.domain

data class StepSensorRegistrationState(
    val active: Boolean,
    val enabled: Boolean,
    val errorMessage: String?,
)

/** Keeps listener-registration outcomes consistent with the permission snapshot. */
fun stepSensorRegistrationState(registered: Boolean, hasPermission: Boolean): StepSensorRegistrationState =
    when {
        !hasPermission -> StepSensorRegistrationState(
            active = false,
            enabled = false,
            errorMessage = "身体活动权限已撤回",
        )
        registered -> StepSensorRegistrationState(active = true, enabled = true, errorMessage = null)
        else -> StepSensorRegistrationState(
            active = false,
            enabled = false,
            errorMessage = "无法启动步数传感器",
        )
    }
