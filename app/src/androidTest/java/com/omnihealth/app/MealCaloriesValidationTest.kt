package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Calories are optional; zero is valid and out-of-range values are rejected consistently. */
@RunWith(AndroidJUnit4::class)
class MealCaloriesValidationTest {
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
    fun zeroCaloriesAllowedAndOutOfRangeValidationMatchesInBothStyles() {
        setStyle(miuix = false)
        verifyCaloriesValidationInStyle(miuix = false)
        setStyle(miuix = true)
        verifyCaloriesValidationInStyle(miuix = true)
    }

    private fun verifyCaloriesValidationInStyle(miuix: Boolean) {
        val summaryBefore = mealSummaryText()
        compose.onAllNodesWithText("记一餐", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("记录餐食", substring = false).fetchSemanticsNodes().isNotEmpty())

        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextInput("test meal")
        fields[1].performTextInput("0")
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("请输入 0–5000 的整数", substring = false).fetchSemanticsNodes().isEmpty())
        compose.onAllNodesWithText("保存", substring = false)[0].assertIsEnabled()

        fields[1].performTextClearance()
        fields[1].performTextInput("5001")
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("请输入 0–5000 的整数", substring = false).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText("保存", substring = false)[0].assertIsNotEnabled()

        compose.onAllNodesWithText("取消", substring = false)[0].performClick()
        compose.waitForIdle()
        assertEquals("Meal summary changed after cancelling in Miuix=$miuix", summaryBefore, mealSummaryText())
    }

    private fun setStyle(miuix: Boolean) {
        val toggleToMiuix = compose.onAllNodesWithText("Miuix", substring = false)
        val toggleToMaterial = compose.onAllNodesWithText("Material 3", substring = false)
        val needed = if (miuix) toggleToMiuix else toggleToMaterial
        if (needed.fetchSemanticsNodes().isNotEmpty()) needed[0].performClick()
        compose.waitForIdle()
    }

    private fun mealSummaryText(): String {
        val node = compose.onAllNodes(hasText("已记", substring = true))[0].fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].joinToString(separator = "") { it.text }
    }

    private fun preferences() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("ui_settings", Context.MODE_PRIVATE)
}
