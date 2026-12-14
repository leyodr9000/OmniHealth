package com.omnihealth.app

import android.content.*
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import java.io.*
import java.time.*

internal fun photoBytes(ctx:Context,uri:Uri):ByteArray {
    fun stream()=ctx.contentResolver.openInputStream(uri) ?: throw IOException()
    val opts=BitmapFactory.Options().apply { inJustDecodeBounds=true }
    stream().use { BitmapFactory.decodeStream(it,null,opts) }
    if(opts.outWidth !in 1..20000 || opts.outHeight !in 1..20000) throw AiIssue("无法读取图片，请更换照片")
    val rotation=runCatching { stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION,1) } }.getOrDefault(1)
    opts.inJustDecodeBounds=false
    while(maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize.coerceAtLeast(1)>1536)
        opts.inSampleSize=opts.inSampleSize.coerceAtLeast(1)*2
    val bmp=stream().use { BitmapFactory.decodeStream(it,null,opts) } ?: throw AiIssue("照片解码失败")
    val matrix=Matrix().apply {
        when(rotation) {
            2 -> setScale(-1f,1f)
            3 -> setRotate(180f)
            4 -> setScale(1f,-1f)
            5,6 -> setRotate(90f)
            7,8 -> setRotate(-90f)
        }
        if(rotation==5 || rotation==7) postScale(-1f,1f)
    }
    val corrected=Bitmap.createBitmap(bmp,0,0,bmp.width,bmp.height,matrix,true)
    val out=ByteArrayOutputStream()
    if(!corrected.compress(Bitmap.CompressFormat.JPEG,85,out)) throw IOException()
    corrected.recycle()
    if(bmp!==corrected) bmp.recycle()
    return out.toByteArray()
}


@Composable
private fun AiConfig(initial:AiSettings,cancel:()->Unit,done:(AiSettings)->Unit) {
    var base by remember { mutableStateOf(initial.base) }
    var model by remember { mutableStateOf(initial.model) }
    var token by remember { mutableStateOf("") }
    var clear by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val ctx=LocalContext.current.applicationContext
    val scope=rememberCoroutineScope()
    val retained=!clear && token.isBlank() && initial.key.isNotBlank() &&
        runCatching { baseAddress(base)==initial.base }.getOrDefault(false)
    var task by remember { mutableStateOf("") }
    var success by remember { mutableStateOf(false) }
    fun execute(mode:String) {
        if(busy) return
        val root=base.trim().trimEnd('/')
        val normalized=if(root!=initial.base && runCatching { java.net.URI(root).path=="" }.getOrDefault(false)) "$root/v1" else root
        val settings=AiSettings(normalized,model,if(retained) initial.key else token)
        task=mode
        message=""
        success=false
        busy=true
        scope.launch {
            try {
                if(mode=="voice") {
                    message="本地转写 · "+OfflineSpeech.demo(ctx)
                } else {
                    val v=settings.validated()
                    if(mode=="save") {
                        withContext(Dispatchers.IO) { AiPrefs.save(ctx,v) }
                        done(v)
                    } else {
                        val image=if(mode=="photo") ctx.assets.open("vision-demo.jpg").use { it.readBytes() } else null
                        val result=AiApi.parse(v,if(image==null) "喝水 250 毫升" else "",image,"午餐")
                        val expected=if(image==null) "250" else "375"
                        if(result.kind!="water" || result.value!=expected) throw AiIssue("已连接，样例读数不符，请检查模型")
                        message=(if(image==null) "文字" else "图片")+"识别通过 · 饮水 $expected mL"
                    }
                }
                success=true
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { message=if(mode=="voice") "本地转写失败，请稍后重试" else aiHint(e) }
            finally { busy=false }
        }
    }
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        if(LocalMi.current) {
            top.yukonga.miuix.kmp.basic.Text("AI 接口",modifier=Modifier.weight(1f),style=top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.title3)
            FormLink(onClick=cancel,enabled=!busy) { Text("取消") }
        } else {
            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer,CircleShape),contentAlignment=Alignment.Center) { Mark("录音",MaterialTheme.colorScheme.primary) }
            Text("AI 接口",modifier=Modifier.padding(start=12.dp),fontWeight=Bold,fontSize=24.sp)
        }
    }
    Text("语音在本机转成文字，录音不上传。文字与图片使用兼容 Chat Completions 的接口。",fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    FormField(base,{ base=it;message="" },Modifier.fillMaxWidth(),enabled=!busy,label="API 基础地址",
        hint=if(LocalMi.current) "例如 https://your-service.example/v1" else "https://your-service.example/v1",singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Uri))
    FormField(token,{ token=it;message="" },Modifier.fillMaxWidth(),enabled=!busy,singleLine=true,
        visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
        label=if(retained) "API Key 已保存，留空沿用" else "API Key（按需填写）")
    if(initial.key.isNotBlank()) {
        if(retained) FormLink(onClick={ clear=true },enabled=!busy) { Text("移除已保存密钥") }
        else if(token.isBlank()) Text("保存后将移除旧密钥，地址变更后需重新填写。",fontSize=13.sp)
    }
    FormField(model,{ model=it;message="" },Modifier.fillMaxWidth(),enabled=!busy,label="识别模型名称",singleLine=true)
    key(base,token,retained) {
        AiModelListPicker(base=base, apiKey=if(retained) initial.key else token,
            onSelect={ model=it; message="" }, enabled=!busy)
    }
    Text("只填域名会自动补 /v1。联网测试仅发送内置样例，可能计费。",fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        listOf("voice" to "本地转写","text" to "测试文字","photo" to "测试图片").forEach { (mode,label) ->
            FormLink(onClick={ execute(mode) },enabled=!busy) { Text(label,fontSize=14.sp) }
        }
    }
    if(busy && task!="save") AiMotion(task)
    if(message.isNotEmpty()) Text(message,color=if(success) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,fontSize=14.sp)
    FormButton(onClick={ execute("save") },enabled=!busy,modifier=Modifier.fillMaxWidth()) { Text("保存设置") }

}

internal class VoiceMemo(private val context:Context) {
    private var mic:MediaRecorder?=null
    private var output:File?=null
    @Suppress("DEPRECATION")
    fun start() {
        val file=File.createTempFile("omni-voice-",".m4a",context.cacheDir)
        output=file
        try {
            val rec=if(android.os.Build.VERSION.SDK_INT>=31) MediaRecorder(context) else MediaRecorder()
            mic=rec
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44100)
            rec.setAudioEncodingBitRate(96000)
            rec.setOutputFile(file.path)
            rec.prepare()
            rec.start()
        } catch(e:Exception) { stop()?.delete(); throw e }
    }
    fun stop():File? {
        val rec=mic
        val file=output
        output=null
        mic=null
        val ok=rec!=null && runCatching { rec.stop() }.isSuccess
        runCatching { rec?.release() }
        if(ok && file!=null && file.length()>0) return file
        file?.delete()
        return null
    }
}

@Composable
private fun Review(draft:CaptureDraft,update:(CaptureDraft)->Unit) {
    if(draft.timed) { TimedReview(draft,update); return }
    val label=when(draft.kind) {
        "water" -> "饮水量（mL）"
        "weight" -> "体重（kg）"
        "pulse" -> "心率（次/分）"
        else -> "吃了什么"
    }
    if(draft.kind=="meal") MealType(draft.meal) { update(draft.copy(meal=it)) }
    FormField(draft.value,{ update(draft.copy(value=it.take(300),kcal=if(draft.energySource.isNotBlank()) "" else draft.kcal)) },Modifier.fillMaxWidth(),
        label=label,maxLines=4,keyboardOptions=KeyboardOptions(keyboardType=if(draft.kind=="meal") KeyboardType.Text else KeyboardType.Decimal))
    if(draft.kind=="meal") {
        FormField(draft.kcal,{ update(draft.copy(kcal=it,energySource="")) },Modifier.fillMaxWidth(),singleLine=true,
            label="估算热量（千卡，可留空）",keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
    }
    if(draft.kind=="meal") EnergyAssistant(draft.value,draft.kcal) { value,source ->
        update(draft.copy(kcal=value.toString(),energySource=source))
    }
    if(!draft.valid) Text("请检查记录名称和数值范围",color=MaterialTheme.colorScheme.error)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CaptureSheet(entry:String,date:LocalDate,dismiss:()->Unit,manual:()->Unit,
    commit:suspend (CaptureDraft,ByteArray?)->String?) {
    val ctx=LocalContext.current.applicationContext
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var config by remember { mutableStateOf<AiSettings?>(null) }
    var settings by rememberSaveable { mutableStateOf(entry=="settings") }
    var notice by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    var voice by remember { mutableStateOf<File?>(null) }
    var text by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf<CaptureDraft?>(null) }
    var recording by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var auto by rememberSaveable { mutableStateOf(true) }
    var cameraPath by rememberSaveable { mutableStateOf("") }
    val recorder=remember { VoiceMemo(ctx) }
    val defaultMeal=remember { when(LocalTime.now().hour) { in 5..10->"早餐";in 11..14->"午餐";in 17..21->"晚餐";else->"加餐" } }
    val c=MaterialTheme.colorScheme
    val scroll=rememberScrollState()
    LaunchedEffect(notice) { if(notice.isNotBlank()) { delay(100);scroll.animateScrollTo(scroll.maxValue) } }
    LaunchedEffect(Unit) { config=withContext(Dispatchers.IO) { AiPrefs.read(ctx) } }
    LaunchedEffect(settings,draft!=null) { scroll.scrollTo(0) }
    LaunchedEffect(busy) { if(busy.isNotEmpty()) scroll.scrollTo(0) }
    fun transcribe(file:File) {
        notice=""
        busy="voice"
        scope.launch {
            try {
                val spoken=OfflineSpeech.transcribe(ctx,file)
                ensureActive()
                text=listOf(text,spoken).filter { it.isNotBlank() }.joinToString("，")
                file.delete()
                voice=null
            } catch(e:TimeoutCancellationException) { notice="转写超时，可重试或重新录音" }
            catch(e:CancellationException) { throw e }
            catch(e:Exception) { notice=(e as? AiIssue)?.hint ?: "本地转写失败，可重试或重新录音" }
            finally { busy="" }
        }
    }
    fun stop() {
        if(!recording) return
        recording=false
        voice=recorder.stop()
        voice?.let { transcribe(it) } ?: run { notice="没有录到声音，请稍后再试" }
    }
    DisposableEffect(owner) {
        val obs=LifecycleEventObserver { _,event-> if(event==Lifecycle.Event.ON_STOP) stop() }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            recorder.stop()?.delete()
            voice?.delete()
        }
    }
    LaunchedEffect(recording) {
        if(recording) {
            seconds=0
            while(seconds<60) { delay(1000); seconds++ }
            stop()
        }
    }
    fun record() {
        try {
            recorder.start()
            voice?.delete(); voice=null; notice="";recording=true
        } catch(_:Exception) { notice="录音启动失败，请检查麦克风权限或占用情况" }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if(ok) record() else notice="未获得麦克风权限，仍可拍照或选图"
    }
    fun mic() {
        if(ContextCompat.checkSelfPermission(ctx,android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED) record()
        else permission.launch(android.Manifest.permission.RECORD_AUDIO)
    }
    fun load(uri:Uri,temp:File?=null) {
        busy="loading"
        scope.launch {
            try {
                photo=withContext(Dispatchers.IO) { photoBytes(ctx,uri) }
                notice=""
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { notice="无法读取照片，请重新选择" }
            finally { temp?.delete();busy="" }
        }
    }
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if(cameraPath.isNotEmpty()) {
            val file=File(cameraPath)
            cameraPath=""
            if(ok) load(Uri.fromFile(file),file) else file.delete()
        }
    }
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri->
        if(uri!=null && uri.scheme=="content") load(uri)
    }
    fun shoot() {
        try {
            val folder=File(ctx.cacheDir,"ai-camera").apply { mkdirs() }
            val file=File.createTempFile("shot-",".jpg",folder)
            cameraPath=file.path
            camera.launch(FileProvider.getUriForFile(ctx,ctx.packageName+".capture",file))
        } catch(_:Exception) {
            if(cameraPath.isNotEmpty()) File(cameraPath).delete()
            cameraPath=""
            notice="未能打开相机，可以从相册选取照片"
        }
    }
    LaunchedEffect(Unit) {
        if(auto) {
            auto=false
            when(entry) {
                "camera" -> shoot()
                "voice" -> mic()
            }
        }
    }
    fun recognize(v:AiSettings) {
        busy=if(photo!=null) "photo" else "text";notice=""
        scope.launch {
            try {
                draft=AiApi.parse(v,text,photo,defaultMeal,date)
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { notice=aiHint(e) }
            finally { busy="" }
        }
    }
    EntryPanel(dismiss,saving,keepTopGap=true) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(scroll).padding(horizontal=if(LocalMi.current) 2.dp else 20.dp).padding(bottom=18.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            val v=config
            val result=draft
            val locked=busy.isNotEmpty()||saving
            if(v==null) FormProgress(Modifier.fillMaxWidth())
            else if(settings) {
                AiConfig(v,{ if(entry=="settings") dismiss() else settings=false }) { new ->
                    config=new
                    if(entry=="settings") dismiss() else { settings=false;notice="" }
                }
                if(!LocalMi.current) FormLink(onClick={ if(entry=="settings") dismiss() else settings=false }) { Text("取消") }
            } else {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    val heading=if(result==null) "AI 速记" else "确认记录"
                    if(LocalMi.current) top.yukonga.miuix.kmp.basic.Text(heading,modifier=Modifier.weight(1f),
                        style=top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.title3)
                    else Text(heading,fontSize=25.sp,fontWeight=Bold,modifier=Modifier.weight(1f))
                    if(result==null) FormLink(enabled=!locked&&!recording,onClick={ settings=true }) { Text("API 设置") }
                    else FormLink(onClick={ draft=null },enabled=!saving) { Text("重新识别") }
                }
                if(result?.timed!=true) Text("记录日期  $date",fontSize=14.sp,color=c.onSurfaceVariant)
                if(busy.isEmpty() && (recording || photo==null)) {
                    CaptureArt(recording,!recording && (result!=null || text.isNotBlank()))
                }
                photo?.let { bytes ->
                    val image=remember(bytes) { BitmapFactory.decodeByteArray(bytes,0,bytes.size).asImageBitmap() }
                    Box {
                        Image(image,"待识别照片",modifier=Modifier.fillMaxWidth().height(162.dp).clip(continuousShape(22.dp)),contentScale=ContentScale.Crop)
                        if(result==null && !locked) FormLink(onClick={ photo=null },modifier=Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black.copy(.64f),CircleShape)) { Text("移除",color=Color.White) }
                    }
                }
                if(result!=null) {
                    Review(result) { draft=it }
                    if(!result.timed) Text(if(result.kind=="meal") "请核对食物和份量，热量仅为估算。" else "请核对识别结果和单位，仅保存确认后的数值。",fontSize=14.sp,color=c.onSurfaceVariant)
                    FormButton(onClick={
                        if(!saving) {
                            saving=true
                            scope.launch {
                                try {
                                    val error=commit(result,photo)
                                    if(error==null) dismiss() else notice=error
                                } finally { saving=false }
                            }
                        }
                    },enabled=result.valid&&!saving,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) { Text("确认保存") }
                } else if(busy.isNotEmpty()) {
                    if(busy=="loading") FormProgress(Modifier.fillMaxWidth()) else AiMotion(busy)
                } else {
                    if(!recording) {
                        val chooseCapture:(String)->Unit={ route ->
                            if(!locked) { if(route=="camera") shoot() else mic() }
                        }
                        if(LocalMi.current) MiCaptureActions(!locked,voice!=null,chooseCapture)
                        else MdQuickActions(!locked,voice!=null,chooseCapture)
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            FormLink(onClick={ picker.launch("image/*") },enabled=!locked) { Text("从相册选择") }
                            if(voice!=null) FormLink(onClick={ voice?.delete();voice=null },enabled=!locked) { Text("移除录音  ${seconds}s") }
                        }
                        voice?.let { file -> FormButton(onClick={ transcribe(file) },modifier=Modifier.fillMaxWidth()) { Text("重试本地转写") } }
                        FormField(text,{ text=it.take(3000) },Modifier.fillMaxWidth(),enabled=!locked,
                            shape=continuousShape(18.dp),maxLines=4,label="转写文字或补充说明")
                        FormButton(onClick={ if(v.base.isBlank()) settings=true else recognize(v) },
                            enabled=voice==null && (v.base.isBlank()||photo!=null||text.isNotBlank()),
                            modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)) {
                            Text(if(v.base.isBlank()) "配置 AI 接口" else "发送并识别",fontWeight=Bold,fontSize=16.sp)
                        }
                        if(!locked) Row {
                            if(photo!=null) FormLink(onClick={ draft=CaptureDraft("meal","餐食照片",defaultMeal) }) { Text("仅存餐食照片") }
                            FormLink(onClick=manual) { Text("手动补记一餐") }
                        }
                    } else {
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            Text("正在录音",fontSize=24.sp,fontWeight=Bold)
                            RollingTimer(seconds.toLong(),24.sp,c.onSurface)
                        }
                        Text("停止后在本机转写，录音不会上传。可以说「刚喝了 300 毫升水」。")
                        FormButton(onClick={ stop() },colors=ButtonDefaults.buttonColors(Color(0xffbc3052),Color.White),modifier=Modifier.fillMaxWidth().heightIn(min=54.dp)) { Text("停止录音") }
                    }
                }
                if(notice.isNotBlank()) Text(notice,color=c.error)
                if(!saving) FormLink(onClick=dismiss) { Text(if(locked) "取消识别" else "关闭") }
            }
        }
    }
}
