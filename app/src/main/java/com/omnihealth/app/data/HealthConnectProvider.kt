package com.omnihealth.app.data

import android.content.Context
import androidx.health.connect.client.HealthConnectClient

sealed interface HealthConnectAvailability {
    data object Available : HealthConnectAvailability
    data object ProviderUpdateRequired : HealthConnectAvailability
    data object Unavailable : HealthConnectAvailability
}

object HealthConnectProvider {
    const val PACKAGE_NAME = "com.google.android.apps.healthdata"

    fun availability(context: Context): HealthConnectAvailability = healthConnectAvailabilityFromStatus(
        status = HealthConnectClient.getSdkStatus(context, PACKAGE_NAME),
        availableStatus = HealthConnectClient.SDK_AVAILABLE,
        updateRequiredStatus = HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED,
    )

    fun client(context: Context, availability: HealthConnectAvailability): HealthConnectClient? =
        if (shouldCreateHealthConnectClient(availability)) HealthConnectClient.getOrCreate(context) else null
}
