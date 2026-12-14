package com.omnihealth.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The system Back action from a secondary destination returns to Today without closing the app. */
@RunWith(AndroidJUnit4::class)
class BackNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun backFromTrendsReturnsToToday() {
        compose.onAllNodesWithText("趋势", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("餐食趋势", substring = false).fetchSemanticsNodes().isNotEmpty())

        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithText("● 今天", substring = false).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("OmniHealth", substring = false).fetchSemanticsNodes().isNotEmpty())
    }
}
