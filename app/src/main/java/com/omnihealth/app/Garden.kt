package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import com.omnihealth.app.domain.*
import java.time.LocalDate

@Composable
internal fun GardenTheme(mi: Boolean, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val accent = if (mi) 0xff315ecc else 0xff00785e
    val colors = if (dark) darkColorScheme(
        background = Color(0xff101816), surface = Color(0xff1d2926),
        primary = Color(if (mi) 0xffaacbff else 0xff80e2bd), onPrimary = Color(0xff08271f),
        onSurface = Color(0xffeffaf6), onSurfaceVariant = Color(0xffb3c3bd),
        surfaceContainerHigh = Color(0xff20302c), primaryContainer = Color(0xff25423a)
    ) else lightColorScheme(
        background = Color(if (mi) 0xfff3f5fa else 0xfff3f6f5),
        surface = Color.White, surfaceContainerHigh = Color.White, primary = Color(accent),
        onSurface = Color(0xff162e29), onSurfaceVariant = Color(0xff61726e),
        primaryContainer = Color(if (mi) 0xffe5edff else 0xffdaf5ea)
    )
    CompositionLocalProvider(LocalMi provides mi, LocalReduceMotion provides rememberSystemReduceMotion().value) {
        MaterialTheme(colorScheme = if(mi) colors.copy(
            background=if(dark) Color.Black else Color(0xfff6f6f6),
            surface=if(dark) Color(0xff1e1e1e) else Color.White,
            onSurface=if(dark) Color.White else Color(0xff141414),
            onBackground=if(dark) Color.White else Color(0xff141414),
            onSurfaceVariant=if(dark) Color(0xffbdbdbd) else Color(0xff686868)
        ) else colors, shapes=healthShapes, content = content)
    }
}

private val glyphs = mapOf(
    "编辑" to "M4 16L16 4Q17 3 18 4L20 6Q21 7 20 8L8 20L3 21Z M14 6L18 10",
    "删除" to "M3 6H21 M9 6V3H15V6 M6 6L7 21H17L18 6 M10 10V17 M14 10V17",
    "备份" to "M3 4H21V9H3Z M5 9V21H19V9 M10 13H14",
    "拍照" to "M3 8Q3 6 5 6H8L10 3H14L16 6H19Q21 6 21 8V18Q21 20 19 20H5Q3 20 3 18Z M8 13a4 4 0 1 0 8 0a4 4 0 1 0 -8 0",
    "录音" to "M9 5a3 3 0 1 1 6 0V11a3 3 0 1 1 -6 0Z M5 10V11a7 7 0 0 0 14 0V10 M12 18V22 M9 22H15",
    "今天" to "M3 10L12 3L21 10V19Q21 21 19 21H5Q3 21 3 19Z M9 16H15",
    "时间线" to "M5 5H20V21H5Q3 21 3 19V7Q3 5 5 5 M8 3V7 M16 3V7 M8 12H16 M8 16H13",
    "趋势" to "M4 20V14 M12 20V10 M20 20V5 M3 9L11 4L15 5",
    "设置" to "M4 6H10 M14 6H20 M4 12H6 M10 12H20 M4 18H14 M18 18H20 M10 6a2 2 0 1 0 4 0a2 2 0 1 0 -4 0 M6 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0 M14 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0",
    "饮食" to "M2 11H22Q21 19 12 19Q3 19 2 11 M8 21H16 M8 8L16 2 M13 8L21 4",
    "晚餐" to "M3 13H21Q20 20 12 20Q4 20 3 13 M6 13C7 7 17 7 18 13 M8 5C7 3 9 2 8 1 M12 5C11 3 13 2 12 1 M16 5C15 3 17 2 16 1",
    "热量" to "M12 22C7 22 4 18 5 13C6 9 10 6 12 2C14 6 19 9 19 14C19 19 16 22 12 22Z M12 18C10 18 9 16 10 14C11 12 13 11 13 9C16 12 16 14 15 16C15 17 14 18 12 18Z",
    "饮水" to "M12 2C9 6 5 10 5 14a7 7 0 1 0 14 0C19 10 15 6 12 2Z M9 14Q9 16 11 17",
    "睡眠" to "M20 15A9 9 0 0 1 9 3A9 9 0 1 0 20 15Z M17 3V9 M14 6H20",
    "体重" to "M7 3H17Q21 3 21 7V17Q21 21 17 21H7Q3 21 3 17V7Q3 3 7 3 M7 9Q12 5 17 9 M12 12L14 9",
    "心率" to "M12 21C-7 9 6 -1 12 7C18 -1 31 9 12 21Z M6 12H9L11 10L13 15L15 12H18",
    "心情" to "M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0 M9 10v.5 M15 10v.5 M8 14Q12 19 16 14",
    "前一天" to "M14 6L8 12L14 18", "后一天" to "M10 6L16 12L10 18",
    "+" to "M5 12H19 M12 5V19",
    "步数" to "M13 5a2 2 0 1 0 4 0a2 2 0 1 0 -4 0 M5 12L8 8L13 9L16 13H20 M13 9L10 15L15 17L16 22 M9 17L7 20H3"
)

@Composable
internal fun Mark(name: String, ink: Color, sizeDp: Int = 22) {
    val shape = remember(name) { PathParser().parsePathString(glyphs.getValue(name)).toPath() }
    Canvas(Modifier.size(sizeDp.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            drawPath(shape, ink, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** Staggered sole prints stay legible at toolbar sizes. */
@Composable
internal fun WalkGlyph(ink: Color, sizeDp: Int = 24) {
    val mi=LocalMi.current
    val sole=remember(mi) {
        PathParser().parsePathString(if(mi)
            "M-3 1C-3.8 -2 -3.8 -7 0 -7 C3.6 -7 4 -3.5 2.8 -1 L1.9 1Z M-2.8 3H2V4.5Q2 7 -.4 7Q-2.8 7 -2.8 4.5Z"
        else "M-3.6 1C-5 -4 -3.8 -7.7 .2 -7.7C4.4 -7.7 4.7 -3 3.1 -.5L2.3 1Z M-3.2 3H2.5V4.5Q2.5 7.6 -.4 7.6Q-3.2 7.6 -3.2 4.5Z").toPath()
    }
    Canvas(Modifier.size(sizeDp.dp)) {
        scale(size.width/24f,pivot=Offset.Zero) {
            translate(6.6f,15f) { rotate(-12f,Offset.Zero) { drawPath(sole,ink) } }
            translate(17.4f,9f) { rotate(12f,Offset.Zero) { scale(-1f,1f,Offset.Zero) { drawPath(sole,ink) } } }
        }
    }
}

@Composable
internal fun Dock(current: HomeDestination, change: (HomeDestination) -> Unit) {
    val tabs = HomeDestination.entries
    val colors = MaterialTheme.colorScheme
    // A single capsule follows the route, including interrupted transitions and system Back.
    val position by animateFloatAsState(
        (if(current.ordinal>=2) current.ordinal+1 else current.ordinal).toFloat(), tween(180, easing = FastOutSlowInEasing), label = "dock-position"
    )
    Surface(color=colors.surface) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom=12.dp).selectableGroup().drawBehind {
                val cell = size.width / (tabs.size+1)
                val centerX = cell * (position + .5f)
                val x = if (layoutDirection == LayoutDirection.Rtl) size.width - centerX else centerX
                val w = minOf(cell, 60.dp.toPx())
                drawRoundRect(
                    colors.primaryContainer, Offset(x - w / 2, 7.dp.toPx()),
                    Size(w, 32.dp.toPx()), CornerRadius(16.dp.toPx())
                )
            }
        ) {
            tabs.forEach { tab ->
                if(tab.ordinal==2) DockHub(false,Modifier.weight(1f))
                val active = current == tab
                val source = remember(tab) { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                val focused by source.collectIsFocusedAsState()
                val scale by animateFloatAsState(
                    if (pressed) .88f else 1f, tween(if (pressed) 65 else 125), label = "dock-press"
                )
                val ink by animateColorAsState(
                    if (active || pressed) colors.primary else colors.onSurfaceVariant,
                    tween(100), label = "dock-ink"
                )
                Column(
                    Modifier.weight(1f).selectable(
                        selected = active, role = Role.Tab, interactionSource = source, indication = null,
                        onClick = { if (!active) change(tab) }
                    ).padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Keep the whole tab tappable, but draw the ripple only around its icon.
                    Box(
                        Modifier.size(60.dp, 32.dp).clip(CircleShape)
                            .then(if (focused) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier)
                            .indication(source, ripple(bounded = false, radius = 34.dp, color = colors.primary)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) {
                            Mark(tab.label, ink)
                        }
                    }
                    Text(tab.label, color = ink, fontSize = 12.sp, lineHeight = 19.sp,
                        fontWeight = if (active) Bold else null)
                }
            }
        }
    }
}

@Composable
internal fun DayHeader(title: String, date: LocalDate, change: (LocalDate) -> Unit, week: Boolean) {
    val today = LocalDate.now()
    val c = MaterialTheme.colorScheme
    val stacked=androidx.compose.ui.platform.LocalDensity.current.fontScale>1.16f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<(if(title.length>=3) 356 else 330)
    val swipeState = rememberDateSwipeState()
    val picker: @Composable ()->Unit = {
        Row(Modifier.background(c.surface, CircleShape), verticalAlignment = Alignment.CenterVertically) {
            listOf(-1L,0L,1L).forEach { n ->
                val desc = when(n) { -1L -> "前一天"; 0L -> "回到今天"; else -> "后一天" }
                val source = datePressSource()
                Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clip(CircleShape)
                    .motionPress(source)
                    .clickable(interactionSource = source, indication = ripple(bounded = false)) { change(if(n == 0L) today else date.plusDays(n)) }
                    .semantics { contentDescription = desc }, contentAlignment = Alignment.Center) {
                    if(n == 0L) DatePreview(date,swipeState) { shown -> Text("${shown.monthValue}月${shown.dayOfMonth}日", color = c.primary, fontWeight = Bold, fontSize = 14.sp) }
                    else Mark(desc,c.onSurface,18)
                }
            }
        }
    }
    if(stacked) Column(Modifier.fillMaxWidth().dateSwipe(date, change, swipeState), verticalArrangement=Arrangement.spacedBy(8.dp)) { MdTitle(title);picker() }
    else Row(Modifier.fillMaxWidth().dateSwipe(date, change, swipeState),verticalAlignment=Alignment.CenterVertically) {
        MdTitle(title,Modifier.weight(1f));picker()
    }
    if (week) {
        Spacer(Modifier.height(12.dp))
        WeekSelector(date,change,swipeState,false)
    }
}

@Composable
internal fun WeekSelector(date:LocalDate,change:(LocalDate)->Unit,state:DateSwipeState,mi:Boolean) {
    val colors=MaterialTheme.colorScheme
    val reduced=LocalReduceMotion.current
    val today=LocalDate.now()
    val shown=state.preview ?: date
    val monday=shown.minusDays(shown.dayOfWeek.value-1L)
    val pointer=state.weekday
    val target=if(pointer>=0f) pointer else shown.dayOfWeek.value-1f
    val position=key(monday) {
        val animated by animateFloatAsState(target,
            if(reduced || state.preview!=null) snap() else spring(dampingRatio=.92f,stiffness=620f),
            label="week-highlight")
        if(pointer>=0f) pointer else animated
    }
    val accent=if(mi) Color(if(isSystemInDarkTheme()) 0xff83b7ff else 0xff0966ef) else colors.primary
    val shape=continuousShape(if(mi) 18.dp else 30.dp)
    Row(Modifier.fillMaxWidth().background(colors.surface,shape).padding(4.dp)
        .dateSwipe(date,change,state,weekStrip=true).selectableGroup().drawBehind {
            val cell=size.width/7f
            val left=if(layoutDirection==LayoutDirection.Rtl) size.width-cell*(position+1) else cell*position
            val gap=1.dp.toPx()
            val radius=if(mi) 14.dp.toPx() else size.height/2
            drawRoundRect(if(mi) accent.copy(.14f) else accent, Offset(left+gap,0f),
                Size((cell-2*gap).coerceAtLeast(0f),size.height), CornerRadius(radius))
        }) {
        repeat(7) { i ->
            val day=monday.plusDays(i.toLong())
            val selected=day==shown
            val highlighted=i==(position+.5f).toInt()
            val ink=when {
                highlighted && mi -> accent
                highlighted -> colors.onPrimary
                day==today -> accent
                else -> colors.onSurface
            }
            val source=datePressSource()
            Column(Modifier.weight(1f).padding(horizontal=1.dp).clip(shape)
                .motionPress(source)
                .selectable(selected,interactionSource=source,indication=null) { if(day!=date) change(day) }
                .semantics { contentDescription="${day.monthValue}月${day.dayOfMonth}日" }
                .padding(vertical=if(mi) 4.dp else 6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text("一二三四五六日"[i].toString(),color=ink.copy(alpha=.8f),fontSize=12.sp,lineHeight=18.sp)
                val number:@Composable (LocalDate)->Unit={ value ->
                    Text(value.dayOfMonth.toString(),color=ink,fontSize=17.sp,fontWeight=if(mi && !selected) androidx.compose.ui.text.font.FontWeight.Medium else Bold)
                }
                if(state.preview!=null) number(day) else DateMotion(day,number)
            }
        }
    }
}

@Composable
internal fun Hills(modifier: Modifier, showSun:Boolean=true) {
    val night = isSystemInDarkTheme()
    val scenery = remember { mutableMapOf<String,Path>() }
    val reveal = remember { Animatable(0f) }
    val motionAllowed = decorativeMotionAllowed()
    LaunchedEffect(motionAllowed) {
        if (motionAllowed) reveal.animateTo(1f,tween(800)) else reveal.snapTo(1f)
    }
    Canvas(modifier.background(Brush.linearGradient(if(night) listOf(Color(0xff122943),Color(0xff416897)) else listOf(Color(0xffe3f9ed), Color(0xff99e0df))))) {
        scale(size.width / 360f, size.height / 166f, pivot = Offset.Zero) {
            fun fill(hex: Long, d: String) = drawPath(scenery.getOrPut(d) { PathParser().parsePathString(d).toPath() },if(night) lerp(Color(hex),Color(0xff092841),.63f) else Color(hex))
            if(showSun) {
                val sun = Offset(275f,44f+13f*(1-reveal.value))
                drawCircle(Color.White.copy(.27f),33f,sun)
                drawCircle(if(night) Color(0xfffbf2ca) else Color(0xffffdc83),24f,sun)
                if(night) {
                    drawCircle(Color(0xff375b85),21f,sun+Offset(9f,-6f))
                    repeat(22) { drawCircle(Color.White.copy(.72f),1.1f,Offset(135f+it*47%215,6f+it*17%50)) }
                }
            } else if(night) {
                repeat(18) { drawCircle(Color.White.copy(.6f),1.1f,Offset(135f+it*47%215,6f+it*17%50)) }
            }
            fill(0xfff7fff6,"M170 49Q175 42 185 43C190 30 206 30 210 41Q223 41 227 49Z M304 30Q309 25 315 25Q324 12 334 25Q344 25 347 30Z")
            fill(0xff91d5bd,"M84 150Q139 111 181 98T244 72Q268 59 300 84L360 92V166H84Z")
            fill(0xff56b9a3,"M130 166Q184 108 240 103C292 98 319 49 360 56V166Z")
            fill(0xffb1de86,"M0 144Q109 125 195 117T360 96V166H0Z")
            fill(0xff70c38e,"M45 166C180 158 239 112 360 125V166Z")
            fill(0xfffff3c9,"M150 166C162 144 302 142 237 128Q193 119 277 109Q217 120 253 124C345 142 205 146 197 166Z")
            fill(0xff239579,"M243 166Q288 130 360 128V166Z")
            fun tree(x: Float,y: Float,h: Float, color: Long) {
                drawOval(Color(color),Offset(x-h*.22f,y-h),Size(h*.44f,h*.86f))
                drawLine(Color(0xff166652),Offset(x,y-h*.6f),Offset(x,y),2f)
                drawLine(Color(0xff166652),Offset(x,y-h*.32f),Offset(x+h*.12f,y-h*.48f),1.5f)
            }
            tree(170f,129f,32f,0xff4eae78)
            tree(187f,135f,53f,0xff21826b)
            tree(310f,119f,40f,0xff319369)
            tree(335f,135f,75f,0xff127562)
            repeat(17) { i ->
                drawCircle(if (i%2==0) Color.White else Color(0xffffdc83),1.7f,Offset(275f+i*5f,161f-(i*7%12)))
            }
        }
    }
}

@Composable
internal fun WalkCard(steps: Long?, source: String, today:Boolean, open: () -> Unit) {
    val ink = if(isSystemInDarkTheme()) Color.White else Color(0xff104938)
    val interaction = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxWidth().clip(continuousShape(28.dp))
        .motionPress(interaction, MotionTokens.cardTapScale)
        .clickable(interactionSource = interaction, indication = ripple(), onClick = open)) {
        Hills(Modifier.matchParentSize(),showSun=!today)
        if(today) WeatherNow(Modifier.align(Alignment.TopEnd).padding(top=13.dp,end=13.dp).fillMaxWidth(.41f))
        val inset=if(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp>=800) 29.dp else 16.dp
        Column(Modifier.fillMaxWidth(.59f).padding(start=18.dp,top=inset,bottom=inset),verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WalkGlyph(ink)
                Text(" 活动步数",color = ink,fontWeight = Bold)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(steps?.let { "%,d".format(it) } ?: "暂无记录",fontSize = if(steps == null) 23.sp else if(steps>=100000) 30.sp else 38.sp,lineHeight = 48.sp,fontWeight = Bold,color = ink)
                if(steps != null) Text(" 步",color = ink,modifier = Modifier.padding(bottom = 6.dp))
            }
            Row(Modifier.background(if(isSystemInDarkTheme()) Color.Black.copy(.4f) else Color.White.copy(.86f),CircleShape).padding(horizontal = 12.dp,vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(source, fontSize = 13.sp,lineHeight = 19.sp, color = ink,fontWeight = Bold)
                Mark("后一天",ink,15)
            }
        }
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(),shape = continuousShape(24.dp)) {
        Column(Modifier.padding(18.dp),verticalArrangement = Arrangement.spacedBy(9.dp),content = content)
    }
}

@Composable
internal fun Fold(title: String, open: Boolean, toggle: () -> Unit) {
    if(LocalMi.current) {
        val angle by animateFloatAsState(if(open) -90f else 90f, tween(if(LocalReduceMotion.current) 0 else 210),label="settings-chevron")
        MiGroup {
            Row(Modifier.fillMaxWidth().clickable(onClick=toggle).padding(horizontal=16.dp,vertical=17.dp),verticalAlignment=Alignment.CenterVertically) {
                val icon=when {
                    title.startsWith("健康同步") -> "心率"
                    title.startsWith("自定义") -> "今天"
                    else -> "备份"
                }
                Box(Modifier.size(24.dp),contentAlignment=Alignment.Center) {
                    Mark(icon,MaterialTheme.colorScheme.onSurface,21)
                }
                Spacer(Modifier.width(11.dp))
                top.yukonga.miuix.kmp.basic.Text(title,modifier=Modifier.weight(1f),style=top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body1)
                Box(Modifier.graphicsLayer { rotationZ=angle }) { Mark("后一天",MaterialTheme.colorScheme.onSurfaceVariant,17) }
            }
        }
        return
    }
    MdSetting(title,open,toggle)
}

@Composable
internal fun MealType(type: String, change: (String) -> Unit) {
    if(LocalMi.current) {
        val options=CaptureDraft.meals
        top.yukonga.miuix.kmp.basic.TabRow(options,options.indexOf(type).coerceAtLeast(0),onTabSelected={ change(options[it]) })
        return
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("早餐","午餐","晚餐","加餐").forEach { name ->
            val active = type == name
            val c = MaterialTheme.colorScheme
            Box(Modifier.weight(1f).clip(CircleShape).background(if(active) c.primaryContainer else c.background)
                .selectable(active) { change(name) }.heightIn(min = 44.dp),contentAlignment = Alignment.Center) {
                Text(name,color = if(active) c.primary else c.onSurfaceVariant,fontSize = 14.sp,fontWeight = Bold)
            }
        }
    }
}

@Composable
internal fun Breakfast(modifier: Modifier) {
    Canvas(modifier.background(Brush.linearGradient(listOf(Color(0xffffefd6), Color(0xffffd8ae))))) {
        scale(size.width / 320f,size.height / 144f,pivot = Offset.Zero) {
            fun disc(x: Float,y: Float,r: Float,color: Long) = drawCircle(Color(color),r,Offset(x,y))
            fun shape(color: Long,d: String) = drawPath(PathParser().parsePathString(d).toPath(),Color(color))
            for(i in 0..16) drawLine(Color.White.copy(.3f),Offset(i*24f,0f),Offset(i*24f,144f),1f)
            for(i in 0..6) drawLine(Color.White.copy(.3f),Offset(0f,i*24f),Offset(320f,i*24f),1f)
            disc(161f,77f,66f,0xffedb880)
            disc(158f,71f,66f,0xfffffdf6)
            disc(158f,71f,55f,0xfff7e8d2)
            rotate(-17f,Offset(155f,71f)) {
                drawRoundRect(Color(0xffbf6a34),Offset(119f,36f),Size(76f,80f),CornerRadius(15f))
                drawRoundRect(Color(0xfff6b252),Offset(123f,39f),Size(68f,71f),CornerRadius(12f))
                shape(0xfffdfbf0,"M130 69C129 43 158 42 172 54C199 62 189 93 170 92C152 111 124 92 130 69Z")
                disc(157f,73f,17f,0xffffad20)
                disc(152f,67f,4f,0xffffda75)
            }
            disc(194f,44f,12f,0xffef573e)
            disc(204f,63f,9f,0xffff7351)
            shape(0xff51a86c,"M121 93Q87 91 106 62Q127 69 121 93 M122 94Q112 64 138 69Q143 88 122 94 M122 94Q143 86 144 105Q119 115 122 94")
            disc(270f,68f,12f,0xfffffaf1)
            disc(270f,68f,7f,0xffffd8ae)
            disc(243f,70f,26f,0xffdfb188)
            disc(243f,67f,26f,0xfffffcf5)
            disc(243f,67f,20f,0xff965336)
            disc(243f,67f,17f,0xffb6764b)
            shape(0xffffecd1,"M243 63C234 54 223 67 243 77C263 67 252 54 243 63")
            rotate(12f,Offset(62f,72f)) {
                drawOval(Color(0xff309182),Offset(47f,24f),Size(30f,40f))
                drawLine(Color(0xff309182),Offset(62f,56f),Offset(62f,115f),9f,StrokeCap.Round)
            }
        }
    }
}

