package com.omnihealth.app

import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.sp
import org.junit.Rule
import org.junit.Test

class RollingTimerTest {
    @get:Rule val screen=createComposeRule()

    @Test fun onlyChangedPlacesMove() {
        val seconds=mutableLongStateOf(8)
        screen.setContent {
            CompositionLocalProvider(LocalReduceMotion provides false) {
                RollingTimer(seconds.longValue,52.sp,Color.White,Modifier.testTag("timer").background(Color.Black))
            }
        }
        screen.mainClock.autoAdvance=false
        val node=screen.onNodeWithTag("timer")
        fun frame()=node.captureToImage().asAndroidBitmap()
        fun change(value:Long) {
            screen.runOnUiThread { seconds.longValue=value }
            screen.mainClock.advanceTimeBy(112)
        }
        fun checkChange(next:Long, staticFraction:Float) {
            val before=frame()
            change(next)
            val middle=frame()
            screen.mainClock.advanceTimeBy(350)
            val after=frame()
            check(before.width==middle.width && middle.width==after.width)
            check(!middle.sameAs(before) && !middle.sameAs(after))
            val end=(before.width*staticFraction).toInt()
            for(y in 0 until before.height) for(x in 0 until end) {
                check(before.getPixel(x,y)==middle.getPixel(x,y) && before.getPixel(x,y)==after.getPixel(x,y))
            }
        }
        checkChange(9,.74f)
        checkChange(10,.51f)
        change(59)
        screen.mainClock.advanceTimeBy(400)
        checkChange(60,.21f)
        node.assertTextEquals("01:00")
        change(3599)
        screen.mainClock.advanceTimeBy(400)
        change(3600)
        screen.mainClock.advanceTimeBy(400)
        node.assertTextEquals("1:00:00")
    }
}
