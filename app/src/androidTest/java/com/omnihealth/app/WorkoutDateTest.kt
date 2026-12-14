package com.omnihealth.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.omnihealth.app.domain.TrainingSummary
import org.junit.Rule
import org.junit.Test
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class WorkoutDateTest {
    @get:Rule val screen = createAndroidComposeRule<ComponentActivity>()

    @Test fun materialDateSwitchKeepsCardHeightAndGuardsStart() = exercise(mi = false)
    @Test fun miuixDateSwitchKeepsCardHeightAndGuardsStart() = exercise(mi = true)

    private fun exercise(mi: Boolean) {
        var starts = 0
        screen.mainClock.autoAdvance = false
        screen.setContent {
            GardenTheme(mi) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1f)) {
                    MiuixTheme(controller = remember { ThemeController(ColorSchemeMode.System) }) {
                        var today by remember { mutableStateOf(true) }
                        Column {
                            Row {
                                TextButton(onClick = { today = false }) { Text("前一天") }
                                TextButton(onClick = { today = true }) { Text("回到今天") }
                            }
                            Workout(today = today, summary = TrainingSummary(0, 0, null), sport = "步行",
                                select = {}, active = null, seconds = 0, ready = true, pending = false,
                                start = { starts++ }, pause = {}, finish = {})
                            androidx.compose.foundation.layout.Spacer(Modifier.fillMaxWidth().height(8.dp))
                            Text("测量标记", Modifier.testTag("below-workout-marker"))
                        }
                    }
                }
            }
        }

        fun markerY(): Float = screen.onNodeWithTag("below-workout-marker").fetchSemanticsNode().boundsInRoot.top
        fun settle() {
            screen.mainClock.advanceTimeBy(1_000)
            screen.waitForIdle()
        }

        settle()
        val todayY = markerY()
        screen.onNodeWithText("前一天").performClick()
        settle()
        screen.onNodeWithText("开始训练").assertDoesNotExist()
        val historyY = markerY()
        val tolerancePx = with(screen.activity.resources.displayMetrics) { 2f * density }
        check(kotlin.math.abs(todayY - historyY) <= tolerancePx) {
            "Workout marker moved ${kotlin.math.abs(todayY - historyY) / tolerancePx * 2f}dp between dates"
        }

        // Exercise rapid date changes while the date transition is active, then start once.
        screen.onNodeWithText("回到今天").performClick()
        screen.mainClock.advanceTimeBy(32)
        screen.onNodeWithText("前一天").performClick()
        screen.mainClock.advanceTimeBy(32)
        screen.onNodeWithText("回到今天").performClick()
        settle()
        screen.onNodeWithText("开始训练").assertIsEnabled().performClick()
        screen.runOnIdle { check(starts == 1) }
    }
}
