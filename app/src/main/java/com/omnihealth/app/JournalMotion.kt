package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import com.omnihealth.app.data.MealEntity

@Composable
internal fun JournalHeader(records:List<MealEntity>, demo:Boolean, toggle:()->Unit) {
    val mi=LocalMi.current
    val c=MaterialTheme.colorScheme
    val dark=isSystemInDarkTheme()
    val accent=if(mi) (if(dark) Color(0xff94beff) else Color(0xff145dd1)) else c.primary
    val kcal=records.mapNotNull { it.caloriesKcal }
    val empty=records.isEmpty()
    Surface(color=if(mi) c.surface else c.primaryContainer,
        shape=continuousShape(if(mi) 20.dp else 28.dp),modifier=Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal=16.dp,vertical=8.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Mark("饮食",accent,21)
                Spacer(Modifier.width(9.dp))
                Text(if(demo) "示例数据 · 只读" else "餐食记录",color=accent,
                    fontWeight=Bold,fontSize=15.sp,modifier=Modifier.weight(1f))
                FormLink(onClick=toggle) { Text(if(demo) "退出示例" else "查看示例",fontSize=14.sp,color=accent) }
            }
            if(!empty || demo) {
                Column(Modifier.padding(bottom=9.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    val line=when {
                        empty -> "这天没有示例餐食"
                        kcal.isEmpty() -> "${records.size} 条记录"
                        else -> "${records.size} 条记录   ·   约 ${kcal.sumOf { it.toLong() }} 千卡"
                    }
                    if(LocalReduceMotion.current) Text(line,color=c.onSurface,fontSize=20.sp,fontWeight=Bold)
                    else AnimatedContent(line,transitionSpec={
                        (fadeIn(tween(150,65))+slideInVertically(tween(200)) {it/4}) togetherWith
                            (fadeOut(tween(90))+slideOutVertically(tween(120)) {-it/4})
                    },label="journal-summary") { Text(it,color=c.onSurface,fontSize=20.sp,fontWeight=Bold) }
                    if(kcal.any { it>0 }) MealBreakdown(records)
                    if(kcal.size<records.size || empty) Text(
                        if(empty) "可切换日期查看近 14 天的示例" else "有 ${records.size-kcal.size} 条未估算热量，未计入合计",
                        color=c.onSurfaceVariant,fontSize=13.sp,lineHeight=18.sp)
                }
            }
        }
    }
}

@Composable
internal fun SettingsSection(title:String,open:Boolean,toggle:()->Unit,content:@Composable ColumnScope.()->Unit) {
    val reduced=LocalReduceMotion.current
    val mi=LocalMi.current
    Column {
        Fold(title,open,toggle)
        AnimatedVisibility(open,
            enter=if(reduced) EnterTransition.None else expandVertically(expandFrom=Alignment.Top,
                animationSpec=tween(if(mi) 260 else 240))+fadeIn(tween(155,45)),
            exit=if(reduced) ExitTransition.None else shrinkVertically(shrinkTowards=Alignment.Top,
                animationSpec=tween(190))+fadeOut(tween(110))) {
            Column(Modifier.fillMaxWidth().padding(top=10.dp),
                verticalArrangement=Arrangement.spacedBy(10.dp),content=content)
        }
    }
}

/** Shared by the two visual systems. Deliberately outside the database and backup state. */
@Stable
internal class JournalSession {
    var demo by mutableStateOf(false)
    var anchor by mutableStateOf(java.time.LocalDate.now())
    var date by mutableStateOf(anchor)
    var metric by mutableIntStateOf(0)
}
internal val LocalJournalSession = staticCompositionLocalOf<JournalSession> { error("Journal host missing") }

internal fun mealTone(type:String)=when(type) {
    "早餐" -> Color(0xffffa12a)
    "午餐" -> Color(0xff1ab389)
    "晚餐" -> Color(0xff8e73eb)
    "加餐" -> Color(0xfff0627e)
    else -> Color(0xff4785eb)
}

@Composable
private fun MealBreakdown(records:List<MealEntity>) {
    val parts=remember(records) {
        val groups=records.groupBy { if(it.mealType in listOf("早餐","午餐","晚餐","加餐")) it.mealType else "其他" }
        listOf("早餐","午餐","晚餐","加餐","其他").mapNotNull { name ->
            val n=groups[name].orEmpty().sumOf { (it.caloriesKcal ?: 0).toLong() }
            if(n>0) name to n else null
        }
    }
    val reduce=LocalReduceMotion.current
    val reveal=remember { Animatable(if(reduce) 1f else 0f) }
    LaunchedEffect(parts,reduce) {
        if(reduce) reveal.snapTo(1f)
        else { reveal.snapTo(0f); reveal.animateTo(1f,tween(350)) }
    }
    Column(Modifier.fillMaxWidth().padding(vertical=4.dp).clearAndSetSemantics {
        contentDescription="已估算热量分布，"+parts.joinToString("，") { (type,kcal)->"$type $kcal 千卡" }
    },verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth().height(9.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            parts.forEach { (type,kcal) ->
                Box(Modifier.weight(kcal.toFloat()).fillMaxHeight().clip(CircleShape).background(mealTone(type).copy(.14f))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(reveal.value).background(mealTone(type),CircleShape))
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            parts.forEach { (type,_) ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(mealTone(type),CircleShape))
                    Text(" $type",color=MaterialTheme.colorScheme.onSurface,fontSize=12.sp)
                }
            }
        }
    }
}
