package com.omnihealth.app.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBarPolicyTest {
    @Test
    fun legacyWindowColorsAreLimitedToPreAndroid15() {
        assertTrue(shouldSetLegacySystemBarColors(26))
        assertTrue(shouldSetLegacySystemBarColors(34))
        assertFalse(shouldSetLegacySystemBarColors(35))
        assertFalse(shouldSetLegacySystemBarColors(36))
    }
}
