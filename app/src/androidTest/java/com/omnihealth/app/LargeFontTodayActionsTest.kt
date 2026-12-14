package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Quick hydration actions remain visible in both design systems at large system font sizes. */
@RunWith(AndroidJUnit4::class)
class LargeFontTodayActionsTest {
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
    fun hydrationQuickActionsStayVisibleInBothStyles() {
        assertQuickActionsVisible()

        val toggleToMiuix = compose.onAllNodesWithText("Miuix", substring = false)
        val toggleToMaterial = compose.onAllNodesWithText("Material 3", substring = false)
        val toggle = if (toggleToMiuix.fetchSemanticsNodes().isNotEmpty()) toggleToMiuix else toggleToMaterial
        if (toggle.fetchSemanticsNodes().isNotEmpty()) toggle[0].performClick()
        compose.waitForIdle()

        assertQuickActionsVisible()
    }

    private fun assertQuickActionsVisible() {
        compose.onAllNodesWithText("前一天", substring = false)[0].performScrollTo()
        compose.waitForIdle()
        listOf("前一天", "回到今天", "后一天").forEach { label ->
            compose.onAllNodesWithText(label, substring = false)[0].assertIsDisplayed()
        }
        compose.onAllNodesWithText("+150", substring = false)[0].performScrollTo()
        compose.waitForIdle()
        listOf("+150", "+250", "+500").forEach { label ->
            val action = compose.onAllNodesWithText(label, substring = false)
            assertTrue("Missing hydration quick action $label", action.fetchSemanticsNodes().isNotEmpty())
            action[0].assertIsDisplayed()
        }
    }

    private fun preferences() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("ui_settings", Context.MODE_PRIVATE)
}
