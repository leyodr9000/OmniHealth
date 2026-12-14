package com.omnihealth.app

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import android.view.KeyEvent
import androidx.test.platform.app.InstrumentationRegistry
import com.omnihealth.app.data.TrainingSession
import com.omnihealth.app.domain.TrainingSummary
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** Exercises the UI with in-memory callbacks; no database or health records are used. */
class WorkoutMotionTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Test fun materialLifecycle() = lifecycle(mi = false, reduced = false)
    @Test fun materialLifecycleReducedMotion() = lifecycle(mi = false, reduced = true)
    @Test fun miuixLifecycle() = lifecycle(mi = true, reduced = false)
    @Test fun miuixLifecycleReducedMotion() = lifecycle(mi = true, reduced = true)

    private fun lifecycle(mi: Boolean, reduced: Boolean) {
        var starts = 0
        var pauses = 0
        var finishes = 0
        val session = TrainingSession(title = "步行", startedAtEpochMillis = 0L,
            localDate = "2026-12-13", timeZoneId = "UTC")
        screen.setContent {
            GardenTheme(mi) {
                MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                    CompositionLocalProvider(LocalReduceMotion provides reduced) {
                        var active by remember { mutableStateOf<TrainingSession?>(null) }
                        Workout(today = true, summary = TrainingSummary(0, 0, null), sport = "步行",
                            select = {}, active = active, seconds = 12, ready = true, pending = false,
                            start = { starts++; active = session },
                            pause = { pauses++; active = active?.copy(pausedAtEpochMillis = if (active?.pausedAtEpochMillis == null) 1L else null) },
                            finish = { finishes++; active = null })
                    }
                }
            }
        }
        fun dialogText(value: String) = screen.onNode(hasText(value) and hasAnyAncestor(isDialog()))
        fun pressBack() {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            dialogText("收起").assertIsDisplayed()
            screen.waitUntil(5_000) {
                var hostHasFocus = true
                instrumentation.runOnMainSync { hostHasFocus = screen.activity.window.decorView.hasWindowFocus() }
                !hostHasFocus
            }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            screen.waitForIdle()
        }
        screen.onNodeWithText("开始训练").performClick()
        dialogText("收起").assertIsDisplayed()
        dialogText("暂停训练").performClick()
        dialogText("已暂停").assertIsDisplayed()
        dialogText("继续训练").performClick()
        dialogText("结束训练").performClick()
        dialogText("确认结束").assertIsDisplayed()
        pressBack()
        dialogText("确认结束").assertDoesNotExist()
        screen.runOnIdle { check(finishes == 0) }
        dialogText("收起").performClick()
        screen.waitUntil(3_000) { screen.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        screen.onNodeWithText("全屏计时").performClick()
        pressBack()
        screen.waitUntil(3_000) { screen.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        screen.onNodeWithText("全屏计时").performClick()
        dialogText("结束训练").performClick()
        dialogText("确认结束").performClick()
        screen.onNodeWithText("开始训练").assertIsDisplayed()
        screen.runOnIdle { check(starts == 1 && pauses == 2 && finishes == 1) }
    }
}
