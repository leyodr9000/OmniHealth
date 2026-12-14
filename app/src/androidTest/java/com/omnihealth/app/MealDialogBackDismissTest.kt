package com.omnihealth.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Back dismisses an uncommitted meal draft in both UI styles; no record is created. */
@RunWith(AndroidJUnit4::class)
class MealDialogBackDismissTest {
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
    fun backCancelsMealDraftWithoutCreatingRecordInBothStyles() {
        setStyle(false)
        assertMealDraftBackDismissed()
        setStyle(true)
        assertMealDraftBackDismissed()
    }

    private fun setStyle(miuix: Boolean) {
        val toggleToMiuix = compose.onAllNodesWithText("Miuix", substring = false)
        val toggleToMaterial = compose.onAllNodesWithText("Material 3", substring = false)
        val needed = if (miuix) toggleToMiuix else toggleToMaterial
        if (needed.fetchSemanticsNodes().isNotEmpty()) needed[0].performClick()
        compose.waitForIdle()
    }

    private fun assertMealDraftBackDismissed() {
        val mealSummaryBefore = mealSummaryText()
        compose.onAllNodesWithText("记一餐", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("记录餐食", substring = false).fetchSemanticsNodes().isNotEmpty())

        compose.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.waitForIdle()

        assertTrue(compose.onAllNodesWithText("记录餐食", substring = false).fetchSemanticsNodes().isEmpty())
        assertTrue(mealSummaryText() == mealSummaryBefore)
    }

    private fun mealSummaryText(): String {
        val node = compose.onAllNodes(hasText("已记", substring = true))[0].fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].joinToString(separator = "") { it.text }
    }
}
