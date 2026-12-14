package com.omnihealth.app

import com.omnihealth.app.data.*
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.omnihealth.app.domain.isUndoRestoreConflict
import com.omnihealth.app.domain.performDeleteAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class TimelineFilter(val title: String) {
    ALL("全部"), MEALS("饮食"), WATER("饮水"), ACTIVITY("活动"), SLEEP("睡眠"), BODY("身体")
}

@Composable
internal fun JournalPager(
    padding: PaddingValues, date: LocalDate, change: (LocalDate)->Unit,
    selected: TimelineFilter, onSelect: (TimelineFilter)->Unit, demo: Boolean,
    rows: @Composable (TimelineFilter)->(LazyListScope.()->Unit)
) {
    val options=TimelineFilter.entries
    val pager=rememberPagerState(initialPage=selected.ordinal) { options.size }
    val scope=rememberCoroutineScope()
    val mi=LocalMi.current
    val reduced=LocalReduceMotion.current
    val inset=if(mi) 14.dp else 16.dp
    val spacing=if(mi) 10.dp else 12.dp
    LaunchedEffect(pager.settledPage) { onSelect(options[pager.settledPage]) }
    Column(Modifier.fillMaxSize().padding(if(mi) PaddingValues(top=padding.calculateTopPadding()) else padding)) {
        Column(Modifier.padding(horizontal=inset,vertical=spacing)) {
            if(mi) MiTitle("时间线",date,change,week=true) else DayHeader("时间线",date,change,true)
            Spacer(Modifier.height(spacing))
            val c=MaterialTheme.colorScheme
            val large=LocalDensity.current.fontScale>1.2f || androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<340
            val shape=if(mi) continuousShape(13.dp) else CircleShape
            BoxWithConstraints(Modifier.fillMaxWidth().clip(shape).background(if(mi) c.onSurface.copy(.045f) else c.surfaceContainerHigh).padding(3.dp)) {
                val cell=maxWidth / options.size
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(
                        (cell.toPx()*(pager.currentPage+pager.currentPageOffsetFraction)).toInt(),0) }
                        .width(cell).fillMaxHeight().background(if(mi) c.surface else c.primaryContainer,shape))
                }
                Row {
                    options.forEachIndexed { index,option ->
                        val active=index==pager.currentPage
                        Box(Modifier.weight(1f).heightIn(min=42.dp).clip(shape)
                            .selectable(active,role=androidx.compose.ui.semantics.Role.Tab) {
                                scope.launch { if(reduced) pager.scrollToPage(index) else pager.animateScrollToPage(index) }
                            },contentAlignment=Alignment.Center) {
                            Text(option.title,color=if(!active) c.onSurfaceVariant else if(mi) c.primary else c.onPrimaryContainer,
                                fontWeight=if(active) FontWeight.Bold else FontWeight.Medium,fontSize=if(large) 13.sp else 14.sp)
                        }
                    }
                }
            }
        }
        val states=key(date,demo) { options.map { rememberLazyListState() } }
        HorizontalPager(state=pager, modifier=Modifier.weight(1f).fillMaxWidth(),verticalAlignment=Alignment.Top) { index ->
            LazyColumn(state=states[index],modifier=Modifier.fillMaxSize(),
                contentPadding=PaddingValues(start=inset,end=inset,bottom=if(mi) 120.dp else 16.dp),
                verticalArrangement=Arrangement.spacedBy(spacing),content=rows(options[index]))
        }
    }
}

internal fun recordDeleteWithUndo(
    scope: CoroutineScope,
    snackbar: SnackbarHostState,
    delete: suspend () -> Int,
    restore: suspend () -> Long,
    message: String,
    conflictMessage: String,
    missingMessage: String,
    failureMessage: String,
): () -> Unit = {
    scope.launch {
        performDeleteAction(
            delete = delete,
            onDeleted = {
                val undo = snackbar.showSnackbar(message, "撤销", withDismissAction = true, duration = SnackbarDuration.Long) == androidx.compose.material3.SnackbarResult.ActionPerformed
                if (undo && isUndoRestoreConflict(restore())) snackbar.showSnackbar(conflictMessage)
            },
            onMissing = { snackbar.showSnackbar(missingMessage) },
            onFailure = { snackbar.showSnackbar(failureMessage) },
        )
    }
}

internal sealed class JournalItem(val id:String, val at:Long, val zone:String, val group:TimelineFilter) {
    class Meal(val value:MealEntity) : JournalItem("meal-${value.id}",value.occurredAtEpochMillis,value.timeZoneId,TimelineFilter.MEALS)
    class Water(val value:HydrationEntry) : JournalItem("water-${value.id}",value.occurredAtEpochMillis,value.timeZoneId,TimelineFilter.WATER)
    class Training(val value:TrainingSession) : JournalItem("training-${value.id}",value.startedAtEpochMillis,value.timeZoneId,TimelineFilter.ACTIVITY)
    class Sleep(val value:SleepEntry) : JournalItem("sleep-${value.id}",value.startAtEpochMillis,value.timeZoneId,TimelineFilter.SLEEP)
    class Weight(val value:WeightEntry) : JournalItem("weight-${value.id}",value.occurredAtEpochMillis,value.timeZoneId,TimelineFilter.BODY)
    class Heart(val value:HeartRateEntry) : JournalItem("heart-${value.id}",value.occurredAtEpochMillis,value.timeZoneId,TimelineFilter.BODY)
    class Mood(val value:MoodEntry) : JournalItem("mood-${value.id}",value.occurredAtEpochMillis,value.timeZoneId,TimelineFilter.BODY)
    class Sample(group:TimelineFilter,val icon:String,val title:String,val detail:String,at:Long,zone:String):
        JournalItem("demo-$icon-$at",at,zone,group)
}

internal fun previewJournal(date:LocalDate,anchor:LocalDate):List<JournalItem> = buildList {
    if(date>anchor || date<anchor.minusDays(13)) return@buildList
    PreviewRecords.meals(date,anchor).mapTo(this) { JournalItem.Meal(it) }
    val zone=ZoneId.systemDefault()
    fun sample(group:TimelineFilter, icon:String,title:String,detail:String,h:Int,m:Int) {
        add(JournalItem.Sample(group,icon,title,detail,date.atTime(h,m).atZone(zone).toInstant().toEpochMilli(),zone.id))
    }
    PreviewRecords.values(1,date,anchor).last()?.toInt()?.let { total ->
        listOf(8,11,14,17,20).forEachIndexed { i,h ->
            sample(TimelineFilter.WATER,"饮水","${total/5 + if(i==4) total%5 else 0} mL","饮水",h,15)
        }
    }
    PreviewRecords.values(2,date,anchor).last()?.toLong()?.let {
        sample(TimelineFilter.SLEEP,"睡眠",com.omnihealth.app.domain.formatSleepDuration(it),"夜间睡眠",23,0)
    }
    PreviewRecords.values(3,date,anchor).last()?.let { sample(TimelineFilter.BODY,"体重","$it kg","体重",7,20) }
    sample(TimelineFilter.ACTIVITY,"步数","步行 · 24:30","户外训练",18,10)
    sample(TimelineFilter.BODY,"心率","72 次/分","心率",9,0)
    sample(TimelineFilter.BODY,"心情","愉快","心情",20,45)
}.sortedByDescending { it.at }

@Composable
internal fun DayLogLink(records:List<JournalItem>,today:Boolean,open:()->Unit) {
    val mi=LocalMi.current
    val c=MaterialTheme.colorScheme
    val groups=remember(records) { records.groupingBy { it.group }.eachCount() }
    val label=if(today) "今日记录" else "当日记录"
    val summary=TimelineFilter.entries.mapNotNull { group -> groups[group]?.let { "${group.title} $it" } }.joinToString("  ·  ")
    if(mi) {
        MiGroup { MiItem("$label  ${records.size} 条","时间线",summary,click=open) }
    } else {
        Surface(onClick=open,shape=continuousShape(26.dp),color=c.surface) {
            Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(42.dp).background(c.primaryContainer,continuousShape(15.dp)),contentAlignment=Alignment.Center) {
                    Mark("时间线",c.primary,22)
                }
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("$label  ${records.size} 条",fontWeight=FontWeight.Bold,fontSize=17.sp)
                    Text(summary,color=c.onSurfaceVariant,fontSize=13.sp,lineHeight=19.sp)
                }
                Mark("后一天",c.onSurfaceVariant,18)
            }
        }
    }
}

@Composable
internal fun JournalSummary(count:Int,filter:TimelineFilter,steps:Long?,local:Boolean,demo:Boolean,toggle:()->Unit) {
    val c=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal=6.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text((if(demo) "示例 · 只读" else if(filter==TimelineFilter.ALL) "当日动态" else filter.title)+(if(count==0 && steps!=null) "" else "  $count 条"),
                fontSize=17.sp,fontWeight=FontWeight.Bold)
            if(steps!=null) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                WalkGlyph(c.primary,18)
                Text("%,d 步 · ".format(steps)+(if(local) "本机计步" else "Health Connect"),fontSize=13.sp,color=c.onSurfaceVariant)
            }
        }
        FormLink(onClick=toggle) { Text(if(demo) "退出示例" else "查看示例",fontSize=13.sp) }
    }
}
