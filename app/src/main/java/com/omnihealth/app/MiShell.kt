package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.omnihealth.app.domain.HomeDestination
import java.time.LocalDate
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.basic.Text as MiText
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalMi = compositionLocalOf { false }
private val blue = Color(0xff2877ff)

@Composable
internal fun MiDock(current:HomeDestination,change:(HomeDestination)->Unit,glass:DockBackdrop?=null) {
    val rtl=androidx.compose.ui.platform.LocalLayoutDirection.current==LayoutDirection.Rtl
    val tabs=HomeDestination.entries
    val night=isSystemInDarkTheme()
    val ink=if(night) Color(0xff83b7ff) else Color(0xff0966ef)
    val inactive=if(night) Color(0xffd2d3d9) else Color(0xff494b51)
    var pointer by remember { mutableFloatStateOf(-1f) }
    var cancelled by remember { mutableStateOf(false) }
    fun slot(index:Int)=if(index<2) index else index+1
    fun tabIndex(x:Float)=if(x<2) (x+.5f).toInt().coerceAtMost(1) else (x-.5f).toInt().coerceAtLeast(2)
    val selection=if(pointer<0f) slot(current.ordinal).toFloat() else pointer
    val currentTab by rememberUpdatedState(current)
    val callback by rememberUpdatedState(change)
    val x by animateFloatAsState(selection,if(pointer>=0) snap() else spring(.84f,480f),label="mi-dock")
    Row(Modifier.navigationBarsPadding().padding(start=19.dp,end=19.dp,top=10.dp,bottom=22.dp).fillMaxWidth()
        .shadow(10.dp,CircleShape,ambientColor=Color(0x44243251),spotColor=Color(0x46243862))
        .clip(CircleShape).dockGlass(glass,night)
        .border(1.dp,Brush.verticalGradient(listOf(Color.White.copy(if(night) .36f else .98f),
            Color.White.copy(.12f),Color.White.copy(if(night) .2f else .78f))),CircleShape)
        .padding(5.dp).selectableGroup()
        .drawBehind {
            val width=size.width/(tabs.size+1)
            val left=if(rtl) size.width-width*(x+1) else width*x
            drawRoundRect(ink.copy((if(night) .21f else .115f)*kotlin.math.abs(x-2f).coerceAtMost(1f)),Offset(left,0f),Size(width,size.height),CornerRadius(size.height/2))
        }.pointerInput(rtl) {
            fun index(p:Offset):Float {
                val fraction=if(rtl) 1-p.x/size.width else p.x/size.width
                return (fraction*(tabs.size+1)-.5f).coerceIn(0f,tabs.size.toFloat())
            }
            detectHorizontalDragGestures(onDragStart={ cancelled=false;pointer=index(it) },
                onDragCancel={ pointer=-1f },
                onDragEnd={
                    if(!cancelled && pointer>=0 && pointer !in 1.5f..2.5f) {
                        val target=tabs[tabIndex(pointer)]
                        if(target!=currentTab) callback(target)
                    }
                    pointer=-1f
                }) { event,_ ->
                    event.consume()
                    if(event.position.y !in 0f..size.height.toFloat()) cancelled=true
                    pointer=if(cancelled) -1f else index(event.position)
                }
        }) {
        tabs.forEach { tab ->
            if(tab.ordinal==2) DockHub(true,Modifier.weight(1f))
            val source=remember { MutableInteractionSource() }
            val down by source.collectIsPressedAsState()
            val focus by source.collectIsFocusedAsState()
            val active=current==tab
            val selected=tab.ordinal==tabIndex(selection)
            val tint by animateColorAsState(if(selected||down) ink else inactive,tween(120))
            val press by animateFloatAsState(if(down) .9f else 1f,spring(.75f,650f))
            Column(Modifier.weight(1f).clip(CircleShape).then(if(focus) Modifier.border(2.dp,ink,CircleShape) else Modifier)
                .selectable(active,source,null,role=Role.Tab) { if(!active) change(tab) }
                .scale(press).padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Mark(tab.label,tint,22)
                Text(tab.label,color=tint,fontSize=11.sp,lineHeight=17.sp,fontWeight=FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun MiTitle(title:String,date:LocalDate?=null,change:(LocalDate)->Unit={},week:Boolean=false) {
    val ink=MaterialTheme.colorScheme.onSurface
    val swipeState = rememberDateSwipeState()
    Row(Modifier.fillMaxWidth().padding(start=5.dp,top=12.dp,bottom=6.dp).then(if(date != null) Modifier.dateSwipe(date, change, swipeState) else Modifier),verticalAlignment=Alignment.CenterVertically) {
        MiText(title,style=MiuixTheme.textStyles.title1.copy(fontWeight=FontWeight.Medium,fontSize=32.sp,lineHeight=40.sp),modifier=Modifier.weight(1f))
        if(date!=null) Row(verticalAlignment=Alignment.CenterVertically) {
            fun move(n:Long) { change(if(n==0L) LocalDate.now() else date.plusDays(n)) }
            listOf(-1L,0L,1L).forEach { n ->
                val desc=when(n) { -1L->"前一天";0L->"回到今天";else->"后一天" }
                val source = datePressSource()
                Box(Modifier.heightIn(min=44.dp).widthIn(min=38.dp).clip(CircleShape).motionPress(source)
                    .clickable(interactionSource=source, indication=androidx.compose.material3.ripple(bounded=false)) { move(n) }
                    .semantics { contentDescription=desc },contentAlignment=Alignment.Center) {
                    if(n==0L) DatePreview(date,swipeState) { shown -> Text("${shown.monthValue}月${shown.dayOfMonth}日",fontSize=14.sp,color=ink) }
                    else Mark(desc,ink,16)
                }
            }
        }
    }
    if(week && date!=null) {
        Spacer(Modifier.height(8.dp))
        WeekSelector(date,change,swipeState,true)
    }
}


@Composable
internal fun MiSteps(steps:Long?,active:Boolean,summary:String,today:Boolean,onClick:()->Unit) {
    val start=if(isSystemInDarkTheme()) Color(0xff173567) else Color(0xff2868ee)
    val end=if(isSystemInDarkTheme()) Color(0xff28488d) else Color(0xff529dff)
    val source = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().clip(continuousShape(22.dp)).background(Brush.linearGradient(listOf(start,end)))
        .motionPress(source, MotionTokens.cardTapScale)
        .clickable(interactionSource=source, indication=null, onClick=onClick)) {
        Canvas(Modifier.matchParentSize()) {
            val center=Offset(size.width*.78f,size.height*.50f)
            val radius=minOf(size.height*.34f,size.width*.145f)
            repeat(4) { i ->
                drawCircle(Color.White.copy(.07f),radius*(1.3f+i*.38f),center,style=Stroke(1.dp.toPx()))
            }
            if(today) return@Canvas
            drawCircle(Color.White.copy(.19f),radius,center,style=Stroke(7.dp.toPx()))
            repeat(32) { i ->
                rotate(i*11.25f,center) {
                    drawLine(Color.White.copy(.63f),center+Offset(0f,-radius*.73f),center+Offset(0f,-radius*.8f),1.2.dp.toPx())
                }
            }
        }
        if(today) WeatherNow(Modifier.align(Alignment.CenterEnd).fillMaxWidth(.44f).padding(horizontal=10.dp))
        else Box(Modifier.matchParentSize(),contentAlignment=Alignment.CenterEnd) {
            Box(Modifier.fillMaxWidth(.4f),contentAlignment=Alignment.Center) { WalkGlyph(Color.White,32) }
        }
        Column(Modifier.fillMaxWidth(.56f).padding(start=19.dp,top=17.dp,bottom=17.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                WalkGlyph(Color.White,19)
                Text(" 活动步数",color=Color.White,fontSize=16.sp)
                Mark("后一天",Color.White,16)
            }
            Text(steps?.let { "%,d 步".format(it) } ?: "暂无记录",fontSize=28.sp,fontWeight=FontWeight.Medium,lineHeight=40.sp,color=Color.White)
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                if(active) Box(Modifier.size(7.dp).background(Color(0xff8bffcf),CircleShape))
                Text(summary,color=Color.White.copy(.95f),fontSize=13.sp)
            }
        }
    }
}

@Composable
internal fun MiItem(label:String,icon:String,detail:String,color:Color?=blue,click:()->Unit) {
    SuperArrow(title=label,summary=detail.takeIf { it.isNotEmpty() },
        leftAction={
            if(color==null) Box(Modifier.padding(end=13.dp).size(24.dp),contentAlignment=Alignment.Center) {
                Mark(icon,MaterialTheme.colorScheme.onSurface,21)
            } else Box(Modifier.padding(end=12.dp).size(34.dp).background(color,CircleShape),contentAlignment=Alignment.Center) {
                Mark(icon,Color.White,19)
            }
        },onClick=click)
}

@Composable
internal fun MiAppearance(toggle:()->Unit) {
    MiGroup {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            StyleHeading()
            StylePreviews(true,toggle)
            MiText("深色模式",style=MiuixTheme.textStyles.title4)
            TabRow(listOf("跟随系统","浅色","深色"),Appearance.current,onTabSelected=SetAppearance.current)
        }
    }
}
@Composable
internal fun MiGroup(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    Card(modifier=modifier.fillMaxWidth().clip(continuousShape(16.dp)),cornerRadius=0.dp,content=content)
}


@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun EntryPanel(dismiss:()->Unit,locked:Boolean=false,keepTopGap:Boolean=false,content:@Composable ()->Unit) {
    val density=androidx.compose.ui.platform.LocalDensity.current
    // Use a stable window measurement; reserve status bar, sheet handle, and top breathing room.
    val configuration=androidx.compose.ui.platform.LocalConfiguration.current
    val windowHeight=remember { configuration.screenHeightDp.dp }
    val statusBar=with(density) { androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(this).toDp() }
    val sheetMaxHeight=if(keepTopGap)
        (windowHeight-statusBar-24.dp-24.dp-16.dp).coerceAtLeast(120.dp)
    else androidx.compose.ui.unit.Dp.Infinity
    if(LocalMi.current) {
        val show=remember { mutableStateOf(true) }
        top.yukonga.miuix.kmp.extra.SuperBottomSheet(show=show,allowDismiss=!locked,onDismissRequest={ if(!locked) dismiss() }) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                Box(Modifier.fillMaxWidth().heightIn(max=sheetMaxHeight)) { content() }
            }
        }
    } else {
        val hold by rememberUpdatedState(locked)
        val state=androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded=true,
            confirmValueChange={ !(hold && it==androidx.compose.material3.SheetValue.Hidden) })
        androidx.compose.material3.ModalBottomSheet(onDismissRequest={ if(!locked) dismiss() },sheetState=state,shape=continuousShape(28.dp,28.dp,0.dp,0.dp),
            containerColor=MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxWidth().heightIn(max=sheetMaxHeight)) { content() }
        }
    }
}

@Composable
internal fun MiCaptureActions(enabled:Boolean=true,retry:Boolean=false,open:(String)->Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf("camera","voice").forEach { route ->
            val camera=route=="camera"
            val tone=if(camera) Color(0xff337eff) else Color(0xff10af8a)
            top.yukonga.miuix.kmp.basic.Button(onClick={open(route)},enabled=enabled,
                modifier=Modifier.weight(1f).fillMaxHeight(),insideMargin=PaddingValues(horizontal=6.dp,vertical=14.dp)) {
                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(38.dp).background(tone,CircleShape),contentAlignment=Alignment.Center) {
                        Mark(if(camera) "拍照" else "录音",Color.White,22)
                    }
                    MiText(if(camera) "拍照识别" else if(retry) "重新录音" else "语音速记",
                        style=MiuixTheme.textStyles.body1.copy(fontWeight=FontWeight.Medium,fontSize=16.sp))
                }
            }
        }
    }
}


