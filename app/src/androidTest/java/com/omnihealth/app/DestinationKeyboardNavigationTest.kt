package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** D-pad focus traverses the destination group and keyboard activation selects the focused page. */
@RunWith(AndroidJUnit4::class)
class DestinationKeyboardNavigationTest {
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
    fun dpadMovesFocusAndEnterNavigatesInBothStyles() {
        setStyle(miuix = false)
        assertDpadNavigatesToTimeline(activationKey = Key.Enter)
        compose.onAllNodesWithText("今天", substring = false)[0].performClick()
        compose.waitForIdle()

        setStyle(miuix = true)
        assertDpadNavigatesToTimeline(activationKey = Key.DirectionCenter)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun assertDpadNavigatesToTimeline(activationKey: Key) {
        val today = compose.onNode(hasText("● 今天") and isSelected())
        today.performSemanticsAction(SemanticsActions.RequestFocus)
        assertEquals(1, compose.onAllNodes(hasText("● 今天") and isFocused()).fetchSemanticsNodes().size)

        today.performKeyInput { pressKey(Key.DirectionRight) }
        val focusedTimeline = compose.onNode(hasText("时间线") and isFocused())
        assertEquals("D-pad Right should move focus from Today to Timeline", 1,
            compose.onAllNodes(hasText("时间线") and isFocused()).fetchSemanticsNodes().size)

        focusedTimeline.performKeyInput { pressKey(activationKey) }
        compose.waitForIdle()
        assertEquals("Keyboard activation should open the focused Timeline destination", 1,
            compose.onAllNodes(hasText("● 时间线") and isSelected()).fetchSemanticsNodes().size)
        assertEquals("Keyboard focus should remain on the newly selected destination", 1,
            compose.onAllNodes(hasText("● 时间线") and isFocused()).fetchSemanticsNodes().size)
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
