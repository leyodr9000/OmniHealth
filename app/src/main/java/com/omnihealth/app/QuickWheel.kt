package com.omnihealth.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

private data class Shortcut(val icon:String,val label:String,val id:String,val x:Float,val y:Float)
private val shortcuts=listOf(
    Shortcut("拍照","拍照识别","camera",-1f,-88f),
    Shortcut("录音","语音速记","voice",0f,-146f),
    Shortcut("饮食","记一餐","meal",1f,-88f)
)

@Stable
private class WheelState {
    var anchor by mutableStateOf(Offset.Zero)
    var origin by mutableStateOf(Offset.Zero)
    var span by mutableFloatStateOf(100f)
    var expanded by mutableStateOf(false)
    var target by mutableIntStateOf(-1)
    var dispatch:(String)->Unit={}
    // Invalidates an in-flight press when Back or another close action wins.
    var gestureGeneration=0
        private set
    fun close() { gestureGeneration++;expanded=false;target=-1 }
    fun select(index:Int) {
        if(!expanded) return
        close()
        shortcuts.getOrNull(index)?.let { dispatch(it.id) }
    }
}
private val LocalWheel=staticCompositionLocalOf<WheelState?> { null }

@Composable
private fun Hub(mi:Boolean,rotation:()->Float) {
    val c=MaterialTheme.colorScheme
    val shape=if(mi) CircleShape else continuousShape(17.dp)
    Box(Modifier.size(if(mi) 47.dp else 52.dp).shadow(if(mi) 3.dp else 1.dp,shape)
        .background(if(mi) Color(0xff2877ff) else c.primary,shape),contentAlignment=Alignment.Center) {
        Box(Modifier.graphicsLayer { rotationZ=rotation() }) { Mark("+",if(mi) Color.White else c.onPrimary,29) }
    }
}

@Composable
internal fun DockHub(mi:Boolean,modifier:Modifier) {
    val wheel=LocalWheel.current
    val haptic=LocalHapticFeedback.current
    Box(modifier.height(if(mi) 53.dp else 65.dp)
        .onGloballyPositioned { wheel?.anchor=it.positionInRoot()+Offset(it.size.width/2f,it.size.height/2f) }
        .semantics {
            role=Role.Button
            contentDescription="快捷记录"
            onClick { wheel?.expanded=true;true }
        }.focusable()
        .pointerInput(wheel) {
            if(wheel==null) return@pointerInput
            val dp=density
            awaitEachGesture {
                val down=awaitFirstDown()
                down.consume()
                wheel.expanded=true
                val gestureGeneration=wheel.gestureGeneration
                val center=Offset(size.width/2f,size.height/2f)
                var moved=false
                var finished=false
                try {
                    while(true) {
                        val event=awaitPointerEvent()
                        if(wheel.gestureGeneration!=gestureGeneration) break
                        val finger=event.changes.singleOrNull() ?: break
                        if(finger.id!=down.id || finger.isConsumed) break
                        val p=(finger.position-center)/dp
                        if(!moved && (finger.position-down.position).getDistance()>viewConfiguration.touchSlop) {
                            moved=true
                        }
                        if(moved) {
                            // Use direction, not just the icon bounds, so a short thumb flick works.
                            val match=when {
                                p.y > -32f || p.getDistance() !in 66f..209f -> -1
                                p.x < p.y*.5f -> 0
                                p.x > -p.y*.5f -> 2
                                else -> 1
                            }
                            if(wheel.target!=match && match>=0) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            wheel.target=match
                        }
                        finger.consume()
                        if(!finger.pressed) {
                            finished=true
                            if(moved) wheel.select(wheel.target) else wheel.expanded=true
                            break
                        }
                    }
                } finally {
                    if(!finished && wheel.gestureGeneration==gestureGeneration) wheel.close()
                }
            }
        },contentAlignment=Alignment.Center) {
        Hub(mi) { 0f }
    }
}

@Composable
internal fun QuickWheelHost(mi:Boolean,open:(String)->Unit,content:@Composable ()->Unit) {
    val wheel=remember(mi) { WheelState() }
    SideEffect { wheel.dispatch=open }
    val density=LocalDensity.current
    val closeFocusRequester=remember { FocusRequester() }
    val reduceMotion=LocalReduceMotion.current
    LaunchedEffect(wheel.expanded) {
        if(wheel.expanded) closeFocusRequester.requestFocus()
    }
    val animatedProgress=animateFloatAsState(if(wheel.expanded) 1f else 0f,
        if(wheel.expanded) MotionTokens.expressive else MotionTokens.standard,label="wheel")
    val progress=remember(animatedProgress,reduceMotion,wheel) {
        derivedStateOf { if(reduceMotion) if(wheel.expanded) 1f else 0f else animatedProgress.value }
    }
    // Composition only needs to observe whether the exit has finished, not every frame.
    val hasVisibleProgress=remember(progress) { derivedStateOf(structuralEqualityPolicy()) { progress.value>.001f } }
    Box(Modifier.fillMaxSize().onGloballyPositioned {
        wheel.origin=it.positionInRoot()
        wheel.span=(it.size.width/density.density*.275f).coerceIn(88f,111f)
    }) {
        CompositionLocalProvider(LocalWheel provides wheel) {
            Box(if(wheel.expanded) Modifier.clearAndSetSemantics { } else Modifier) { content() }
        }
        BackHandler(enabled=wheel.expanded) { wheel.close() }
        if(wheel.expanded || hasVisibleProgress.value) {
            val c=MaterialTheme.colorScheme
            val night=isSystemInDarkTheme()
            val panel=if(mi && night) Color(0xff25262b) else c.surface
            val center=wheel.anchor-wheel.origin
            val px=density.density
            val actionShape=if(mi) CircleShape else continuousShape(22.dp)
            Box(Modifier.fillMaxSize().graphicsLayer { alpha=progress.value.coerceIn(0f,1f) }
                .then(if(wheel.expanded) Modifier.semantics { paneTitle="快捷记录"; isTraversalGroup=true }
                    else Modifier.clearAndSetSemantics { })
                .clickable(remember { MutableInteractionSource() },null,enabled=wheel.expanded,onClickLabel="收起快捷记录") { wheel.close() }) {
                Canvas(Modifier.matchParentSize()) {
                    drawRect(Color.Black.copy(alpha=if(night) .56f else .30f))
                    val radius=(128f+90f*progress.value)*px
                    val width=maxOf(size.width*.63f,213.dp.toPx())
                    drawOval(panel,Offset(center.x-width,center.y-radius),Size(width*2,radius*2))
                    drawRect(panel,Offset(0f,center.y),Size(size.width,size.height-center.y))
                }
            }
            shortcuts.forEachIndexed { index,action ->
                val active=wheel.target==index
                val zoom=if(reduceMotion) rememberUpdatedState(if(active) 1.15f else 1f) else animateFloatAsState(if(active) 1.15f else 1f,spring(.72f,650f),label="pick")
                val accent=if(mi) Color(0xff2877ff) else c.primary
                val base=if(mi) accent.copy(.13f) else c.primaryContainer
                val targetBg=if(active) accent else base
                val bg=if(reduceMotion) targetBg else animateColorAsState(targetBg,tween(95)).value
                val ink=if(mi) {
                    if(active) Color.White else if(isSystemInDarkTheme()) Color(0xff93beff) else Color(0xff095ed6)
                } else if(active) c.onPrimary else c.primary
                Column(Modifier.absoluteOffset {
                    IntOffset((center.x+action.x*wheel.span*px*progress.value-46*px).roundToInt(),
                        (center.y+action.y*px*progress.value-36*px).roundToInt())
                }.width(92.dp).graphicsLayer {
                    val alpha=progress.value.coerceIn(0f,1f)
                    this.alpha=alpha
                    scaleX=zoom.value*(.68f+.32f*alpha);scaleY=scaleX
                }.clip(continuousShape(24.dp))
                    .then(if(wheel.expanded) Modifier else Modifier.clearAndSetSemantics { })
                    .clickable(enabled=wheel.expanded,role=Role.Button) {
                    wheel.select(index)
                }.padding(vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.size(60.dp).background(bg,actionShape),contentAlignment=Alignment.Center) {
                        Mark(action.icon,ink,28)
                    }
                    Spacer(Modifier.height(6.dp))
                    val label=if(density.fontScale>1.32f) listOf("拍照","语音","餐食")[index] else action.label
                    Text(label,color=if(active && !mi) c.primary else c.onSurface,
                        fontSize=14.sp,lineHeight=20.sp,fontWeight=if(active) FontWeight.Bold else FontWeight.Medium)
                }
            }
            Box(Modifier.absoluteOffset {
                IntOffset((center.x-30*px).roundToInt(),(center.y-30*px).roundToInt())
            }.size(60.dp).clip(CircleShape)
                .then(if(wheel.expanded) Modifier.semantics { contentDescription="关闭快捷记录" }
                    else Modifier.clearAndSetSemantics { })
                .focusRequester(closeFocusRequester).focusable(enabled=wheel.expanded)
                .clickable(enabled=wheel.expanded,role=Role.Button) { wheel.close() },contentAlignment=Alignment.Center) {
                Hub(mi) { 45f*progress.value }
            }
        }
    }
}
