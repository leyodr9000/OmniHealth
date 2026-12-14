package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home destinations expose the current page through the same selected-tab semantics in both styles. */
@RunWith(AndroidJUnit4::class)
class DestinationSemanticsTest {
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
    fun selectedDestinationIsAccessibleAsTabInBothStyles() {
        setStyle(miuix = false)
        verifySelectionInStyle(miuix = false)
        compose.onAllNodesWithText("今天", substring = false)[0].performClick()
        compose.waitForIdle()
        setStyle(miuix = true)
        verifySelectionInStyle(miuix = true)
    }

    private fun verifySelectionInStyle(miuix: Boolean) {
        listOf("今天", "时间线", "趋势", "设置").forEach { destinationLabel ->
            compose.onAllNodesWithText(destinationLabel, substring = true)[0].assertIsDisplayed()
        }
        assertSelectedTab("● 今天")

        compose.onAllNodesWithText("趋势", substring = false)[0].performClick()
        compose.waitForIdle()
        assertSelectedTab("● 趋势")
        assertEquals("Miuix=$miuix should expose one selected navigation tab", 1,
            compose.onAllNodes(isSelected()).fetchSemanticsNodes().size)
    }

    private fun assertSelectedTab(label: String) {
        val matcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab) and
            isSelected() and hasText(label)
        assertEquals("Selected tab '$label' missing for current destination", 1,
            compose.onAllNodes(matcher).fetchSemanticsNodes().size)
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
