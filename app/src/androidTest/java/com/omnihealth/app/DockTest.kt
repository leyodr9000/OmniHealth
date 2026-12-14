package com.omnihealth.app

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.omnihealth.app.domain.HomeDestination
import org.junit.Rule
import org.junit.Test

class DockTest {
    @get:Rule val screen = createComposeRule()

    private var current by mutableStateOf(HomeDestination.TODAY)
    private var changes = 0

    private fun display(mi: Boolean) {
        screen.setContent {
            GardenTheme(mi) {
                if(mi) MiDock(current, change = { current=it;changes++ })
                else Dock(current) { current = it; changes++ }
            }
        }
    }

    private fun checkWheel(mi:Boolean) {
        val routes=mutableListOf<String>()
        screen.setContent {
            GardenTheme(mi) {
                QuickWheelHost(mi,{routes.add(it)}) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize(),
                        contentAlignment=androidx.compose.ui.Alignment.BottomCenter) {
                        if(mi) MiDock(current, change = { current=it; changes++ })
                        else Dock(current) { current=it; changes++ }
                    }
                }
            }
        }
        val hub=screen.onNodeWithContentDescription("快捷记录")
        hub.performTouchInput { click() }
        screen.onNodeWithText("拍照识别").assertIsDisplayed().performClick()
        screen.waitForIdle()
        hub.performTouchInput {
            val dp=height/(if(mi) 53f else 65f)
            swipe(center,center+Offset(0f,-112f*dp),320)
        }
        screen.waitForIdle()
        hub.performTouchInput {
            val dp=height/(if(mi) 53f else 65f)
            swipe(center,center+Offset(98f,-77f)*dp,320)
        }
        screen.waitForIdle()
        hub.performTouchInput {
            down(center)
            moveTo(center+Offset(-height*1.6f,-height*1.4f))
            moveTo(center)
            up()
        }
        screen.waitForIdle()
        hub.performTouchInput {
            down(center)
            moveTo(center+Offset(0f,-height*1.8f))
            cancel()
        }
        screen.waitForIdle()
        screen.onNodeWithText("今天").assertIsSelected()
        screen.runOnIdle { check(routes==listOf("camera","voice","meal") && changes==0) { routes.toString() } }
    }

    private fun backWhileHoldingWheel(mi: Boolean) {
        val routes = mutableListOf<String>()
        lateinit var back: OnBackPressedDispatcher
        screen.setContent {
            back = checkNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
            GardenTheme(mi) {
                QuickWheelHost(mi, { routes.add(it) }) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize(),
                        contentAlignment = androidx.compose.ui.Alignment.BottomCenter
                    ) {
                        if (mi) MiDock(current, change = { current = it })
                        else Dock(current) { current = it }
                    }
                }
            }
        }
        val hub = screen.onNodeWithContentDescription("快捷记录")
        hub.performTouchInput { down(center) }
        screen.onNodeWithContentDescription("关闭快捷记录").assertExists()
        screen.runOnIdle { back.onBackPressed() }
        hub.performTouchInput {
            moveTo(center + Offset(0f, -height * 1.8f))
            up()
        }
        screen.onNodeWithContentDescription("关闭快捷记录").assertDoesNotExist()
        screen.runOnIdle { check(routes.isEmpty()) }
        // A new gesture must still work after the interrupted one.
        hub.performTouchInput { click() }
        screen.onNodeWithText("拍照识别").performClick()
        screen.runOnIdle { check(routes == listOf("camera")) }
    }

    @Test fun materialBackWhileHoldingWheel() = backWhileHoldingWheel(false)
    @Test fun miBackWhileHoldingWheel() = backWhileHoldingWheel(true)

    @Test fun miWheel() = checkWheel(true)
    @Test fun materialWheel() = checkWheel(false)
    @Test fun pressCancelAndReselect() {
        display(false)
        val target = screen.onNodeWithText("时间线")
        target.performTouchInput { down(center) }
        target.assertIsNotSelected()
        target.performTouchInput { cancel() }
        screen.onNodeWithText("今天").assertIsSelected().performClick()
        screen.runOnIdle { check(changes == 0) }
        target.performTouchInput { click(Offset(center.x, height * .78f)) }
        target.assertIsSelected().performClick()
        screen.runOnIdle { check(changes == 1) }
    }

    @Test fun rapidSwitchAndBack() {
        display(true)
        screen.mainClock.autoAdvance = false
        for (name in listOf("设置","时间线","趋势","设置")) {
            screen.onNodeWithText(name).performTouchInput { click(Offset(center.x, height * .3f)) }
            screen.mainClock.advanceTimeBy(48)
        }
        screen.mainClock.autoAdvance = true
        screen.onNodeWithText("设置").assertIsSelected()
        screen.onAllNodes(isSelected()).assertCountEquals(1)
        screen.runOnIdle { check(changes == 4); current = HomeDestination.TODAY }
        screen.onNodeWithText("今天").assertIsSelected()
        screen.onAllNodes(isSelected()).assertCountEquals(1)
    }
    @Test fun miDragAcrossTabs() {
        display(true)
        screen.onRoot().performTouchInput {
            swipe(Offset(width*.18f,center.y),Offset(width*.61f,center.y),420)
        }
        screen.onNodeWithText("趋势").assertIsSelected()
        screen.onAllNodes(isSelected()).assertCountEquals(1)
    }
}

