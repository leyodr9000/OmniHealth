package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The destination strip remains visible and usable while Today is deeply scrolled. */
@RunWith(AndroidJUnit4::class)
class StickyDestinationNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private var initialStyle: Boolean? = null

    @Before
    fun captureStylePreference() {
        initialStyle = preferences().getBoolean("miuix_style_enabled", false)
    }

    @After
    fun restoreStylePreference() {
        initialStyle?.let { preferences().edit().putBoolean("miuix_style_enabled", it).commit() }
    }

    @Test
    fun destinationStripStaysVisibleAndNavigatesAfterScrollingInBothStyles() {
        setStyle(miuix = false)
        scrollAndNavigateToTrends()
        returnToTodayAndTop()
        setStyle(miuix = true)
        scrollAndNavigateToTrends()
    }

    private fun scrollAndNavigateToTrends() {
        repeat(5) {
            compose.onRoot().performTouchInput { swipeUp() }
            compose.waitForIdle()
        }
        val todayTab = compose.onAllNodesWithText("● 今天", substring = false)[0]
        todayTab.assertIsDisplayed()

        val trendsTab = compose.onAllNodesWithText("趋势", substring = false)[0]
        trendsTab.assertIsDisplayed()
        trendsTab.performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("餐食趋势", substring = false).fetchSemanticsNodes().isNotEmpty())
        compose.onRoot().performTouchInput { swipeUp() }
        compose.waitForIdle()
        compose.onAllNodesWithText("● 趋势", substring = false)[0].assertIsDisplayed()
        compose.onAllNodesWithText("时间线", substring = false)[0].assertIsDisplayed()
        compose.onAllNodesWithText("今天", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("● 今天", substring = false).fetchSemanticsNodes().isNotEmpty())
    }

    private fun returnToTodayAndTop() {
        compose.onAllNodesWithText("● 今天", substring = false)[0].performClick()
        compose.waitForIdle()
        repeat(5) {
            compose.onRoot().performTouchInput { swipeDown() }
            compose.waitForIdle()
        }
    }

    private fun setStyle(miuix: Boolean) {
        val toggleToMiuix = compose.onAllNodesWithText("Miuix", substring = false)
        val toggleToMaterial = compose.onAllNodesWithText("Material 3", substring = false)
        val needed = if (miuix) toggleToMiuix else toggleToMaterial
        if (needed.fetchSemanticsNodes().isNotEmpty()) needed[0].performClick()
        compose.waitForIdle()
    }

    private fun preferences() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("ui_settings", Context.MODE_PRIVATE)
}
