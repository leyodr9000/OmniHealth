package com.omnihealth.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthConnectPermissionStateTest {
    @Test fun acceptsOnlyTheLatestPermissionQueryWhileLifecycleIsActive() {
        assertTrue(isCurrentHealthConnectPermissionQuery(4, 4, lifecycleActive = true))
        assertFalse(isCurrentHealthConnectPermissionQuery(3, 4, lifecycleActive = true))
        assertFalse(isCurrentHealthConnectPermissionQuery(4, 4, lifecycleActive = false))
    }

    @Test fun permissionLauncherResultMustMatchItsLaunchGenerationAndActiveLifecycle() {
        val launchGeneration = 7
        assertTrue(isCurrentHealthConnectPermissionQuery(launchGeneration, 7, lifecycleActive = true))
        assertFalse(isCurrentHealthConnectPermissionQuery(launchGeneration, 8, lifecycleActive = true))
        assertFalse(isCurrentHealthConnectPermissionQuery(launchGeneration, 7, lifecycleActive = false))
    }

    @Test fun permissionLauncherResultRequestsAProviderRequeryInsteadOfApplyingItsPayload() {
        assertEquals(8, nextHealthConnectPermissionRefresh(7, lifecycleActive = true))
        assertEquals(null, nextHealthConnectPermissionRefresh(7, lifecycleActive = false))
    }
}
