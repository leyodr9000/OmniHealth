package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The selected destination survives an Activity recreation in both visual styles. */
@RunWith(AndroidJUnit4::class)
class DestinationRecreationTest {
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
    fun trendsDestinationSurvivesActivityRecreationInBothStyles() {
        setStyle(miuix = false)
        openTrendsAndRecreate()
        compose.onAllNodesWithText("今天", substring = false)[0].performClick()
        compose.waitForIdle()

        setStyle(miuix = true)
        openTrendsAndRecreate()
    }

    private fun openTrendsAndRecreate() {
        compose.onAllNodesWithText("趋势", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("餐食趋势", substring = false).fetchSemanticsNodes().isNotEmpty())

        compose.activityRule.scenario.recreate()
        compose.waitForIdle()

        assertEquals(1, compose.onAllNodesWithText("● 趋势", substring = false).fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodesWithText("餐食趋势", substring = false).fetchSemanticsNodes().isNotEmpty())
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
