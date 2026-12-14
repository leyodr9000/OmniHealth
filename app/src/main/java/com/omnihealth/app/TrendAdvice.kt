package com.omnihealth.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*

@Composable
internal fun TrendAdvice(metric:String,unit:String,values:List<Double?>,sample:Boolean) {
    val context=LocalContext.current.applicationContext
    val c=MaterialTheme.colorScheme
    val mi=LocalMi.current
    val count=values.count { it!=null }
    key(metric,values,sample,mi) {
        var confirm by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var answer by remember { mutableStateOf("") }
        var error by remember { mutableStateOf("") }
        var expanded by remember { mutableStateOf(false) }
        val scope=rememberCoroutineScope()
        val settings by produceState<AiSettings?>(null) {
            value=withContext(Dispatchers.IO) { AiPrefs.read(context) }
        }
        val v=settings
        Surface(shape=continuousShape(if(mi) 22.dp else 26.dp),color=c.surface) {
            Column(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(c.primary.copy(.105f),Color.Transparent)))
                .padding(horizontal=14.dp,vertical=8.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(37.dp).background(c.primary,CircleShape),contentAlignment=Alignment.Center) {
                        Text("✦",fontSize=22.sp,color=c.onPrimary)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("AI 趋势建议",fontWeight=Bold,fontSize=16.sp)
                        Text((if(sample) "示例 · " else "")+"$metric · 已记录 $count 天",
                            fontSize=12.sp,color=c.onSurfaceVariant)
                    }
                    FormLink(enabled=!busy && count>0 && v!=null,onClick={
                        if(answer.isNotEmpty()) expanded=!expanded
                        else if(v?.host.isNullOrBlank()) error="请先在设置的 AI 速记中配置接口"
                        else confirm=true
                    }) { Text(when { busy -> "分析中"; answer.isBlank() -> "分析"; expanded -> "收起"; else -> "查看" }) }
                }
                if(count==0) Text("有一天记录就能获取建议。",fontSize=13.sp,color=c.onSurfaceVariant)
                if(busy) AiMotion("text")
                if(error.isNotEmpty()) Text(error,fontSize=13.sp,color=c.error)
                AnimatedVisibility(expanded && answer.isNotEmpty()) {
                    Column(Modifier.padding(top=8.dp)) {
                        Text(answer,fontSize=15.sp,lineHeight=23.sp)
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("AI 生成，仅供参考",Modifier.weight(1f),fontSize=12.sp,color=c.onSurfaceVariant)
                            FormLink(onClick={confirm=true},enabled=!busy) { Text("重新分析") }
                        }
                    }
                }
            }
        }
        if(confirm && v!=null) FormAlert(onDismissRequest={confirm=false},title={Text("分析$metric 趋势？")},
            text={Text("将近 7 天内已记录的 $count 天$metric 数值（$unit）发送给 AI，缺失日保留为空。不发送日期、原始记录、照片或录音。"+
                (if(sample) "本次使用示例数据。" else "")+(if(count<3) "会根据已有记录给出日常建议，不推断长期趋势。" else ""))},
            confirmButton={FormLink(onClick={
                confirm=false
                busy=true
                error=""
                scope.launch {
                    try {
                        answer=AiApi.trendAdvice(v,metric,unit,values,sample)
                        expanded=true
                    } catch(e:CancellationException) { throw e }
                    catch(e:Exception) { error=aiHint(e) }
                    finally { busy=false }
                }
            }) { Text("确认发送") }},
            dismissButton={FormLink(onClick={confirm=false}) { Text("取消") }})
    }
}
