package com.omnihealth.app

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.roundToInt

internal const val LOCAL_ENERGY="离线估算，已核对"
internal const val AI_ENERGY="AI 估算，已核对"
internal data class EnergyGuess(val kcal:Int,val basis:String)
private data class Portion(val unit:String,val grams:Int,val kcal:Int)
private class EnergyIndex(context:Context) {
    private val portions=mutableMapOf<String,Portion>()
    private val per100=mutableMapOf<String,Int>()
    init {
        context.assets.open("food-energy.tsv").bufferedReader().useLines { rows ->
            rows.forEach { row ->
                val r=row.split('\t')
                if(r.size>=2) r[1].toIntOrNull()?.let { per100[r[0]]=it }
            }
        }
        context.assets.open("food-portions.tsv").bufferedReader().useLines { rows ->
            rows.forEach { row ->
                val r=row.split('\t')
                if(r.size==4) r[0].split('|').forEach { portions[it]=Portion(r[1],r[2].toInt(),r[3].toInt()) }
            }
        }
    }
    private val amount=Regex("""(\d+(?:\.\d+)?|半|一|二|两|三|四|五|六|七|八|九|十)?(大|小|中|普通)?(千克|公斤|kg|克|g|毫升|ml|碗|份|盘|个|颗|只|袋|瓶|杯|勺|片|根|盒|串|块|包|条|张|筒)""")
    private val split=Regex("""[，,、+＋和与及；;\n]|还有|以及|搭配|配了""")
    private fun parse(part:String):EnergyGuess? {
        val raw=part.replace(Regex("""\s+"""),"").lowercase().removePrefix("我").removePrefix("吃了").removePrefix("喝了")
        var name=raw
        var qty:MatchResult?=null
        if(raw !in portions && raw !in per100) {
            qty=amount.findAll(raw).firstOrNull { match ->
                (match.range.first==0 || match.range.last==raw.lastIndex) &&
                    raw.removeRange(match.range).let { it in portions || it in per100 }
            } ?:return null
            name=raw.removeRange(qty.range)
        }
        val entry=portions[name]
        val count=qty?.groupValues?.get(1).orEmpty()
        val n=count.toDoubleOrNull() ?: when(count) {
            "半" -> .5
            "两" -> 2.0
            "" -> 1.0
            else -> ("一二三四五六七八九十".indexOf(count)+1).toDouble()
        }
        val unit=qty?.groupValues?.get(3).orEmpty()
        val size=when(qty?.groupValues?.get(2)) { "大" -> 1.3; "小" -> .7;else -> 1.0 }
        val grams=when(unit) {
            "克","g","毫升","ml" -> n
            "kg","千克","公斤" -> n*1000
            else -> {
                if(entry==null || (unit.isNotBlank() && unit!=entry.unit && unit!="份" &&
                    !(unit in listOf("只","颗") && entry.unit=="个"))) return null
                n*size*entry.grams
            }
        }
        if(grams !in .1..10000.0) return null
        val density=per100[name]
        val kcal=when {
            density!=null && (entry==null || unit in listOf("克","g","kg","千克","公斤")) -> grams*density/100.0
            entry!=null -> grams*entry.kcal/entry.grams
            else -> return null
        }
        val basis=if(entry==null || (density!=null && unit in listOf("克","g","kg","千克","公斤"))) "每100克 $density 千卡" else "常见份量"
        return EnergyGuess(kcal.roundToInt(),"$name 约${grams.roundToInt()}克（$basis）")
    }
    fun estimate(text:String):EnergyGuess? {
        if(text.isBlank() || text.length>300) return null
        val parts=split.split(text.trim()).filter(String::isNotBlank)
        if(parts.isEmpty() || parts.size>15) return null
        val items=parts.map { parse(it) ?: return null }
        return EnergyGuess(items.sumOf { it.kcal },items.joinToString("、") { it.basis }).takeIf { it.kcal in 0..5000 }
    }
}

private object LocalFoods {
    @Volatile private var index:EnergyIndex?=null
    fun estimate(context:Context,title:String):EnergyGuess? {
        val db=index ?: synchronized(this) { index ?: EnergyIndex(context).also { index=it } }
        return db.estimate(title)
    }
}

@Composable
internal fun rememberEnergy(title:String):EnergyGuess? {
    val ctx=LocalContext.current.applicationContext
    return key(title) {
        produceState<EnergyGuess?>(null,title) {
            if(title.isNotBlank()) value=withContext(Dispatchers.Default) { LocalFoods.estimate(ctx,title) }
        }.value
    }
}

@Composable
internal fun EnergyAssistant(title:String,calories:String,apply:(Int,String)->Unit) {
    if(title.isBlank()) return
    val local=rememberEnergy(title)
    val c=MaterialTheme.colorScheme
    val ctx=LocalContext.current.applicationContext
    key(title) {
        val scope=rememberCoroutineScope()
        var expanded by remember { mutableStateOf(false) }
        var details by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var answer by remember { mutableStateOf<EnergyGuess?>(null) }
        var error by remember { mutableStateOf("") }
        var config by remember { mutableStateOf<AiSettings?>(null) }
        Column(Modifier.fillMaxWidth().background(c.primary.copy(.07f),continuousShape(16.dp)).padding(12.dp),
            verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(local?.let { "离线估算 · 约 ${it.kcal} 千卡" } ?: "未匹配到完整餐食",fontWeight=Bold,fontSize=15.sp)
            Text(local?.basis ?: "可补充份量或使用 AI 估算",fontSize=12.sp,lineHeight=17.sp,color=c.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                if(local!=null) FormLink(enabled=!busy && calories!=local.kcal.toString(),onClick={apply(local.kcal,LOCAL_ENERGY)}) {
                    Text(if(calories==local.kcal.toString()) "与当前相同" else "采用估算",fontSize=13.sp)
                }
                FormLink(enabled=!busy,onClick={
                    expanded=!expanded
                    if(expanded) scope.launch { config=withContext(Dispatchers.IO) { AiPrefs.read(ctx) } }
                }) { Text(if(expanded) "收起" else "✦ AI 细化",fontSize=14.sp) }
            }
            if(expanded) {
                val v=config
                if(v!=null && v.host.isBlank()) Text("请先在设置中配置 AI 速记接口",fontSize=13.sp)
                else if(v!=null) {
                    FormField(details,{details=it.take(160);answer=null},label="补充份量、配料或剩余量（选填）",enabled=!busy,maxLines=3)
                    Text("仅发送餐名和补充说明，不含照片。",fontSize=12.sp,lineHeight=17.sp,color=c.onSurfaceVariant)
                    if(busy) AiMotion("text")
                    else FormButton(onClick={
                        busy=true;error="";answer=null
                        scope.launch {
                            try {
                                val result=AiApi.refineEnergy(v,title,details)
                                answer=EnergyGuess(result.first,result.second)
                            } catch(e:CancellationException) { throw e }
                            catch(e:Exception) { error=aiHint(e) }
                            finally { busy=false }
                        }
                    },modifier=Modifier.fillMaxWidth()) { Text("发送并估算") }
                    if(error.isNotEmpty()) Text(error,color=c.error,fontSize=13.sp)
                    answer?.let { result ->
                        Text("AI 估算 · 约 ${result.kcal} 千卡",fontWeight=Bold)
                        Text(result.basis,fontSize=13.sp)
                        FormLink(onClick={apply(result.kcal,AI_ENERGY);expanded=false}) {Text("采用 AI 估算")}
                    }
                }
            }
        }
    }
}
