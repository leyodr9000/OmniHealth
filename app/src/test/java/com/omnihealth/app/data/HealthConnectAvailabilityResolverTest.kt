package com.omnihealth.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class HealthConnectAvailabilityResolverTest {
    @Test fun mapsKnownSdkStatusAndFailsClosedForUnknownStatuses() {
        assertEquals(
            HealthConnectAvailability.Available,
            healthConnectAvailabilityFromStatus(status = 1, availableStatus = 1, updateRequiredStatus = 2),
        )
        assertEquals(
            HealthConnectAvailability.ProviderUpdateRequired,
            healthConnectAvailabilityFromStatus(status = 2, availableStatus = 1, updateRequiredStatus = 2),
        )
        assertEquals(
            HealthConnectAvailability.Unavailable,
            healthConnectAvailabilityFromStatus(status = -1, availableStatus = 1, updateRequiredStatus = 2),
        )
        assertEquals(
            HealthConnectAvailability.Unavailable,
            healthConnectAvailabilityFromStatus(status = 99, availableStatus = 1, updateRequiredStatus = 2),
        )
    }

    @Test fun mapsAvailabilityAndPermissionsToTheSameActionsUsedByTheUi() {
        assertEquals(
            HealthConnectToggleAction.Refresh,
            healthConnectToggleAction(HealthConnectAvailability.Available, canReadSteps = true, canReadSleep = true),
        )
        assertEquals(
            HealthConnectToggleAction.RequestPermissions,
            healthConnectToggleAction(HealthConnectAvailability.Available, canReadSteps = true, canReadSleep = false),
        )
        assertEquals(
            HealthConnectToggleAction.OpenSettings,
            healthConnectToggleAction(HealthConnectAvailability.ProviderUpdateRequired, canReadSteps = false, canReadSleep = false),
        )
        assertEquals(
            HealthConnectToggleAction.OpenSettings,
            healthConnectToggleAction(HealthConnectAvailability.Unavailable, canReadSteps = false, canReadSleep = false),
        )
    }
}
