package com.omnihealth.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** UI-only regression check: toggling the visual style while on Settings must not reset the route. */
@RunWith(AndroidJUnit4::class)
class ThemeRoutePreservationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private var initialStyle: Boolean? = null

    @Before
    fun captureStylePreference() {
        initialStyle = InstrumentationRegistry.getInstrumentation().targetContext
            .getSharedPreferences("ui_settings", android.content.Context.MODE_PRIVATE)
            .getBoolean("miuix_style_enabled", false)
    }

    @After
    fun restoreStylePreference() {
        initialStyle?.let { style ->
            InstrumentationRegistry.getInstrumentation().targetContext
                .getSharedPreferences("ui_settings", android.content.Context.MODE_PRIVATE)
                .edit().putBoolean("miuix_style_enabled", style).commit()
        }
    }

    @Test
    fun switchingStyleOnSettingsKeepsSettingsDestination() {
        compose.onAllNodesWithText("设置", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("本机数据与备份").fetchSemanticsNodes().isNotEmpty())

        val toMiuix = compose.onAllNodesWithText("切换到 Miuix", substring = false)
        val toMaterial = compose.onAllNodesWithText("切换到 Material Design 3", substring = false)
        val toggle = if (toMiuix.fetchSemanticsNodes().isNotEmpty()) toMiuix else toMaterial
        toggle[0].performClick()
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithText("本机数据与备份").fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodesWithText("● 设置", substring = false).fetchSemanticsNodes().isNotEmpty())

        val toggleBack = if (toMiuix.fetchSemanticsNodes().isNotEmpty()) toMiuix else toMaterial
        toggleBack[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("本机数据与备份").fetchSemanticsNodes().isNotEmpty())
    }
}
