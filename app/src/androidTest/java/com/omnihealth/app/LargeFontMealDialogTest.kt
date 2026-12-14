package com.omnihealth.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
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

/** All meal-type choices stay accessible in the meal-entry dialog with large system text. */
@RunWith(AndroidJUnit4::class)
class LargeFontMealDialogTest {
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
    fun allMealTypesStayVisibleInBothStylesAtLargeFontScale() {
        setStyle(miuix = false)
        verifyMealTypesVisible(miuix = false)
        closeWithoutSaving()

        setStyle(miuix = true)
        verifyMealTypesVisible(miuix = true)
        closeWithoutSaving()
    }

    private fun verifyMealTypesVisible(miuix: Boolean) {
        val addMeal = compose.onAllNodesWithText("记一餐", substring = false)[0]
        addMeal.performScrollTo()
        compose.waitForIdle()
        addMeal.performClick()
        compose.waitForIdle()
        assertTrue("Meal title input missing", compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty())
        compose.onAllNodesWithText("可选；留空不估算", substring = false)[0].assertIsDisplayed()
        listOf("早餐", "午餐", "晚餐", "加餐").forEach { type ->
            val option = compose.onAllNodesWithText(type, substring = true)
            assertTrue("Meal type '$type' missing", option.fetchSemanticsNodes().isNotEmpty())
            option[0].assertIsDisplayed()
        }
        val photoButton = compose.onAllNodesWithText("添加照片", substring = true)[0]
        photoButton.performScrollTo()
        compose.waitForIdle()
        photoButton.assertIsDisplayed()
        val photoInfo = compose.onAllNodesWithText("JPEG/PNG · 最多 8 MiB", substring = false)[0]
        photoInfo.performScrollTo()
        compose.waitForIdle()
        photoInfo.assertIsDisplayed()
        val calorieField = compose.onAllNodes(hasSetTextAction())[1]
        calorieField.performScrollTo()
        calorieField.performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("取消", substring = false)[0].assertIsDisplayed()
        compose.onAllNodesWithText("保存", substring = false)[0].assertIsDisplayed()
    }

    private fun closeWithoutSaving() {
        compose.onAllNodesWithText("取消", substring = false)[0].performClick()
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("记录餐食", substring = false).fetchSemanticsNodes().isEmpty())
    }

    private fun setStyle(miuix: Boolean) {
        val targetLabel = if (miuix) "Miuix" else "Material 3"
        val target = compose.onAllNodesWithText(targetLabel, substring = false)
        if (target.fetchSemanticsNodes().isNotEmpty()) {
            target[0].performScrollTo()
            target[0].performClick()
        }
        compose.waitForIdle()
    }

    private fun preferences() = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("ui_settings", Context.MODE_PRIVATE)
}
