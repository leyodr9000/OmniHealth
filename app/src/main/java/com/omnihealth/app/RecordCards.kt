package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.saveable.rememberSaveable
import com.omnihealth.app.data.TrainingSession
import com.omnihealth.app.domain.formatTrainingDuration
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import com.omnihealth.app.data.MealEntity

@Composable
internal fun RecordMenu(edit:(()->Unit)?,deleteLabel:String="删除",delete:(()->Unit)?) {
    val visible=remember { mutableStateOf(false) }
    var show by visible
    var confirm by remember { mutableStateOf(false) }
    val c=MaterialTheme.colorScheme
    if(LocalMi.current) Box {
        top.yukonga.miuix.kmp.basic.IconButton(onClick={show=true},modifier=Modifier.size(46.dp)
            .semantics { contentDescription="更多记录操作" }) {
            Canvas(Modifier.size(22.dp)) {
                repeat(3) { drawCircle(c.onSurfaceVariant,1.65.dp.toPx(),Offset(center.x+(it-1)*6.dp.toPx(),center.y)) }
            }
        }
        top.yukonga.miuix.kmp.basic.ListPopup(show=visible,enableWindowDim=true,onDismissRequest={show=false}) {
            Column(Modifier.width(176.dp).padding(vertical=5.dp)) {
                if(edit!=null) MiMenuAction("编辑","编辑",c.onSurface) { show=false;edit() }
                if(delete!=null) MiMenuAction(deleteLabel,"删除",c.error) { show=false;confirm=true }
            }
        }
    } else Box {
        IconButton(onClick={show=true},modifier=Modifier.semantics { contentDescription="更多记录操作" }) {
            Canvas(Modifier.size(32.dp).background(c.onSurface.copy(.055f),CircleShape)) {
                repeat(3) { drawCircle(c.onSurfaceVariant,1.7.dp.toPx(),Offset(center.x+(it-1)*6.dp.toPx(),center.y)) }
            }
        }
        DropdownMenu(expanded=show,onDismissRequest={show=false},shape=continuousShape(18.dp),
            containerColor=c.surface) {
            if(edit!=null) DropdownMenuItem(leadingIcon={Mark("编辑",c.onSurface,20)},text={Text("编辑")},onClick={show=false;edit()})
            if(delete!=null) DropdownMenuItem(leadingIcon={Mark("删除",c.error,20)},text={Text(deleteLabel,color=c.error)},onClick={show=false;confirm=true})
        }
    }
    if(confirm && delete!=null) FormAlert(onDismissRequest={confirm=false},title={Text("确认$deleteLabel？")},
        text={Text(if(deleteLabel=="删除本地副本") "仅移除这条本地副本，保留 Health Connect 中的原始记录。" else "将删除这条记录，删除后可通过提示撤销。")},
        confirmButton={FormLink(onClick={confirm=false;delete.invoke()}) {Text(deleteLabel,color=if(LocalMi.current) Color.White else c.error)}},
        dismissButton={FormLink(onClick={confirm=false}) {Text("取消")}})
}

@Composable
private fun MiMenuAction(label:String,icon:String,ink:Color,click:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=click).heightIn(min=48.dp).padding(horizontal=16.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Mark(icon,ink,19)
        top.yukonga.miuix.kmp.basic.Text(label,color=ink)
    }
}

@Composable
internal fun TimelineRail(time:String,tone:Color,caption:String,content:@Composable ()->Unit) {
    val c=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Column(Modifier.width(54.dp),horizontalAlignment=Alignment.CenterHorizontally) {
            Text(time,fontSize=14.sp,fontWeight=Bold,color=c.onSurface,
                style=MaterialTheme.typography.labelLarge.copy(fontFeatureSettings="tnum"),modifier=Modifier.padding(top=10.dp),maxLines=1)
            Text(caption,color=c.onSurfaceVariant,fontSize=11.sp,maxLines=1)
            Spacer(Modifier.height(7.dp))
            Box(Modifier.size(14.dp).background(tone.copy(.20f),CircleShape),contentAlignment=Alignment.Center) {
                Box(Modifier.size(8.dp).background(tone,CircleShape))
            }
            Box(Modifier.width(2.dp).weight(1f).background(c.onSurface.copy(.09f)))
        }
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
internal fun TimelineRecord(time:String,icon:String,title:String,detail:String,edit:(()->Unit)?,
    deleteLabel:String="删除",training:TrainingSession?=null,delete:(()->Unit)?) {
    val c=MaterialTheme.colorScheme
    val mi=LocalMi.current
    val tone=when(icon) {
        "饮水" -> Color(0xff348cf4)
        "体重" -> Color(0xff16af89)
        "心率" -> Color(0xffef5271)
        "睡眠" -> Color(0xff9472e7)
        "运动","步数" -> sportColor(training?.title ?: "步行")
        else -> Color(0xffed9932)
    }
    val complete=training?.endedAtEpochMillis!=null
    var expanded by rememberSaveable(training?.id) { mutableStateOf(false) }
    val duration=if(LocalReduceMotion.current) 0 else 210
    TimelineRail(time,tone,if(icon=="步数") "运动" else icon) {
        Surface(Modifier.fillMaxWidth(),color=if(mi) c.surface else c.surfaceContainerHigh,
            shape=continuousShape(if(mi) 18.dp else 22.dp)) {
            Column {
                Row(Modifier.fillMaxWidth().then(if(complete) Modifier.clickable(
                    onClickLabel=if(expanded) "收起训练详情" else "查看训练详情") { expanded=!expanded } else Modifier)
                    .padding(start=13.dp,end=5.dp,top=12.dp,bottom=12.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(if(mi) tone else tone.copy(.14f),
                        if(mi) CircleShape else continuousShape(13.dp)),contentAlignment=Alignment.Center) {
                        val ink=if(mi) Color.White else tone
                        when {
                            training!=null -> SportMark(training.title,ink,22)
                            icon=="步数" -> WalkGlyph(ink,22)
                            mi || icon=="心情" -> Mark(icon,ink,21)
                            else -> Artwork(icon,Modifier.size(32.dp))
                        }
                    }
                    Column(Modifier.weight(1f).padding(horizontal=10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text(title,fontWeight=Bold,fontSize=16.sp,lineHeight=22.sp,color=c.onSurface)
                        val sub=detail.removePrefix("$icon\n")
                        if(sub!=icon && sub.isNotBlank()) Text(sub,fontSize=13.sp,lineHeight=18.sp,color=c.onSurfaceVariant)
                    }
                    if(complete) Box(Modifier.graphicsLayer { rotationZ=if(expanded) -90f else 90f }) {
                        Mark("后一天",c.onSurfaceVariant,15)
                    }
                    if(edit!=null || delete!=null) RecordMenu(edit,deleteLabel,delete)
                }
                if(training!=null && complete) AnimatedVisibility(expanded,
                    enter=expandVertically(tween(duration))+fadeIn(tween(duration)),
                    exit=shrinkVertically(tween(duration))+fadeOut(tween(duration))) {
                    val elapsed=(requireNotNull(training.endedAtEpochMillis)-training.startedAtEpochMillis).coerceAtLeast(0)
                    Column(Modifier.padding(start=15.dp,end=15.dp,bottom=14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                        HorizontalDivider(color=c.onSurface.copy(.08f))
                        Text(clockRange(training),fontWeight=Bold,fontSize=14.sp)
                        Text("暂停 ${formatTrainingDuration(training.totalPausedMillis/1000)}  ·  总用时 ${formatTrainingDuration(elapsed/1000)}",
                            fontSize=13.sp,color=c.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MealEnergyLink(meal:MealEntity,edit:()->Unit,modifier:Modifier=Modifier) {
    val c=MaterialTheme.colorScheme
    val guess=if(meal.caloriesKcal==null) rememberEnergy(meal.title) else null
    val label=when {
        meal.caloriesKcal!=null -> when(meal.note) {
            LOCAL_ENERGY -> "离线约 ${meal.caloriesKcal} 千卡"
            AI_ENERGY -> "AI 约 ${meal.caloriesKcal} 千卡"
            else -> "${meal.caloriesKcal} 千卡"
        }
        guess!=null -> "离线约 ${guess.kcal} 千卡 · 待确认"
        else -> "估算热量"
    }
    Row(modifier.heightIn(min=44.dp).clip(continuousShape(16.dp)).clickable(onClick=edit),
        verticalAlignment=Alignment.CenterVertically) {
        Row(Modifier.background(mealTone(meal.mealType).copy(.13f),continuousShape(15.dp))
            .padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically) {
            if(LocalMi.current) Mark("热量",mealTone(meal.mealType),15)
            if(LocalMi.current) Spacer(Modifier.width(5.dp))
            Text(label,fontSize=13.sp,color=c.onSurface,fontWeight=Bold,modifier=Modifier.weight(1f,fill=false))
            Mark("后一天",c.onSurfaceVariant,14)
        }
    }
}
