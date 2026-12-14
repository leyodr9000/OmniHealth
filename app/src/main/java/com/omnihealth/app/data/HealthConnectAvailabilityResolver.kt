package com.omnihealth.app.data

/** Maps Health Connect SDK status codes, with unknown future codes failing closed as unavailable. */
fun healthConnectAvailabilityFromStatus(
    status: Int,
    availableStatus: Int,
    updateRequiredStatus: Int,
): HealthConnectAvailability = when (status) {
    availableStatus -> HealthConnectAvailability.Available
    updateRequiredStatus -> HealthConnectAvailability.ProviderUpdateRequired
    else -> HealthConnectAvailability.Unavailable
}

fun shouldCreateHealthConnectClient(availability: HealthConnectAvailability): Boolean =
    availability == HealthConnectAvailability.Available

enum class HealthConnectToggleAction { RequestPermissions, Refresh, OpenSettings }

fun healthConnectToggleAction(
    availability: HealthConnectAvailability,
    canReadSteps: Boolean,
    canReadSleep: Boolean,
): HealthConnectToggleAction = when (availability) {
    HealthConnectAvailability.Available ->
        if (canReadSteps && canReadSleep) HealthConnectToggleAction.Refresh
        else HealthConnectToggleAction.RequestPermissions
    HealthConnectAvailability.ProviderUpdateRequired,
    HealthConnectAvailability.Unavailable -> HealthConnectToggleAction.OpenSettings
}
