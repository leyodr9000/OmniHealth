package com.omnihealth.app

import android.content.res.Configuration
import top.yukonga.miuix.kmp.basic.TabRow as MiTabs
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import com.omnihealth.app.domain.*
import com.omnihealth.app.data.*
import java.time.LocalDate

internal val Appearance = compositionLocalOf { 0 }
internal val SetAppearance = compositionLocalOf<(Int) -> Unit> { {} }

@Composable
internal fun DisplayMode(content: @Composable () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("ui_settings",0)
    var mode by remember { mutableIntStateOf(prefs.getInt("appearance",0)) }
    val config = LocalConfiguration.current
    val themed = remember(config,mode) {
        Configuration(config).apply {
            if(mode != 0) uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if(mode == 2) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
    }
    val journal=remember { JournalSession() }
    CompositionLocalProvider(LocalJournalSession provides journal, LocalConfiguration provides themed, Appearance provides mode,
        SetAppearance provides { mode = it; prefs.edit().putInt("appearance",it).apply() },content = content)
}

@Composable
private fun Segments(labels: List<String>, selected: Int, choose: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
        labels.forEachIndexed { i, label ->
            val active = selected == i
            val bg by animateColorAsState(if(active) c.primary else c.onSurface.copy(.065f))
            val radius by animateDpAsState(if(active) 26.dp else 7.dp,label="segment-corner")
            val start=if(i==0) 26.dp else radius
            val end=if(i==labels.lastIndex) 26.dp else radius
            Box(Modifier.weight(1f).clip(continuousShape(start,end,end,start)).background(bg)
                .selectable(active,role = Role.Tab) { choose(i) }.heightIn(min = 48.dp),
                contentAlignment = Alignment.Center) {
                Text(label,fontWeight = if(active) Bold else null,fontSize = 14.sp,
                    color = if(active) c.onPrimary else c.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun AppearanceCard(mi: Boolean, toggle: () -> Unit) {
    Surface(shape=continuousShape(26.dp),color=MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            StyleHeading()
            StylePreviews(mi,toggle)
            Text("深色模式",fontWeight=Bold)
            Segments(listOf("跟随系统","浅色","深色"),Appearance.current,SetAppearance.current)
        }
    }
}

@Composable
internal fun Workout(
    today: Boolean, summary: TrainingSummary, sport: String, select: (String) -> Unit,
    active: TrainingSession?, seconds: Long, ready: Boolean, pending: Boolean,
    start: () -> Unit, pause: () -> Unit, finish: () -> Unit
) {
    val mint = Color(0xffc8fa88)
    val reduceMotion = LocalReduceMotion.current
    var expand by rememberSaveable { mutableStateOf(false) }
    val paused = active?.pausedAtEpochMillis != null
    var focus by rememberSaveable { mutableStateOf(false) }
    var requestEnd by rememberSaveable { mutableStateOf(false) }
    var cardBounds by remember { mutableStateOf<Rect?>(null) }
    val cardPosition = Modifier.onGloballyPositioned { coordinates ->
        val position = coordinates.positionOnScreen()
        cardBounds = Rect(position, Size(coordinates.size.width.toFloat(), coordinates.size.height.toFloat()))
    }
    if(active != null && focus) FocusTimer(active.title,seconds,paused,pending,requestEnd,cardBounds,{focus=false;requestEnd=false},pause,{finish();focus=false;requestEnd=false})
    LaunchedEffect(today, active) { if (!today || active != null) expand = false }
    val currentToday by rememberUpdatedState(today)
    val currentActive by rememberUpdatedState(active)
    val currentReady by rememberUpdatedState(ready)
    val currentPending by rememberUpdatedState(pending)
    val startEnabled = remember { mutableStateOf(ready && !pending) }
    SideEffect { if (today) startEnabled.value = ready && !pending }
    val sports = listOf("步行", "跑步", "骑行", "力量", "瑜伽")
    @Composable fun DateArea(mi: Boolean) {
        val slotHeight = if (mi) 64.dp else 48.dp
        AnimatedContent(
            targetState = today,
            modifier = Modifier.fillMaxWidth().heightIn(min = slotHeight),
            transitionSpec = {
                (if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                else (fadeIn(tween(155, delayMillis=85)) + slideInVertically(tween(155, delayMillis=85)) { if (targetState) it / 6 else -it / 6 }) togetherWith
                    (fadeOut(tween(120)) + slideOutVertically(tween(120)) { if (targetState) -it / 6 else it / 6 })) using null
            }, label = "workout-date-actions"
        ) { showingToday ->
            Box(Modifier.fillMaxWidth().heightIn(min = slotHeight), contentAlignment=Alignment.CenterStart) {
                if (showingToday) {
                    if (mi) top.yukonga.miuix.kmp.basic.TextButton(
                        colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary(),
                        text = "开始训练", enabled = startEnabled.value,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { if (currentToday && currentActive == null && currentReady && !currentPending) { expand = false; focus = true; start() } }
                    ) else Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Row(Modifier.clip(CircleShape).background(Color.White.copy(.13f))
                            .clickable { if (currentToday && currentActive == null) expand = !expand }
                            .padding(horizontal=15.dp,vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                            Text(sport,color=Color.White,fontWeight=Bold)
                            Mark("后一天",Color.White,16)
                        }
                        Spacer(Modifier.weight(1f))
                        Button(onClick = { if (currentToday && currentActive == null && currentReady && !currentPending) { expand = false; focus = true; start() } },
                            enabled=startEnabled.value,colors=ButtonDefaults.buttonColors(mint,Color(0xff103d32))) {
                            Text("开始训练",fontWeight=Bold)
                        }
                    }
                } else {
                    Text("已完成 ${summary.completedCount} 次   ·   ${formatTrainingDuration(summary.durationSeconds)}",
                        color = if (mi) MaterialTheme.colorScheme.onSurfaceVariant else Color.White)
                }
            }
        }
    }
    @Composable fun SportChoices(mi: Boolean) {
        AnimatedVisibility(
            visible=expand && today && active == null,
            enter=fadeIn(tween(if (reduceMotion) 0 else 150)) + expandVertically(
                expandFrom=Alignment.Top, animationSpec=tween(if (reduceMotion) 0 else 220)),
            exit=fadeOut(tween(if (reduceMotion) 0 else 120)) + shrinkVertically(
                shrinkTowards=Alignment.Top, animationSpec=tween(if (reduceMotion) 0 else 180))
        ) {
            if (mi) MiTabs(sports,sports.indexOf(sport).coerceAtLeast(0),modifier=Modifier.padding(horizontal=12.dp),
                onTabSelected={ if (currentToday && currentActive == null) select(sports[it]); expand=false })
            else Row(Modifier.fillMaxWidth().padding(bottom=14.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
                sports.forEach { name ->
                    Text(name,modifier=Modifier.clip(CircleShape).selectable(name == sport) {
                        if (currentToday && currentActive == null) select(name)
                        expand=false
                    }.padding(12.dp),color=if(name == sport) mint else Color.White,fontWeight=Bold)
                }
            }
        }
    }
    if(LocalMi.current) {
        MiGroup(modifier=cardPosition) {
            if (active != null) {
                Row(Modifier.fillMaxWidth().clickable { focus=true }.padding(horizontal=16.dp,vertical=12.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(34.dp).background(sportColor(active.title),CircleShape),contentAlignment=Alignment.Center) {
                        SportMark(active.title,Color.White,19)
                    }
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text(active.title,fontSize=17.sp)
                        RollingTimer(seconds,20.sp,MaterialTheme.colorScheme.onSurface)
                    }
                    if(paused) Text("已暂停",color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=13.sp)
                    Mark("后一天",MaterialTheme.colorScheme.onSurfaceVariant,16)
                }
                top.yukonga.miuix.kmp.basic.TextButton(
                    colors=top.yukonga.miuix.kmp.basic.ButtonDefaults.textButtonColorsPrimary(),
                    text="全屏计时",onClick={ focus=true },
                    modifier=Modifier.padding(horizontal=16.dp,vertical=10.dp).fillMaxWidth())
            } else {
                Row(Modifier.fillMaxWidth().height(76.dp)
                    .then(if (today) Modifier.clickable {
                        if (currentToday && currentActive == null) expand = !expand
                    } else Modifier)
                    .padding(horizontal=16.dp), verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(34.dp).background(sportColor(sport),CircleShape),contentAlignment=Alignment.Center) {
                        SportMark(sport,Color.White,19)
                    }
                    Column(Modifier.padding(start=12.dp).weight(1f)) {
                        Text("运动计时",fontSize=18.sp)
                        AnimatedContent(targetState=today, transitionSpec={
                            (if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                            else fadeIn(tween(150)) togetherWith fadeOut(tween(150))) using null
                        }, label="workout-header-detail") { isToday ->
                            Text(if (isToday) sport else "当日概览",
                                color=MaterialTheme.colorScheme.onSurfaceVariant,fontSize=14.sp)
                        }
                    }
                    val arrowAlpha by animateFloatAsState(if (today) 1f else 0f,
                        animationSpec=tween(if (reduceMotion) 0 else 150),label="workout-header-arrow")
                    Box(Modifier.graphicsLayer { alpha=arrowAlpha }) {
                        Mark("后一天",MaterialTheme.colorScheme.onSurfaceVariant,16)
                    }
                }
                SportChoices(mi=true)
                Box(Modifier.padding(horizontal=16.dp)) { DateArea(mi=true) }

            }
        }
        return
    }
    val motionAllowed = decorativeMotionAllowed()
    val moving = active != null && !paused && !focus && motionAllowed
    val phase = remember { Animatable(0f) }
    LaunchedEffect(moving) {
        if(moving) phase.animateTo(360f,infiniteRepeatable(tween(8000,easing = LinearEasing)))
    }
    Column(cardPosition.fillMaxWidth().clip(continuousShape(26.dp)).background(
        Brush.horizontalGradient(listOf(Color(0xff123c35),Color(0xff146756))))
    ) {
        Box(Modifier.fillMaxWidth()) {
            Canvas(Modifier.matchParentSize()) {
                val r = size.width*.26f
                val center = Offset(size.width*.90f,size.height*.73f)
                rotate(-34f,center) {
                    for(i in 0..5) {
                        val radius = r*(.45f+i*.124f)
                        drawRoundRect(mint.copy(.11f+i*.036f),center-Offset(radius*1.65f,radius),
                            Size(radius*3.3f,radius*2),CornerRadius(radius),style = Stroke(1.5.dp.toPx()))
                    }
                    val a = Math.toRadians(phase.value.toDouble()+205)
                    if(moving) drawCircle(mint,.038f*r,center+Offset((r*.7f*kotlin.math.cos(a)).toFloat(),(r*.7f*kotlin.math.sin(a)).toFloat()))
                }
            }
            Column(Modifier.padding(horizontal = 18.dp,vertical = 14.dp),verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SportMark(active?.title ?: sport,mint)
                    Text("  "+(active?.title ?: "运动计时"),color = Color.White,fontWeight = Bold,fontSize = 18.sp,modifier = Modifier.weight(1f))
                    if(active != null) TextButton(onClick={ focus=true }) { Text("全屏计时",color=mint,fontWeight=Bold) }
                    else if(today && summary.completedCount > 0) Text(
                        "${summary.completedCount} 次 · ${formatTrainingDuration(summary.durationSeconds)}",
                        color=Color.White.copy(alpha=.8f),fontSize=12.sp,maxLines=1)
                }
                if(active != null) {
                    if(paused) Text("已暂停",color=mint,fontSize=14.sp)
                    RollingTimer(seconds,if(seconds<36000) 40.sp else 34.sp,Color.White)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = pause,enabled = !pending,colors = ButtonDefaults.buttonColors(mint,Color(0xff103d32))) { Text(if(paused) "继续训练" else "暂停训练") }
                        Button(onClick = { requestEnd=true; focus=true },enabled = !pending,colors = ButtonDefaults.buttonColors(Color.White,Color(0xff103d32))) { Text("结束训练") }
                    }
                } else DateArea(mi=false)
            }
        }
        SportChoices(mi=false)
    }
}

@Composable
internal fun Insights(days: List<MealTrendDay>, water: HydrationDao, sleep: SleepDao, weight: WeightDao,
    demo: Boolean, onDemoChange: (Boolean) -> Unit, previewAnchor: LocalDate, add:(Int)->Unit) {
    val journal=LocalJournalSession.current
    val metric=journal.metric
    val end = days.last().date
    var selected by remember(end, days.size, demo) { mutableIntStateOf(days.lastIndex) }
    val selectedIndex = selected.coerceIn(days.indices)
    val first = days.first().date.toString()
    val last = end.toString()
    val names = listOf("饮食","饮水","睡眠","体重")
    val unit = listOf("餐","mL","分钟","kg")[metric]
    val c = MaterialTheme.colorScheme
    val reduceMotion = LocalReduceMotion.current
    val tint by animateColorAsState(trendColors[metric],
        animationSpec=if (reduceMotion) snap() else tween(220), label="trend-tint")
    val measured: List<Double?> = if(demo) emptyList() else when(metric) {
        0 -> days.map { it.mealCount.takeIf { n -> n > 0 }?.toDouble() }
        1 -> {
            val entries by remember(end) { water.week(first,last) }.collectAsState(emptyList())
            days.map { day -> entries.filter { it.localDate == day.date.toString() }.takeIf { it.isNotEmpty() }?.sumOf { it.volumeMl.toDouble() } }
        }
        2 -> {
            val entries by remember(end) { sleep.week(first,last) }.collectAsState(emptyList())
            days.map { day -> entries.filter { it.sleepDate == day.date.toString() }.takeIf { it.isNotEmpty() }?.sumOf { it.durationMinutes.toDouble() } }
        }
        else -> {
            val entries by remember(end) { weight.week(first,last) }.collectAsState(emptyList())
            days.map { day -> summarizeWeight(entries.filter { it.localDate == day.date.toString() }).latestKg }
        }
    }
    val previewValues = remember(demo, metric, end, previewAnchor) {
        if (demo) PreviewRecords.values(metric, end, previewAnchor) else emptyList()
    }
    val values: List<Double?> = if (!demo) measured else days.indices.map { previewValues.getOrNull(it) }
    val chartEntrance = remember(metric, end, demo, previewAnchor) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(metric, end, demo, previewAnchor, reduceMotion) {
        if (reduceMotion) chartEntrance.snapTo(1f)
        else { chartEntrance.snapTo(0f); chartEntrance.animateTo(1f, tween(420, easing=FastOutSlowInEasing)) }
    }
    var dragging by remember { mutableStateOf(false) }
    var dragPosition by remember { mutableFloatStateOf(0f) }
    val cursor by animateFloatAsState(
        targetValue=if (dragging) dragPosition else selectedIndex.toFloat(),
        animationSpec=if (dragging || reduceMotion) snap() else tween(180, easing=FastOutSlowInEasing),
        label="trend-cursor"
    )
    val plotHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp - (if(LocalMi.current) 690 else 679)).coerceIn(86,168).dp
    val known = values.filterNotNull()
    val top = known.maxOrNull() ?: 1.0
    val bottom = if(metric == 3) (known.minOrNull() ?: 0.0)-.5 else 0.0
    val range = (top-bottom+if(metric == 3) .5 else 0.0).coerceAtLeast(.1)
    val day = days[selectedIndex]
    fun display(v: Double?) = when {
        v == null -> "—"
        metric == 3 -> String.format(java.util.Locale.ROOT, "%.1f", v)
        else -> v.toLong().toString()
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            MetricPicker(names,metric) { journal.metric=it }
            if(known.isEmpty() && !demo) {
                Column(Modifier.fillMaxWidth().clip(continuousShape(if(LocalMi.current) 16.dp else 26.dp))
                    .background(Brush.verticalGradient(listOf(tint.copy(.17f),tint.copy(.04f)))).padding(16.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.fillMaxWidth().height(126.dp).drawBehind {
                        val center = this.center
                        drawCircle(tint.copy(.10f),size.height*.48f,center)
                        drawCircle(tint.copy(.13f),size.height*.38f,center)
                        for(side in listOf(-1,1)) {
                            val x = center.x + side*size.width*.32f
                            val y = center.y + side*size.height*.17f
                            drawCircle(tint.copy(.50f),4.dp.toPx(),Offset(x,y))
                            val star = Offset(x-side*12.dp.toPx(),size.height-y)
                            val length = 6.dp.toPx()
                            for(axis in listOf(Offset(length,0f),Offset(0f,length)))
                                drawLine(tint,star-axis,star+axis,2.6.dp.toPx(),StrokeCap.Round)
                        }
                    },contentAlignment=Alignment.Center) {
                        Crossfade(metric,animationSpec=tween(if(reduceMotion) 0 else 200),label="empty-metric") {
                            Artwork(names[it],Modifier.size(88.dp))
                        }
                    }
                    Text("近 7 天暂无${names[metric]}记录",fontWeight=Bold,fontSize=18.sp)
                    FormButton(onClick={add(metric)},modifier=Modifier.heightIn(min=48.dp)) {
                        Mark("+",LocalContentColor.current,18)
                        Text("  ${end.monthValue}月${end.dayOfMonth}日 · 记${names[metric]}",fontWeight=Bold)
                    }
                }
                FormLink(onClick={onDemoChange(true)},modifier=Modifier.fillMaxWidth()) {
                    Mark("趋势",c.primary,19)
                    Text("  查看示例",fontWeight=Bold)
                }
                return@Panel
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Mark("时间线",c.onSurfaceVariant,17)
                Text("  ${day.date.monthValue}月${day.date.dayOfMonth}日",fontWeight=Bold)
                if(demo) Text("只读",Modifier.padding(start=8.dp).background(c.primary.copy(.10f),CircleShape)
                    .padding(horizontal=8.dp,vertical=3.dp),color=c.primary,fontSize=12.sp)
                Spacer(Modifier.weight(1f))
                FormLink(onClick={onDemoChange(!demo)}) {
                    Text(if(demo) "退出示例" else "查看示例",fontWeight=Bold)
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                AnimatedContent(display(values[selectedIndex]) to unit,transitionSpec={
                    if(reduceMotion || dragging) EnterTransition.None togetherWith ExitTransition.None
                    else (fadeIn(tween(115,45))+slideInVertically(tween(160)) {it/6}) togetherWith
                        (fadeOut(tween(85))+slideOutVertically(tween(100)) {-it/6})
                },label="trend-reading") { (reading,suffix) ->
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(reading,fontSize = 35.sp,fontWeight = Bold,lineHeight = 42.sp)
                        Text("  $suffix",color = c.onSurfaceVariant,modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                val previous = values.getOrNull(selectedIndex-1)
                val current = values[selectedIndex]
                if(previous!=null && current!=null) {
                    val delta = current-previous
                    val amount = display(kotlin.math.abs(delta))
                    Row(Modifier.background(tint.copy(.13f),CircleShape).padding(horizontal=10.dp,vertical=6.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Text("比前一天",fontSize=12.sp,color=c.onSurfaceVariant)
                        Text(when {
                            amount=="0" || amount=="0.0" -> " 持平"
                            delta>0 -> " ↗ $amount $unit"
                            else -> " ↘ $amount $unit"
                        },fontWeight=Bold,fontSize=13.sp)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().drawBehind {
                val cell = size.width / days.size
                drawRoundRect(tint.copy(.14f), Offset(cell * cursor, 0f), Size(cell, size.height), CornerRadius(18.dp.toPx()))
            }.pointerInput(end, days.size) {
                fun pick(x: Float) {
                    if(size.width > 0) {
                        dragPosition = (x * days.size / size.width - .5f).coerceIn(0f, days.lastIndex.toFloat())
                        selected = (dragPosition + .5f).toInt().coerceIn(days.indices)
                    }
                }
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; pick(it.x) },
                    onDragEnd = { dragging = false }, onDragCancel = { dragging = false }
                ) { change,_ -> pick(change.position.x) }
            }) {
                Row(Modifier.fillMaxWidth()) {
                    days.forEachIndexed { i, d ->
                        val active = i == selectedIndex
                        val v = values[i]
                        Column(Modifier.weight(1f).clip(continuousShape(18.dp))
                            .selectable(active) { selected = i }.semantics { contentDescription = "${d.date} ${display(v)} $unit" }
                            .padding(vertical = 10.dp),horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.height(plotHeight).width(17.dp), contentAlignment = Alignment.BottomCenter) {
                                if(metric != 3) {
                                    val fraction by animateFloatAsState(((v ?: 0.0)/range).toFloat().coerceIn(0f,1f),
                                        animationSpec=if (reduceMotion) snap() else tween(300), label="trend-bar")
                                    Box(Modifier.fillMaxSize().clip(CircleShape).background(c.onSurface.copy(.055f)))
                                    Box(Modifier.fillMaxWidth().fillMaxHeight((fraction * chartEntrance.value).coerceIn(0f,1f)).clip(CircleShape).background(Brush.verticalGradient(listOf(tint,tint.copy(.58f)))))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("${d.date.dayOfMonth}日",fontSize = 12.sp,fontWeight = if(active) Bold else null)
                        }
                    }
                }
                if(metric == 3) Canvas(Modifier.fillMaxWidth().padding(top = 10.dp).height(plotHeight)) {
                    repeat(5) {
                        val y = it*size.height/4
                        drawLine(c.onSurface.copy(.09f),Offset(0f,y),Offset(size.width,y),1.dp.toPx())
                    }
                    fun position(i: Int,v: Double) = Offset((i+.5f)*size.width/days.size,size.height*(1-((v-bottom)/range).toFloat()*chartEntrance.value))
                    values.forEachIndexed { i,v ->
                        if(v != null && i > 0) values[i-1]?.let { previous ->
                            val p = position(i,v)
                            val left = position(i-1,previous)
                            val baseY = size.height
                            val fill = Path().apply {
                                moveTo(left.x,left.y)
                                lineTo(p.x,p.y)
                                lineTo(p.x,baseY)
                                lineTo(left.x,baseY)
                                close()
                            }
                            drawPath(fill,Brush.verticalGradient(listOf(tint.copy(.26f),Color.Transparent)))
                        }
                    }
                    values.forEachIndexed { i,v ->
                        if(v != null) {
                            val p = position(i,v)
                            values.getOrNull(i-1)?.let { drawLine(tint,position(i-1,it),p,3.dp.toPx()) }
                            drawCircle(tint,if(i == selectedIndex) 7.dp.toPx() else 4.dp.toPx(),p)
                        }
                    }
                }
                if(known.isEmpty()) Text("暂无${names[metric]}记录", modifier = Modifier.align(Alignment.Center)
                    .background(c.surface.copy(.95f),CircleShape).padding(horizontal = 16.dp,vertical = 8.dp),color = c.onSurfaceVariant,fontSize = 14.sp)
            }
            val caption = when {
                values[selectedIndex]==null -> "当天暂无记录"
                metric==0 && demo -> PreviewRecords.meals(day.date, previewAnchor).mapNotNull { it.caloriesKcal }.let {
                    if(it.isEmpty()) "热量未估算" else "${it.size} 条已估算 · 约 ${it.sum()} 千卡"
                }
                metric==0 -> day.caloriesKcal?.let { "${day.mealsWithCalories} 餐已估算 · 约 $it 千卡" } ?: "热量未估算"
                metric==2 -> formatSleepDuration(values[selectedIndex]!!.toLong())+" · 按入睡日"
                metric==3 -> "当日最后一次称重"
                else -> "当日饮水总量"
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Mark(names[metric],tint,18)
                Text("  $caption",color=c.onSurfaceVariant,fontSize=13.sp)
            }
        }
        if(known.isNotEmpty() || demo)
            TrendWeek(values,unit,metric==3,tint,demo,days.first().date,end) { chartEntrance.value }
        TrendAdvice(names[metric],unit,values,demo)
    }
}

private val trendColors=listOf(Color(0xfff08b31),Color(0xff358bee),Color(0xff9270e7),Color(0xff16af89))

@Composable
private fun MetricPicker(names:List<String>,selected:Int,select:(Int)->Unit) {
    val mi=LocalMi.current
    val c=MaterialTheme.colorScheme
    val reduce=LocalReduceMotion.current
    Row(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        names.forEachIndexed { index,name ->
            val active=index==selected
            val tone=trendColors[index]
            val amount by animateFloatAsState(if(active) 1f else 0f,if(reduce) snap() else tween(210),label="metric-select")
            val shape=continuousShape(if(mi) 15.dp else 22.dp)
            val source=remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            Column(Modifier.weight(1f).motionPress(source,MotionTokens.buttonTapScale)
                .clip(shape).background(tone.copy(if(mi) .12f*amount else .065f+.14f*amount))
                .then(if(!mi) Modifier.border(1.5.dp,tone.copy(.82f*amount),shape) else Modifier)
                .selectable(active,interactionSource=source,indication=LocalIndication.current,role=Role.Tab) { select(index) }
                .padding(vertical=7.dp),horizontalAlignment=Alignment.CenterHorizontally,
                verticalArrangement=Arrangement.spacedBy(3.dp)) {
                Box(Modifier.size(34.dp).graphicsLayer { scaleX=.91f+.09f*amount; scaleY=scaleX },
                    contentAlignment=Alignment.Center) {
                    if(mi) Box(Modifier.fillMaxSize().background(tone.copy(.15f+.85f*amount),CircleShape),contentAlignment=Alignment.Center) {
                        Mark(name,if(active) Color.White else tone,21)
                    } else Artwork(name,Modifier.fillMaxSize())
                }
                Text(name,fontSize=14.sp,fontWeight=if(active) Bold else null,color=if(active) c.onSurface else c.onSurfaceVariant)
            }
        }
    }
}


