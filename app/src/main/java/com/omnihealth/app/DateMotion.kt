package com.omnihealth.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.graphicsLayer
import java.time.LocalDate

internal class DateSwipeState {
    var preview by mutableStateOf<LocalDate?>(null)
    var weekday by mutableFloatStateOf(-1f)
    fun clear() { preview=null; weekday=-1f }
}

@Composable
internal fun rememberDateSwipeState(): DateSwipeState = remember { DateSwipeState() }

// A week strip is an absolute selector. The compact month/day header instead
// scrubs relative to the date under the initial press, including across weeks.
@Composable
internal fun Modifier.dateSwipe(
    date: LocalDate, onDateChange: (LocalDate) -> Unit, state: DateSwipeState,
    weekStrip: Boolean = false
): Modifier {
    val rtl=LocalLayoutDirection.current==LayoutDirection.Rtl
    val callback by rememberUpdatedState(onDateChange)
    return pointerInput(date,rtl,state,weekStrip) {
        awaitEachGesture {
            val down=awaitFirstDown(requireUnconsumed=false)
            val unit=if(weekStrip) size.width / 7f else 42.dp.toPx()
            if(unit<=0f) return@awaitEachGesture
            val monday=date.minusDays(date.dayOfWeek.value-1L)
            fun track(x:Float,y:Float) {
                val margin=20.dp.toPx()
                if(y < -margin || y>size.height+margin) {
                    state.clear()
                    return
                }
                if(weekStrip) {
                    val logicalX=if(rtl) size.width-x else x
                    val position=(logicalX/unit-.5f).coerceIn(0f,6f)
                    state.weekday=position
                    state.preview=monday.plusDays(position.roundToInt().toLong())
                } else {
                    val days=((x-down.position.x)*(if(rtl) -1 else 1)/unit).roundToInt()
                    state.preview=date.plusDays(days.toLong())
                }
            }
            try {
                val slop=awaitHorizontalTouchSlopOrCancellation(down.id) { event,_ ->
                    event.consume()
                    track(event.position.x,event.position.y)
                } ?: return@awaitEachGesture
                val finished=horizontalDrag(slop.id) { event ->
                    event.consume()
                    track(event.position.x,event.position.y)
                }
                val target=state.preview
                if(finished && target!=null && target!=date) callback(target)
            } finally {
                state.clear()
            }
        }
    }
}

@Composable
internal fun DatePreview(date:LocalDate,state:DateSwipeState,content:@Composable (LocalDate)->Unit) {
    val preview=state.preview
    if(preview!=null) content(preview) else DateMotion(date,content)
}

/** Compact directional transition shared by both date headers. */
@Composable
internal fun DateMotion(date: LocalDate, content: @Composable (LocalDate) -> Unit) {
    if (LocalReduceMotion.current) {
        content(date)
        return
    }
    // AnimatedContent's initial state can lag behind an interrupted target.
    // Compare with the last committed target so a quick reversal keeps its direction.
    var previousTarget by remember { mutableStateOf(date) }
    val direction = remember(date) { if (date >= previousTarget) 1 else -1 }
    SideEffect { previousTarget = date }
    AnimatedContent(
        targetState = date,
        transitionSpec = {
            (slideInHorizontally(tween(MotionTokens.dateDurationMillis)) { it * direction / 2 } +
                fadeIn(tween(MotionTokens.dateDurationMillis))) togetherWith
                (slideOutHorizontally(tween(MotionTokens.dateDurationMillis)) { -it * direction / 2 } +
                    fadeOut(tween(MotionTokens.dateDurationMillis))) using SizeTransform(clip = false)
        },
        label = "date-direction"
    ) { value -> content(value) }
}

@Composable
internal fun datePressSource(): MutableInteractionSource = remember { MutableInteractionSource() }

@Composable
internal fun Modifier.motionPress(source: MutableInteractionSource, pressedScale: Float = MotionTokens.tapScale): Modifier {
    if (LocalReduceMotion.current) return this
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = if (pressed) MotionTokens.quick else if (LocalMi.current) MotionTokens.expressive else MotionTokens.standard,
        label = "motion-press"
    )
    return graphicsLayer { scaleX = scale; scaleY = scale }
}
