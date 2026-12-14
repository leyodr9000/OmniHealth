package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.omnihealth.app.data.*
import com.omnihealth.app.domain.*
import java.time.*
import java.util.Locale
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JournalSheet(name:String, editing:Boolean, accent:Color, valid:Boolean, dismiss:()->Unit,
    save:()->Unit, content:@Composable ColumnScope.()->Unit) {
    val c = MaterialTheme.colorScheme
    EntryPanel(dismiss) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal=if(LocalMi.current) 2.dp else 20.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                val mi=LocalMi.current
                val iconInk=if(mi) c.primary else if(isSystemInDarkTheme()) lerp(accent,Color.White,.45f) else accent
                if(mi) {
                    Mark(name,iconInk,24)
                    Spacer(Modifier.width(10.dp))
                    top.yukonga.miuix.kmp.basic.Text((if(editing) "编辑" else "记录")+name,
                        style=top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.title4,
                        modifier=Modifier.weight(1f))
                } else {
                    Box(Modifier.size(38.dp).background(accent.copy(.12f),CircleShape),contentAlignment=Alignment.Center) {
                        Mark(name,iconInk)
                    }
                    Text("  "+(if(editing) "编辑" else "记录")+name,fontWeight=Bold,fontSize=21.sp,modifier=Modifier.weight(1f))
                }
                FormLink(onClick=dismiss) { Text("取消",color=c.onSurfaceVariant) }
            }
            Column(Modifier.weight(1f,false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=14.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(14.dp),content=content)
            FormButton(onClick=save,enabled=valid,modifier=Modifier.fillMaxWidth().padding(bottom=14.dp).heightIn(min=54.dp),
                colors=ButtonDefaults.buttonColors(accent,Color.White)) {
                Text("保存",fontWeight=Bold,fontSize=17.sp)
            }
        }
    }
}

@Composable
internal fun NumberSheet(heart:Boolean, initial:String?, dismiss:()->Unit, save:(Double)->Unit) {
    val name=if(heart) "心率" else "体重"
    val unit=if(heart) "次/分" else "kg"
    val limit=if(heart) 20..250 else 10..5000
    val scale=if(heart) 1 else 10
    val accent=if(heart) Color(0xffc3355b) else Color(0xff007963)
    val c=MaterialTheme.colorScheme
    val ink=if(isSystemInDarkTheme()) lerp(accent,Color.White,.5f) else accent
    var raw by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    var typing by rememberSaveable { mutableStateOf(false) }
    val reading=if(heart) raw.toIntOrNull()?.toDouble() else raw.replace(',','.').toDoubleOrNull()
    val valid=reading!=null && reading*scale in limit.first.toDouble()..limit.last.toDouble()
    val tick = if(valid) (reading!!*scale).roundToInt() else if(heart) 75 else 600
    fun label(t:Int)=if(heart) "$t" else "%.1f".format(Locale.ROOT,t/10.0)
    val current by rememberUpdatedState(tick)
    fun choose(t:Int) { raw=label(t.coerceIn(limit)) }
    JournalSheet(name,initial!=null,accent,valid,dismiss,{ if(valid) save(reading!!) }) {
        if(typing) {
            FormField(raw,{ raw=it },modifier=Modifier.fillMaxWidth(),singleLine=true,
                label="$name（$unit）",isError=raw.isNotBlank()&&!valid,
                keyboardOptions=KeyboardOptions(keyboardType=if(heart) KeyboardType.Number else KeyboardType.Decimal),
                supportingText={ Text(if(heart) "20–250 次/分" else "1–500 kg") })
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                listOf(-1,1).forEach { direction ->
                    if(direction==1) Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        Text(if(valid) raw else "—",fontSize=38.sp,fontWeight=Bold,color=ink,
                            style=MaterialTheme.typography.displaySmall.copy(fontFeatureSettings="tnum"))
                        Text(unit,color=c.onSurfaceVariant,fontSize=14.sp)
                    }
                    if(LocalMi.current) {
                        FormLink(onClick={choose(tick+direction)},modifier=Modifier.sizeIn(minWidth=48.dp,minHeight=48.dp)
                            .semantics { contentDescription=if(direction<0) "减小" else "增大" }) {
                            Text(if(direction<0) "−" else "+",color=ink,fontSize=25.sp)
                        }
                    } else Box(Modifier.size(50.dp).clip(CircleShape).background(ink.copy(.1f))
                        .clickable { choose(tick+direction) }.semantics { contentDescription=if(direction<0) "减小" else "增大" },
                        contentAlignment=Alignment.Center) { Text(if(direction<0) "−" else "+",color=ink,fontSize=26.sp) }
                }
            }
            val gap=10.dp
            Box(Modifier.fillMaxWidth().height(116.dp).clip(continuousShape(22.dp)).background(ink.copy(.065f))
                .semantics { contentDescription="${name}刻度尺"; stateDescription=if(valid) "$raw $unit" else "尚未选择" }
                .pointerInput(heart) {
                    var carry=0f
                    detectHorizontalDragGestures(onDragStart={ carry=0f }) { change,dx ->
                        change.consume()
                        carry-=dx/gap.toPx()
                        val steps=carry.toInt()
                        if(steps!=0) { choose(current+steps); carry-=steps }
                    }
                }) {
                Canvas(Modifier.matchParentSize()) {
                    val spacing=gap.toPx()
                    val half=(size.width/spacing/2).toInt()
                    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        textSize=12.sp.toPx(); color=c.onSurfaceVariant.toArgb();textAlign=android.graphics.Paint.Align.CENTER
                    }
                    for(i in -half..half) {
                        val n=tick+i
                        if(n !in limit) continue
                        val x=center.x+i*spacing
                        val major=n%10==0
                        drawLine(if(i==0) ink else c.onSurfaceVariant.copy(if(major) .75f else .35f),
                            Offset(x,24.dp.toPx()),Offset(x,(if(i==0) 73 else if(major) 64 else if(n%5==0) 53 else 42).dp.toPx()),
                            (if(i==0) 4 else 2).dp.toPx(),StrokeCap.Round)
                        if(major) drawContext.canvas.nativeCanvas.drawText((n/scale).toString(),x,94.dp.toPx(),paint)
                    }
                    drawCircle(ink,4.dp.toPx(),Offset(center.x,12.dp.toPx()))
                }
            }
            Text(if(heart) "滑动选择手动测得的心率，每格 1 次/分" else "左右滑动刻度尺，每格 0.1 kg",color=c.onSurfaceVariant,fontSize=13.sp)
        }
        FormLink(onClick={ typing=!typing }) { Text(if(typing) "返回刻度尺" else "直接输入数值",color=ink) }
    }
}

@Composable
private fun Face(level:Int, modifier:Modifier) {
    val color by animateColorAsState(listOf(Color(0xff9ab8ed),Color(0xffc6b5f3),Color(0xffffd87b),Color(0xffffb673),Color(0xffffcb51))[level-1])
    val smile by animateFloatAsState((level-3)/2f,spring(stiffness=180f))
    Canvas(modifier) {
        val r=size.minDimension/2
        val ink=Color(0xff473123)
        drawCircle(Brush.radialGradient(listOf(lerp(color,Color.White,.3f),color),Offset(r*.7f,r*.3f),r*1.5f))
        listOf(-1,1).forEach { side ->
            val x=r*(1+.36f*side)
            drawOval(Color(0xffed706b).copy(.4f),Offset(x-.16f*r,1.06f*r),Size(.32f*r,.15f*r))
            if(smile>.6f) drawArc(ink,195f,150f,false,Offset(x-.12f*r,.75f*r),Size(.24f*r,.26f*r),style=Stroke(.065f*r,cap=StrokeCap.Round))
            else drawOval(ink,Offset(x-.054f*r,.73f*r),Size(.108f*r,.21f*r))
        }
        val mouth=Path().apply {
            moveTo(.77f*r,r*(1.28f-.12f*smile))
            quadraticTo(r,r*(1.28f+.32f*smile),1.23f*r,r*(1.28f-.12f*smile))
        }
        drawPath(mouth,ink,style=Stroke(.068f*r,cap=StrokeCap.Round))
    }
}

@Composable
internal fun FeelingSheet(initial:MoodEntry?,dismiss:()->Unit,save:(Int,String)->Unit) {
    var level by rememberSaveable { mutableIntStateOf(initial?.moodLevel ?: 3) }
    var note by rememberSaveable { mutableStateOf(initial?.note.orEmpty()) }
    val c=MaterialTheme.colorScheme
    JournalSheet("心情",initial!=null,Color(0xffa95321),note.length<=500,dismiss,{ save(level,note) }) {
        Box(Modifier.fillMaxWidth().clip(continuousShape(24.dp)).background(Color(0xfff6a954).copy(.1f)).padding(18.dp),
            contentAlignment=Alignment.Center) {
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Face(level,Modifier.size(104.dp))
                Spacer(Modifier.height(10.dp))
                Text(moodLabels.getValue(level),fontSize=20.sp,fontWeight=Bold)
            }
        }
        Row(Modifier.fillMaxWidth()) {
            (1..5).forEach { i ->
                val selected=level==i
                val s by animateDpAsState(if(selected) 42.dp else 32.dp)
                Column(Modifier.weight(1f).clip(continuousShape(18.dp))
                    .background(if(selected) Color(0xffffba55).copy(.23f) else Color.Transparent)
                    .selectable(selected) { level=i }.padding(vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                    Box(Modifier.height(48.dp),contentAlignment=Alignment.Center) { Face(i,Modifier.size(s)) }
                    Text(moodLabels.getValue(i),fontSize=12.sp,color=if(selected) c.onSurface else c.onSurfaceVariant)
                }
            }
        }
        FormField(note,{ note=it.take(501) },modifier=Modifier.fillMaxWidth(),maxLines=4,
            shape=continuousShape(18.dp),label="想记下什么？（可选）",isError=note.length>500,
            supportingText={ Text("${note.length} / 500") })
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun MaterialSleepPicker(day:LocalDate,time:LocalTime,dateMode:Boolean,onDismiss:()->Unit,
    onTime:(LocalTime)->Unit,onDate:(LocalDate)->Unit) {
    if(!dateMode) {
        val state=rememberTimePickerState(initialHour=time.hour,initialMinute=time.minute,is24Hour=true)
        AlertDialog(onDismissRequest=onDismiss,
            title={Text("选择时间")},
            text={TimePicker(state=state)},
            confirmButton={TextButton(onClick={onTime(LocalTime.of(state.hour,state.minute))}) { Text("确定") }},
            dismissButton={TextButton(onClick=onDismiss) { Text("取消") }})
    }
    else {
        val state=rememberDatePickerState(initialSelectedDateMillis=day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(onDismissRequest=onDismiss,
            confirmButton={TextButton(onClick={
                state.selectedDateMillis?.let { millis ->
                    onDate(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
                }
                onDismiss()
            }) { Text("确定") }},
            dismissButton={TextButton(onClick=onDismiss) { Text("取消") }}) {
            DatePicker(state=state)
        }
    }
}

@Composable
internal fun RestSheet(initial:SleepEntry?,date:LocalDate,zone:ZoneId,dismiss:()->Unit,
    save:(LocalDate,LocalTime,LocalDate,LocalTime)->Unit) {
    val localZone=initial?.let { ZoneId.of(it.timeZoneId) } ?: zone
    val start=initial?.let { Instant.ofEpochMilli(it.startAtEpochMillis).atZone(localZone) }
    val end=initial?.let { Instant.ofEpochMilli(it.endAtEpochMillis).atZone(localZone) }
    var from by rememberSaveable { mutableStateOf(start?.toLocalDate() ?: date) }
    var to by rememberSaveable { mutableStateOf(end?.toLocalDate() ?: date.plusDays(1)) }
    var bedtime by rememberSaveable { mutableStateOf(start?.toLocalTime()?.withNano(0)?.withSecond(0) ?: LocalTime.of(23,0)) }
    var waking by rememberSaveable { mutableStateOf(end?.toLocalTime()?.withNano(0)?.withSecond(0) ?: LocalTime.of(7,0)) }
    val minutes=runCatching { newSleepEntry(from,bedtime,to,waking,localZone).durationMinutes }.getOrNull()
    val c=MaterialTheme.colorScheme
    val mi=LocalMi.current
    val violet=Color(0xff7253ce)
    val accent=if(mi) c.primary else violet
    JournalSheet("睡眠",initial!=null,accent,minutes!=null,dismiss,{ save(from,bedtime,to,waking) }) {
        val heroShape=continuousShape(if(mi) 20.dp else 26.dp)
        val heroBrush=if(mi) Brush.linearGradient(listOf(
            c.surface, c.surface.copy(alpha=.94f)
        )) else Brush.linearGradient(listOf(Color(0xff24234b),Color(0xff433877)))
        Box(Modifier.fillMaxWidth().clip(heroShape).background(heroBrush)
            .then(if(mi) Modifier.border(1.dp,c.onSurface.copy(.06f),heroShape) else Modifier)
            .padding(vertical=if(mi) 10.dp else 16.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                if(!mi) repeat(30) { i ->
                    val px=(i*37%100)/100f
                    if(px<.22f||px>.78f) drawCircle(Color.White.copy(.5f),(1+i%2).dp.toPx(),Offset(px*size.width,(i*31%100)/100f*size.height))
                }
            }
            val startAngle=bedtime.toSecondOfDay()/240f-90f
            val length by animateFloatAsState((minutes ?: 0L)/4f,tween(400))
            Canvas(Modifier.size(if(mi) 180.dp else 222.dp)) {
                val r=center.x-14.dp.toPx()
                val stroke=Stroke(13.dp.toPx(),cap=StrokeCap.Round)
                drawCircle(if(mi) c.onSurface.copy(.09f) else Color.White.copy(.12f),r,style=stroke)
                repeat(24) { h -> rotate(h*15f) {
                    val tickInk=if(mi) c.onSurfaceVariant else Color.White
                    drawLine(tickInk.copy(alpha=if(h%6==0) .7f else .26f),Offset(center.x,26.dp.toPx()),
                        Offset(center.x,(if(h%6==0) 35 else 30).dp.toPx()),2.dp.toPx(),StrokeCap.Round)
                } }
                if(length>0f) {
                    drawArc(if(mi) accent else Color(0xffbeafff),startAngle,length,false,center-Offset(r,r),Size(r*2,r*2),style=stroke)
                    listOf(startAngle,startAngle+length).forEachIndexed { i,angle ->
                        rotate(angle) { drawCircle(if(mi) accent else if(i==0) Color.White else Color(0xffffdb89),if(mi) 6.dp.toPx() else 8.dp.toPx(),center+Offset(r,0f)) }
                    }
                }
            }
            Column(horizontalAlignment=Alignment.CenterHorizontally) {
                Mark("睡眠",if(mi) accent else Color(0xffe1d9ff),27)
                Text(if(minutes==null) "—" else "%02d:%02d".format(minutes/60,minutes%60),color=if(mi) c.onSurface else Color.White,fontWeight=Bold,fontSize=30.sp,lineHeight=42.sp)
                Text("睡眠时长",fontSize=13.sp,color=if(mi) c.onSurfaceVariant else Color(0xffdcd4ff))
            }
        }
        if(mi) {
            Column(Modifier.fillMaxWidth()) {
                listOf(true,false).forEachIndexed { index, first ->
                    val day=if(first) from else to
                    val t=if(first) bedtime else waking
                    var picker by remember { mutableStateOf<Boolean?>(null) }
                    picker?.let { dateMode ->
                        MiSleepPicker(day,t,dateMode,{picker=null}) { date,time ->
                            if(first) { from=date; bedtime=time } else { to=date; waking=time }
                            picker=null
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if(first) "入睡" else "起床",fontWeight=Bold,color=c.onSurface,
                                style=top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body1)
                            Spacer(Modifier.height(3.dp))
                            FormLink(onClick={picker=true}) { Text(day.toString(),fontSize=13.sp,color=accent) }
                        }
                        Text(t.toString(),Modifier.clickable { picker=false }.padding(horizontal=8.dp, vertical=6.dp),
                            fontWeight=Bold,fontSize=24.sp,color=c.onSurface)
                    }
                    if(index==0) HorizontalDivider(color=c.onSurface.copy(alpha=if(isSystemInDarkTheme()) .16f else .10f))
                }
            }
        } else Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf(true,false).forEach { first ->
                val day=if(first) from else to
                val t=if(first) bedtime else waking
                var picker by remember { mutableStateOf<Boolean?>(null) }
                picker?.let { dateMode ->
                    MaterialSleepPicker(day,t,dateMode,{picker=null},
                        onTime={ time -> if(first) bedtime=time else waking=time; picker=null },
                        onDate={ date -> if(first) from=date else to=date; picker=null })
                }
                val cardShape=continuousShape(20.dp)
                Column(Modifier.weight(1f).clip(cardShape).background(violet.copy(.09f))
                    .padding(top=12.dp),
                    horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(if(first) "入睡" else "起床",fontWeight=Bold,color=c.onSurfaceVariant,
                        style=MaterialTheme.typography.bodyMedium)
                    Box(Modifier.fillMaxWidth().clickable {
                        picker=false
                    }.heightIn(min=48.dp),contentAlignment=Alignment.Center) {
                    Text(t.toString(),fontWeight=Bold,fontSize=26.sp,color=c.onSurface)
                    }
                    FormLink(onClick={picker=true}) { Text(day.toString(),fontSize=13.sp,color=c.primary) }
                }
            }
        }
        Text(if(minutes==null) "请检查日期和时间，时长应在 1 分钟到 24 小时之间" else "点击时间或日期修改  ·  ${localZone.id}",
            color=if(minutes==null) c.error else c.onSurfaceVariant,fontSize=13.sp)
    }
}

@Composable
internal fun ReorderRows(order:List<Int>,change:(List<Int>)->Unit) {
    val c=MaterialTheme.colorScheme
    val latest by rememberUpdatedState(order)
    val update by rememberUpdatedState(change)
    var active by remember { mutableIntStateOf(-1) }
    var dy by remember { mutableFloatStateOf(0f) }
    var delta by remember { mutableIntStateOf(0) }
    val step=64.dp
    val height=with(LocalDensity.current){ step.toPx() }
    val source=order.indexOf(active)
    Column {
        order.forEachIndexed { i,id -> key(id) {
            val shift by animateFloatAsState(when {
                active<0 -> 0f
                i>source && i<=source+delta -> -height
                i<source && i>=source+delta -> height
                else -> 0f
            },tween(150))
            Row(Modifier.fillMaxWidth().height(step).zIndex(if(active==id) 1f else 0f)
                .graphicsLayer { translationY=if(active==id) dy else shift }
                .background(if(active==id) c.primaryContainer else c.surface,continuousShape(16.dp)),
                verticalAlignment=Alignment.CenterVertically) {
                Canvas(Modifier.size(46.dp).semantics { contentDescription="拖动"+homeBlocks[id] }.pointerInput(id,height) {
                    detectVerticalDragGestures(onDragStart={ active=id;dy=0f;delta=0 },
                        onDragCancel={ active=-1;dy=0f;delta=0 },
                        onDragEnd={
                            val idx=latest.indexOf(id)
                            if(delta!=0 && idx>=0) update(latest.toMutableList().apply { add(idx+delta,removeAt(idx)) })
                            active=-1;dy=0f;delta=0
                        }) { event,amount ->
                            event.consume()
                            val idx=latest.indexOf(id)
                            dy=(dy+amount).coerceIn(-idx*height,(latest.lastIndex-idx)*height)
                            delta=(dy/height).roundToInt()
                        }
                }) {
                    repeat(6) { n -> drawCircle(c.onSurfaceVariant,1.8.dp.toPx(),
                        center+Offset((if(n%2==0) -4 else 4).dp.toPx(),((n/2-1)*7).dp.toPx())) }
                }
                Text(homeBlocks[id],fontWeight=Bold,modifier=Modifier.weight(1f),fontSize=15.sp)
                listOf(-1,1).forEach { direction ->
                    FormLink(enabled=i+direction in order.indices,onClick={
                        change(order.toMutableList().apply { add(i+direction,removeAt(i)) })
                    }) { Text(if(direction<0) "上移" else "下移") }
                }
            }
        } }
    }
}


@Composable
internal fun Artwork(name:String,modifier:Modifier,mood:Int?=null) {
    if(name=="心情") {
        Box(modifier,contentAlignment=Alignment.Center) { Face(mood ?: 4,Modifier.fillMaxSize(.78f)) }
        return
    }
    Canvas(modifier) {
        scale(size.width/80f,size.height/80f,pivot=Offset.Zero) {
            fun shape(d:String,vararg colors:Long) {
                val p=androidx.compose.ui.graphics.vector.PathParser().parsePathString(d).toPath()
                if(colors.size==1) drawPath(p,Color(colors.first()))
                else drawPath(p,Brush.linearGradient(colors.map { Color(it) },Offset(18f,8f),Offset(64f,74f)))
            }
            drawOval(Color(0x140b3841),Offset(15f,65f),Size(52f,7f))
            when(name) {
                "饮食" -> {
                    drawOval(Color(0xffca6627),Offset(6f,27f),Size(68f,26f))
                    drawCircle(Color(0xff52b47c),13f,Offset(26f,28f))
                    drawCircle(Color(0xff2c9469),9f,Offset(17f,34f))
                    drawCircle(Color(0xfff35537),10f,Offset(58f,29f))
                    drawCircle(Color(0xffffa27a),3f,Offset(61f,25f))
                    drawCircle(Color(0xfffffaea),17f,Offset(38f,32f))
                    drawCircle(Color(0xffffb51f),10f,Offset(39f,32f))
                    drawCircle(Color(0xffffe48f),3f,Offset(36f,28f))
                    drawRoundRect(Color(0xffb85724),Offset(27f,60f),Size(26f,9f),CornerRadius(3f))
                    shape("M6 39Q40 53 74 39Q68 66 40 66Q13 66 6 39Z",0xffffd576,0xfff2752f)
                    shape("M8 44Q39 58 72 44L70 48Q40 61 10 48Z",0xffffe1a3)
                }
                "饮水" -> {
                    shape("M15 17Q40 10 65 17L59 63Q41 75 21 63Z",0xffb5edff,0xff539be9)
                    shape("M19 32C28 24 44 41 61 31L56 61Q42 70 24 61Z",0xff7eeaff,0xff1479e9)
                    drawOval(Color(0xffe8fcff),Offset(15f,11f),Size(50f,12f))
                    drawOval(Color(0xff95d3f6),Offset(18f,14f),Size(44f,7f))
                    drawCircle(Color(0xffffca4e),13f,Offset(60f,19f))
                    drawCircle(Color(0xffffed96),10f,Offset(60f,19f))
                    repeat(6) { rotate(it*60f,Offset(60f,19f)) { drawLine(Color.White,Offset(60f,19f),Offset(60f,9f),1.3f) } }
                    shape("M22 24L27 25L31 59L27 57Z",0xafffffff)
                    drawCircle(Color.White.copy(.6f),3f,Offset(50f,40f))
                    drawCircle(Color.White.copy(.6f),2f,Offset(44f,47f))
                }
                "睡眠" -> {
                    shape("M44 9C34 34 52 49 72 43C66 73 23 78 12 48C6 27 24 8 44 9Z",0xffc3acff,0xff7053d6)
                    shape("M59 7Q60 18 71 20Q60 21 59 32Q57 21 47 20Q57 18 59 7Z",0xffffc651)
                    shape("M27 41Q28 48 35 49Q28 50 27 57Q26 50 19 49Q26 48 27 41Z",0xfff3eaff)
                }
                "体重" -> {
                    drawRoundRect(Brush.linearGradient(listOf(Color(0xff94ead0),Color(0xff119879)),Offset(13f,10f),Offset(64f,70f)),
                        Offset(10f,10f),Size(60f,58f),CornerRadius(14f))
                    shape("M18 26Q40 8 62 26L53 41Q40 35 27 41Z",0xffe5fff4)
                    drawLine(Color(0xff185e51),Offset(40f,36f),Offset(48f,24f),3f,StrokeCap.Round)
                    drawCircle(Color(0xff185e51),3f,Offset(40f,36f))
                    listOf(23f,57f).forEach { drawRoundRect(Color.White.copy(.32f),Offset(it-6f,48f),Size(12f,12f),CornerRadius(4f)) }
                }
                "心率" -> {
                    shape("M40 69C-28 25 22 -6 40 21C58 -6 108 25 40 69Z",0xffff9b94,0xffeb3167)
                    shape("M15 38H27L32 32L38 45L45 23L52 38H65V42H49L46 34L39 56L31 39L29 42H15Z",0xffffeeee)
                }
            }
        }
    }
}

@Composable
internal fun HealthTile(label:String,accent:Long,value:String?,modifier:Modifier,unit:String="",action:String="",
    caption:String?=null,mood:Int?=null,click:()->Unit) {
    val c=MaterialTheme.colorScheme
    val dark=isSystemInDarkTheme()
    val tone=Color(accent)
    val ink=if(dark) lerp(tone,Color.White,.53f) else lerp(tone,Color.Black,.25f)
    val tint=lerp(c.surface,tone,if(dark) .18f else .115f)
    val large=LocalDensity.current.fontScale>1.2f
    val main=action.isNotBlank()
    val source=remember { MutableInteractionSource() }
    Column(modifier.clip(continuousShape(28.dp)).background(tint)
        .motionPress(source, MotionTokens.cardTapScale)
        .clickable(interactionSource=source, indication=ripple(), onClick=click)
        .padding(15.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(label,fontSize=16.sp,fontWeight=Bold,modifier=Modifier.weight(1f))
            if(!main) Box(Modifier.size(28.dp).background(tone.copy(.15f),CircleShape),contentAlignment=Alignment.Center) { Mark("+",ink,18) }
        }
        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)) {
            Column(Modifier.weight(1f)) {
                Text(value ?: "未记录",fontWeight=if(value!=null) Bold else null,
                    fontSize=when { value==null -> 14.sp; main && value.length<=4 -> 26.sp; else -> 18.sp },
                    lineHeight=when { value==null -> 20.sp; main && value.length<=4 -> 34.sp; else -> 25.sp },
                    color=if(value==null) c.onSurfaceVariant else c.onSurface)
                if(unit.isNotBlank()&&value!=null) Text(unit,color=c.onSurfaceVariant,fontSize=13.sp,lineHeight=17.sp)
            }
            if(!large && (value?.length ?: 0)<=(if(main) 4 else 5)) Artwork(label,Modifier.size(if(main) 64.dp else 52.dp),mood)
        }
        if(caption!=null) Text(caption,fontSize=13.sp,lineHeight=18.sp,color=c.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        if(main) Row(Modifier.fillMaxWidth().background(c.surface.copy(.76f),CircleShape).padding(vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            Mark("+",ink,17)
            Spacer(Modifier.width(4.dp))
            Text(action,fontSize=14.sp,lineHeight=21.sp,fontWeight=Bold,color=ink)
        }
    }
}
