package com.omnihealth.app

import android.Manifest
import android.content.SharedPreferences
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.net.URL
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.resume
import kotlin.math.round
import kotlin.math.roundToInt

private data class WeatherReading(val temperature: Int, val code: Int, val day: Boolean, val networkCity: Boolean, val city:String, val condition:String)
private data class CachedWeather(val reading: WeatherReading, val time: Long)
private const val WEATHER_INTERVAL = 4L * 60 * 60 * 1000

// Keep only the displayed conditions, never coordinates or a location history.
private fun SharedPreferences.lastWeather(): CachedWeather? {
    val time=getLong("updated",0L)
    if(time<=0L || time>System.currentTimeMillis()) return null
    return CachedWeather(WeatherReading(getInt("temperature",0),getInt("code",0),
        getBoolean("day",true),getBoolean("networkCity",false),getString("city","").orEmpty(),getString("condition","").orEmpty()),time)
}

private fun SharedPreferences.storeWeather(reading:WeatherReading):CachedWeather {
    val time=System.currentTimeMillis()
    edit().putInt("temperature",reading.temperature).putInt("code",reading.code)
        .putBoolean("day",reading.day).putBoolean("networkCity",reading.networkCity)
        .putString("city",reading.city).putString("condition",reading.condition)
        .putLong("updated",time).putLong("attempt",time).remove("failure").apply()
    return CachedWeather(reading,time)
}

internal fun weatherCoarseCoordinate(value: Double): Double = round(value * 10.0) / 10.0
internal fun weatherDescription(code: Int): String = when (code) {
    0 -> "晴朗"; 1, 2, 3 -> "多云"; 45, 48 -> "雾"; 51, 53, 55, 56, 57 -> "毛毛雨"
    61, 63, 65, 66, 67, 80, 81, 82 -> "下雨"; 71, 73, 75, 77, 85, 86 -> "下雪"
    95, 96, 99 -> "雷雨"; else -> "天气"
}

internal fun weatherLocationAgeAccepted(nowNanos: Long, locationNanos: Long, maxAgeNanos: Long): Boolean =
    locationNanos > 0 && nowNanos >= locationNanos && nowNanos - locationNanos <= maxAgeNanos

private data class WeatherLocation(val location: Location, val recent: Boolean)
private suspend fun approximateLocation(context: Context): WeatherLocation {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    fun checkPermission() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            throw SecurityException("未授权近似位置")
    }
    checkPermission()
    val candidates = buildList {
        if (android.os.Build.VERSION.SDK_INT >= 31) add("fused")
        add(LocationManager.NETWORK_PROVIDER)
    }
    val providers = candidates.filter { provider ->
        try { manager.isProviderEnabled(provider) } catch (_: IllegalArgumentException) { false }
    }
    if (providers.isEmpty()) throw IllegalStateException("定位服务未开启")
    fun latest(maxAge: Long): Location? {
        checkPermission()
        val now = android.os.SystemClock.elapsedRealtimeNanos()
        return providers.mapNotNull { provider ->
            try { if(context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED) manager.getLastKnownLocation(provider) else null } catch (_: IllegalArgumentException) { null }
        }.filter { weatherLocationAgeAccepted(now, it.elapsedRealtimeNanos, maxAge) }
            .maxByOrNull { it.elapsedRealtimeNanos }
    }
    latest(600_000_000_000L)?.let { return WeatherLocation(it, true) }
    val listeners = mutableListOf<LocationListener>()
    val fresh = try {
        withTimeoutOrNull(6_000) {
            suspendCancellableCoroutine<Location> { continuation ->
                continuation.invokeOnCancellation { listeners.forEach { runCatching { manager.removeUpdates(it) } } }
                var registered = 0
                try {
                    checkPermission()
                    for (provider in providers) {
                        val listener = object : LocationListener {
                            override fun onLocationChanged(location: Location) {
                                if (continuation.isActive) continuation.resume(location)
                            }
                            @Deprecated("Deprecated in Java") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                        }
                        try {
                            if(context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED) throw SecurityException()
                            manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
                            listeners.add(listener)
                            registered++
                        } catch (_: IllegalArgumentException) { /* Provider disappeared. */ }
                    }
                    if (registered == 0) continuation.cancel(IllegalStateException("定位服务未开启"))
                } catch (e: Exception) { continuation.cancel(e) }
            }
        }
    } finally { listeners.forEach { runCatching { manager.removeUpdates(it) } } }
    checkPermission()
    if (fresh != null) return WeatherLocation(fresh, false)
    return latest(7_200_000_000_000L)?.let { WeatherLocation(it, true) }
        ?: throw TimeoutCancellationExceptionForWeather()
}

private class TimeoutCancellationExceptionForWeather : Exception()

// Offline city boundaries from Aliyun DataV. Each ring starts with the administrative
// code, bounding box and vertex count, followed by lon/lat in ten-thousandths of a degree.
internal fun weatherDistrict(input:java.io.InputStream, longitude:Double, latitude:Double):Int? {
    val x=longitude*10000
    val y=latitude*10000
    java.io.DataInputStream(input.buffered()).use { stream ->
        while(true) {
            val id=try { stream.readInt() } catch(_:java.io.EOFException) { return null }
            val left=stream.readInt()
            val bottom=stream.readInt()
            val right=stream.readInt()
            val top=stream.readInt()
            val count=stream.readInt()
            if(x<left || x>right || y<bottom || y>top) {
                check(stream.skipBytes(count*8)==count*8)
                continue
            }
            val firstX=stream.readInt()
            val firstY=stream.readInt()
            var px=firstX
            var py=firstY
            var inside=false
            repeat(count) { i ->
                val nx=if(i==count-1) firstX else stream.readInt()
                val ny=if(i==count-1) firstY else stream.readInt()
                if((py>y)!=(ny>y) && x < px+(y-py)*(nx-px)/(ny-py)) inside=!inside
                px=nx
                py=ny
            }
            if(inside) return id
        }
    }
}

private suspend fun fetchWeather(context: Context): WeatherReading {
    val location = try { approximateLocation(context).location } catch(_:TimeoutCancellationExceptionForWeather) { null }
    return withContext(Dispatchers.IO) {
        val district=location?.let { weatherDistrict(context.assets.open("weather-cities.bin"),it.longitude,it.latitude) }
        val query=if(district==null) "" else "?adcode=$district"
        val url = URL("https://uapis.cn/api/v1/misc/weather$query")
        val connection = url.openConnection(java.net.Proxy.NO_PROXY) as HttpsURLConnection
        try {
            connection.instanceFollowRedirects=false
            connection.connectTimeout = 8_000
            connection.readTimeout = 8_000
            if(connection.responseCode==429) error("天气请求过多，请稍后再试")
            if(connection.responseCode!=200) error("天气服务暂不可用")
            val result=JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            ensureActive()
            val condition=result.getString("weather").trim()
            val city=result.getString("city").trim()
            val temperature=result.getDouble("temperature")
            require(city.isNotBlank() && condition.isNotBlank() && temperature in -90.0..65.0)
            val code=when {
                "雷" in condition -> 95
                "雪" in condition -> 71
                "雨" in condition -> 61
                "雾" in condition || "霾" in condition -> 45
                condition=="晴" -> 0
                else -> 3
            }
            WeatherReading(temperature.roundToInt(),code,java.time.LocalTime.now(java.time.ZoneId.of("Asia/Shanghai")).hour in 6..17,
                district==null,city,condition)
        } finally { connection.disconnect() }
    }
}

@Composable
private fun cityVisibility(prefs:SharedPreferences):Boolean {
    var visible by remember(prefs) { mutableStateOf(prefs.getBoolean("showCity",false)) }
    DisposableEffect(prefs) {
        val listener=SharedPreferences.OnSharedPreferenceChangeListener { p,k ->
            if(k==null || k=="showCity") visible=p.getBoolean("showCity",false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return visible
}

@Composable
internal fun WeatherCitySetting() {
    val prefs=LocalContext.current.getSharedPreferences("weather",Context.MODE_PRIVATE)
    val visible=cityVisibility(prefs)
    val toggle={ prefs.edit().putBoolean("showCity",!visible).apply() }
    Row(Modifier.fillMaxWidth().clip(continuousShape(16.dp)).clickable(role=Role.Switch,onClick=toggle)
        .padding(horizontal=6.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically) {
        Text("天气显示当前城市",Modifier.weight(1f),fontSize=15.sp)
        if(LocalMi.current) top.yukonga.miuix.kmp.basic.Switch(checked=visible,onCheckedChange={toggle()})
        else Switch(checked=visible,onCheckedChange={toggle()})
    }
}

@Composable
internal fun WeatherNow(modifier:Modifier=Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences("weather", Context.MODE_PRIVATE) }
    val showCity=cityVisibility(prefs)
    var consent by remember { mutableStateOf(prefs.getBoolean("domesticEnabled", false)) }
    var dialog by remember { mutableStateOf(false) }
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var automatic by remember { mutableStateOf(prefs.getBoolean("automatic",true)) }
    var cache by remember { mutableStateOf(if(consent && granted()) prefs.lastWeather() else null) }
    var message by remember { mutableStateOf(prefs.getString("failure","").orEmpty()) }
    var loading by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if(allowed) manual=true else message="未获得位置权限"
    }
    DisposableEffect(owner) {
        val observer=LifecycleEventObserver { _,event ->
            if(event==Lifecycle.Event.ON_RESUME) resumed=true
            if(event==Lifecycle.Event.ON_STOP) resumed=false
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(consent,resumed,automatic,manual) {
        if(!consent || !resumed) return@LaunchedEffect
        if(!granted()) {
            cache=null
            message="位置权限已关闭"
            prefs.edit().remove("city").remove("updated").remove("attempt").apply()
            return@LaunchedEffect
        }
        while(isActive && granted()) {
            if(!manual) {
                if(!automatic) break
                val age=System.currentTimeMillis()-prefs.getLong("attempt",0L)
                if(age in 0L until WEATHER_INTERVAL) {
                    delay(WEATHER_INTERVAL-age)
                    continue
                }
            }
            loading=true
            try {
                val result=fetchWeather(context)
                ensureActive()
                if(granted() && consent) {
                    cache=prefs.storeWeather(result)
                    message=""
                }
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) {
                message=when {
                    e is SecurityException -> "位置权限已关闭"
                    e.message=="定位服务未开启" -> "定位服务未开启"
                    e.message=="天气请求过多，请稍后再试" -> e.message.orEmpty()
                    else -> "天气暂不可用"
                }
                if(consent) prefs.edit().putLong("attempt",System.currentTimeMillis()).putString("failure",message).apply()
            } finally { loading=false }
            if(manual) {
                manual=false
                break
            }
        }
    }
    val dark = isSystemInDarkTheme()
    val mi=LocalMi.current
    val ink = if (dark || mi) Color.White else Color(0xff12463f)
    val backdrop = when {
        mi -> Color(0xff093880).copy(.24f)
        dark -> Color(0xff162e4a).copy(.82f)
        else -> Color.White.copy(.84f)
    }
    val source=remember { MutableInteractionSource() }
    val current=cache?.reading
    val label=when {
        current!=null -> current.condition.ifBlank { weatherDescription(current.code) }
        !consent -> "开启天气"
        loading -> "获取中"
        !granted() -> "位置权限"
        !automatic && message.isBlank() -> "手动刷新"
        else -> "重试天气"
    }
    val weatherButton=modifier.clip(continuousShape(if(mi) 23.dp else 24.dp))
        .motionPress(source,MotionTokens.buttonTapScale).background(backdrop)
        .clickable(interactionSource=source,indication=LocalIndication.current,role=Role.Button,
            onClickLabel="管理本地天气") { dialog=true }
    Column(weatherButton.heightIn(min=56.dp).padding(horizontal=5.dp,vertical=if(mi) 12.dp else 6.dp),
        horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
            WeatherGlyph(current?.code ?: 2,current?.day ?: true,Modifier.size(if(mi) 40.dp else 34.dp))
            Text(current?.let { "${it.temperature}°" } ?: "天气",color=ink,fontSize=if(current==null) 15.sp else if(mi) 24.sp else 20.sp,
                fontWeight=FontWeight.Bold,lineHeight=24.sp)
        }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text(when {
                current!=null && loading -> "更新中"
                current!=null && (message.isNotBlank() || System.currentTimeMillis()-(cache?.time ?: 0L)>=WEATHER_INTERVAL) -> "$label · 上次"
                showCity && current!=null -> "$label · ${current.city}"
                else -> label
            },
                fontSize=12.sp,color=ink.copy(.94f),lineHeight=16.sp,maxLines=1,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,modifier=Modifier.weight(1f,fill=false))
            if(!showCity) Mark("后一天",ink,14)
        }
    }
    if(dialog) FormAlert(onDismissRequest={ dialog=false },title={ Text("本地天气") },text={
        Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(!consent) Text("在本机匹配城市，向 UAPI 发送城市代码。定位超时或无法匹配时由服务根据网络 IP 估算。仅缓存上次城市和天气，不保存坐标。")
            else {
                if(current!=null) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        WeatherGlyph(current.code,current.day,Modifier.size(44.dp))
                        Text("${current.temperature}°C · $label",fontSize=23.sp,fontWeight=FontWeight.Bold)
                    }
                    val stamp=java.text.SimpleDateFormat("MM-dd HH:mm",Locale.getDefault()).format(java.util.Date(cache!!.time))
                    Text((if(showCity) current.city+" · " else "")+"$stamp 更新 · UAPI",fontSize=13.sp)
                    if(current.networkCity) Text("网络估算 · 城市可能与实际位置不同",fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if(loading) Text("正在获取天气…")
                else if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
                else if(current==null) Text("点击下方按钮获取天气")
            }
            WeatherCitySetting()
            Row(Modifier.fillMaxWidth().clip(continuousShape(16.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(.06f)).padding(4.dp)) {
                listOf("每 4 小时","仅手动").forEachIndexed { i,name ->
                    val selected=automatic==(i==0)
                    Box(Modifier.weight(1f).clip(continuousShape(13.dp))
                        .background(if(selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable(enabled=!loading) {
                            automatic=i==0
                            prefs.edit().putBoolean("automatic",automatic).apply()
                        }.heightIn(min=44.dp),contentAlignment=Alignment.Center) {
                        Text(name,color=if(selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,fontSize=14.sp)
                    }
                }
            }
        }
    }, confirmButton={
        FormLink(enabled=!loading,onClick={
            if(!consent) {
                consent=true
                prefs.edit().clear().putBoolean("domesticEnabled",true).putBoolean("showCity",showCity).putBoolean("automatic",automatic).apply()
                if(granted()) manual=true else permission.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                dialog=false
            } else if(!granted()) {
                dialog=false
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:${context.packageName}")))
            } else manual=true
        }) { Text(when { !consent -> "同意并开启"; !granted() -> "权限设置"; loading -> "刷新中"; else -> "立即刷新" }) }
    },dismissButton={
        FormLink(onClick={
            dialog=false
            if(consent) {
                consent=false
                manual=false
                cache=null
                message=""
                prefs.edit().clear().putBoolean("showCity",showCity).putBoolean("automatic",automatic).apply()
            }
        }) { Text(if(consent) "关闭天气" else "暂不开启") }
    })
}

@Composable
private fun WeatherGlyph(code: Int, day: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w=size.minDimension
        val center=Offset(w*.37f,w*.35f)
        val yellow=Color(0xffffb832)
        if(day) {
            repeat(8) {
                val angle=it*Math.PI/4
                val vector=Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())
                drawLine(yellow,center+vector*(w*.25f),center+vector*(w*.30f),w*.047f,StrokeCap.Round)
            }
            drawCircle(yellow,w*.19f,center)
        } else {
            drawCircle(Color(0xffffd46e),w*.26f,center)
            drawCircle(Color(0xffffedb0),w*.18f,center+Offset(w*.07f,-w*.055f))
        }
        if(code!=0) {
            val cloud=Color(0xff86baf1)
            drawCircle(cloud,w*.20f,Offset(w*.56f,w*.48f))
            drawLine(cloud,Offset(w*.33f,w*.55f),Offset(w*.77f,w*.55f),w*.29f,StrokeCap.Round)
            drawLine(Color.White.copy(.45f),Offset(w*.34f,w*.50f),Offset(w*.43f,w*.50f),w*.065f,StrokeCap.Round)
            if(code in 51..99) repeat(3) {
                val x=w*(.36f+it*.19f)
                if(code in 71..77 || code in 85..86) drawCircle(Color(0xff73b6fd),w*.05f,Offset(x,w*.81f))
                else drawLine(Color(0xff509de9),Offset(x,w*.76f),Offset(x-w*.045f,w*.87f),w*.055f,StrokeCap.Round)
            }
        }
    }
}
