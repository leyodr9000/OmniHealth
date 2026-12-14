package com.omnihealth.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import java.time.*
import org.json.JSONObject

internal fun timedCapture(kind:String,obj:JSONObject,day:LocalDate,text:String="",now:ZonedDateTime=ZonedDateTime.now().withSecond(0).withNano(0)):CaptureDraft {
    fun clock(key:String)=runCatching {
        val raw=obj.getString(key).trim().replace('：',':')
        LocalTime.parse(if(raw.length==4) "0$raw" else raw).withSecond(0).withNano(0)
    }.getOrNull()
    var start=clock("start")
    var end=clock("end")
    var note=""
    // “现在补记”或“现在很困”并不表示睡到现在。
    val toNow=kind=="sleep" && Regex("""睡[^。！？；]{0,18}?(?:到|至)\s*(?:了\s*)?(?:现在|此刻|目前)""").containsMatchIn(text)
    // Resolve common spoken overnight expressions locally, even if the model misinterprets them.
    val spoken=Regex("(昨天晚上|昨晚|昨天凌晨|昨日凌晨|今天凌晨|今早|今天早上)([零一二两三四五六七八九十0-9]{1,3})点(半|[零一二两三四五六七八九十0-9]{1,3}分?)?").find(text)
    fun number(raw:String):Int? {
        raw.toIntOrNull()?.let { return it }
        val digits=mapOf('零' to 0,'一' to 1,'二' to 2,'两' to 2,'三' to 3,'四' to 4,'五' to 5,'六' to 6,'七' to 7,'八' to 8,'九' to 9)
        if(raw.length==2 && raw.first()=='零') return digits[raw.last()]
        val parts=raw.split('十')
        return if(parts.size==2) (if(parts[0].isEmpty()) 1 else digits[parts[0].first()] ?: return null)*10 + (if(parts[1].isEmpty()) 0 else digits[parts[1].first()] ?: return null)
        else raw.singleOrNull()?.let { digits[it] }
    }
    var spokenDate:LocalDate?=null
    if(kind=="sleep" && spoken!=null &&
        !Regex("""^\s*(?:起床|醒|睡醒)""").containsMatchIn(text.substring(spoken.range.last+1)) &&
        !Regex("""(?:到|至)\s*$""").containsMatchIn(text.substring(0,spoken.range.first))) {
        val period=spoken.groupValues[1]
        val hour=number(spoken.groupValues[2])
        val minuteText=spoken.groupValues[3].removeSuffix("分")
        val minute=if(minuteText=="半") 30 else if(minuteText.isEmpty()) 0 else number(minuteText)
        if(hour!=null && minute!=null && hour in 0..23 && minute in 0..59) {
            val evening=period=="昨晚" || period=="昨天晚上"
            val actualHour=when { evening && hour==12 -> 0; evening && hour in 6..11 -> hour+12; else -> hour }
            start=LocalTime.of(actualHour,minute)
            spokenDate=if(evening && actualHour<6 || period=="今天凌晨" || period=="今早" || period=="今天早上") now.toLocalDate() else now.toLocalDate().minusDays(1)
            if(evening && actualHour<6) note="“昨晚”按今天凌晨计算，可修改入睡日期。"
        }
    }
    if(toNow) end=now.toLocalTime().withSecond(0).withNano(0)
    var date=spokenDate ?: day.plusDays(obj.optInt("dayOffset",0).takeIf { it in -366..1 }?.toLong() ?: 0L)
    val actualMinutes=if(toNow && start!=null) Duration.between(date.atTime(start).atZone(now.zone),now).toMinutes().takeIf { it in 1..1440 }?.toInt() else null
    val duration=if(toNow && start!=null) actualMinutes else if(start!=null && end!=null && start!=end)
        Math.floorMod(Duration.between(start,end).toMinutes(),1440L).toInt()
        else obj.optInt("minutes",0).takeIf { it in 1..1440 }
    val fallback=end ?: now.toLocalTime().withSecond(0).withNano(0)
    val estimated=start==null && duration!=null
    val time=start ?: duration?.let { fallback.minusMinutes(it.toLong()) }
    if(estimated && end==null && date==now.toLocalDate() && time!=null && time>fallback) date=date.minusDays(1)
    val title=if(kind=="sleep") "睡眠" else (obj.opt("value") as? String)?.trim()?.take(80).orEmpty()
    return CaptureDraft(kind,title,startDay=date.toString(),startClock=time?.toString().orEmpty(),
        minutes=duration?.toString().orEmpty(),inferredTime=estimated && end==null,timeNote=note)
}

@Composable
internal fun TimedReview(draft:CaptureDraft,update:(CaptureDraft)->Unit) {
    val sleep=draft.kind=="sleep"
    if(sleep) {
        val zone=ZoneId.systemDefault()
        val interval=draft.interval(zone)
        var wake by remember { mutableStateOf(interval?.second?.toLocalTime()?.toString().orEmpty()) }
        fun change(day:String=draft.startDay,clock:String=draft.startClock,end:String=wake) {
            wake=end
            val minutes=runCatching {
                val date=LocalDate.parse(day)
                val start=LocalTime.parse(clock)
                val finish=LocalTime.parse(end)
                require(start!=finish)
                val next=if(finish<start) date.plusDays(1) else date
                val length=Duration.between(date.atTime(start).atZone(zone),next.atTime(finish).atZone(zone)).toMinutes()
                require(length in 1..1440)
                length.toString()
            }.getOrDefault("")
            update(draft.copy(startDay=day,startClock=clock,minutes=minutes,inferredTime=false,timeNote=""))
        }
        FormField(draft.startDay,{change(day=it)},Modifier.fillMaxWidth(),label="入睡日期",singleLine=true)
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            FormField(draft.startClock,{change(clock=it.replace('：',':'))},Modifier.weight(1f),label="入睡时间",singleLine=true)
            FormField(wake,{change(end=it.replace('：',':'))},Modifier.weight(1f),
                label=if(interval!=null && interval.second.toLocalDate()>interval.first.toLocalDate()) "次日起床" else "起床时间",singleLine=true)
        }
        if(interval!=null) {
            val mins=draft.minutes.toLong()
            Text("睡眠时长  "+com.omnihealth.app.domain.formatSleepDuration(mins),fontSize=19.sp,
                fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,color=MaterialTheme.colorScheme.primary)
        } else Text("请填写入睡日期和起止时间（HH:mm）",color=MaterialTheme.colorScheme.error)
        if(draft.timeNote.isNotBlank()) Text(draft.timeNote,fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        else if(draft.inferredTime) Text("已按当前时间倒推入睡时间，请核对。",fontSize=13.sp)
        return
    }
    FormField(draft.value,{update(draft.copy(value=it.take(80)))},Modifier.fillMaxWidth(),label="训练项目",singleLine=true)
    FormField(draft.startDay,{update(draft.copy(startDay=it,timeNote=""))},Modifier.fillMaxWidth(),
        label="训练日期",hint="YYYY-MM-DD",singleLine=true)
    Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        FormField(draft.startClock,{update(draft.copy(startClock=it.replace('：',':'),inferredTime=false,timeNote=""))},Modifier.weight(1f),
            label="开始时间",hint="HH:mm",singleLine=true)
        FormField(draft.minutes,{update(draft.copy(minutes=it))},Modifier.weight(1f),label="时长（分钟）",
            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
    }
    val interval=draft.interval(ZoneId.systemDefault())
    if(interval!=null) {
        val (start,end)=interval
        Text("结束  "+end.toLocalDate()+" "+end.toLocalTime(),
            color=MaterialTheme.colorScheme.primary)
    } else Text("请核对日期、时间及 1–1440 分钟的时长",color=MaterialTheme.colorScheme.error)
    if(draft.timeNote.isNotBlank()) Text(draft.timeNote,fontSize=13.sp)
    if(draft.inferredTime) Text("未说具体时间，已按当前钟点倒推，请核对开始时间。",fontSize=13.sp)
}
