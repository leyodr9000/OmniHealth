package com.omnihealth.app

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.ContentScale

import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.omnihealth.app.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlin.math.*

@Composable
internal fun FocusTimer(title:String, seconds:Long, paused:Boolean, pending:Boolean, requestEnd:Boolean,
    cardBounds: Rect?, hide:()->Unit, pause:()->Unit, finish:()->Unit) {
    val mi = LocalMi.current
    val mint = if (mi) Color(0xffb7d3ff) else Color(0xffc6fb87)
    val deep = if (mi) Color(0xff101d35) else Color(0xff082923)
    val backgroundTop = if (mi) Color(0xff203f70) else Color(0xff104b42)
    val backgroundBottom = if (mi) Color(0xff091329) else Color(0xff061d1b)
    val glow = if (mi) Color(0xff315b91) else Color(0xff246955)
    val secondaryButton = if (mi) Color(0xff304a70) else Color(0xff285149)
    var confirm by rememberSaveable { mutableStateOf(requestEnd) }
    val reduceMotion = LocalReduceMotion.current
    val visibility = remember { MutableTransitionState(false) }
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(closing) {
        if (closing) {
            snapshotFlow { visibility.isIdle && !visibility.currentState }.first { it }
            hide()
        }
    }
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val gap = ((config.screenHeightDp - minOf(config.screenWidthDp,390) - 305) / 3).coerceIn(20,135).dp
    val sweep = remember { Animatable(seconds%60*6f) }
    LaunchedEffect(seconds, paused, reduceMotion) {
        val target = (seconds%60)*6f
        if (reduceMotion) sweep.snapTo(target)
        else {
            if(target < sweep.value) sweep.snapTo(0f)
            sweep.animateTo(target, tween(350))
        }
    }
    Dialog(onDismissRequest = { if (!closing) { if(confirm) confirm = false else { closing = true; visibility.targetState = false } } },
        properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        LaunchedEffect(Unit) { if (!closing) visibility.targetState = true }
        AnimatedVisibility(visibleState = visibility,
            enter = EnterTransition.None, exit = ExitTransition.None) {
        val progress by transition.animateFloat(
            transitionSpec = { tween(if (reduceMotion) 0 else 300, easing = FastOutSlowInEasing) },
            label = "workout-container") { state -> if (state == EnterExitState.Visible) 1f else 0f }
        var dialogOrigin by remember { mutableStateOf(Offset.Zero) }
        Box(Modifier.fillMaxSize().onGloballyPositioned { dialogOrigin = it.positionOnScreen() }) {
        fun containerBounds(size: Size): Rect {
            val card = cardBounds
            val left = (card?.left?.minus(dialogOrigin.x) ?: 0f) * (1f-progress)
            val top = (card?.top?.minus(dialogOrigin.y) ?: 0f) * (1f-progress)
            val width = (card?.width ?: size.width) * (1f-progress) + size.width * progress
            val height = (card?.height ?: size.height) * (1f-progress) + size.height * progress
            return Rect(left, top, left + width.coerceAtLeast(0f), top + height.coerceAtLeast(0f))
        }
        fun DrawScope.containerPath():Path {
            val bounds=containerBounds(size)
            val shape=continuousShape(26.dp * (1f-progress))
            val outline=shape.createOutline(bounds.size,layoutDirection,this) as Outline.Generic
            return outline.path.apply { translate(bounds.topLeft) }
        }
        Canvas(Modifier.matchParentSize()) {
            drawPath(containerPath(),Brush.verticalGradient(listOf(backgroundTop,deep,backgroundBottom)))
        }
        Column(Modifier.fillMaxSize().drawWithContent {
            clipPath(containerPath()) { this@drawWithContent.drawContent() }
        }.graphicsLayer { alpha = ((progress - .35f) / .65f).coerceIn(0f, 1f) }
            .safeDrawingPadding().verticalScroll(rememberScrollState()).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
                SportMark(title,mint,28)
                Text("  $title",color = Color.White,fontSize = 24.sp,fontWeight = Bold,modifier = Modifier.weight(1f))
                FormLink(onClick = { if (!closing) { closing = true; visibility.targetState = false } }) { Text("收起",color = mint,fontSize = 16.sp) }
            }
            Spacer(Modifier.height(gap))
            Box(Modifier.widthIn(max = 390.dp).fillMaxWidth().aspectRatio(1f),contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    val radius = size.minDimension/2
                    drawCircle(Brush.radialGradient(listOf(glow,Color.Transparent)),radius)
                    repeat(60) { i ->
                        rotate(i*6f) {
                            drawLine(if(i*6f <= sweep.value) mint else Color.White.copy(.27f),
                                Offset(center.x,2.dp.toPx()),Offset(center.x,if(i%5==0) 14.dp.toPx() else 7.dp.toPx()),
                                2.dp.toPx(),StrokeCap.Round)
                        }
                    }
                    val pad = 26.dp.toPx()
                    val bounds = Size(size.width-2*pad,size.height-2*pad)
                    val stroke = Stroke(width=8.dp.toPx(),cap=StrokeCap.Round)
                    drawArc(Color.White.copy(.09f),0f,360f,false,Offset(pad,pad),bounds,style=stroke)
                    drawArc(mint,-90f,sweep.value,false,Offset(pad,pad),bounds,style=stroke)
                    rotate(sweep.value) {
                        drawCircle(mint.copy(.22f),16.dp.toPx(),Offset(center.x,pad))
                        drawCircle(mint,7.dp.toPx(),Offset(center.x,pad))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedContent(targetState=paused,transitionSpec={
                        if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None else (fadeIn(MotionTokens.quick) + slideInVertically(tween(90)) { if(targetState) -it/3 else it/3 }) togetherWith
                            (fadeOut(MotionTokens.quick) + slideOutVertically(tween(90)) { if(targetState) it/3 else -it/3 })
                    },label="timer-status") { isPaused ->
                        Text(if(isPaused) "已暂停" else "计时中",color=mint,fontSize=16.sp)
                    }
                    RollingTimer(seconds,when {
                        seconds<3600 -> 52.sp
                        seconds<36000 -> 33.sp
                        else -> 29.sp
                    },Color.White)
                    Text("运动时长",color=Color.White.copy(.72f),fontSize=14.sp)
                }
            }
            Spacer(Modifier.height(gap))
            AnimatedContent(confirm, transitionSpec={
                if (reduceMotion) EnterTransition.None togetherWith ExitTransition.None
                else fadeIn(tween(160)) togetherWith fadeOut(tween(100))
            }, label="finish") { ending ->
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if(ending) "结束并保存本次训练？" else "收起页面后仍可在首页查看计时",color=Color.White.copy(.8f),fontSize=14.sp)
                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FormButton(onClick = { if (ending == confirm) { if(ending) confirm=false else pause() } },enabled=!pending && !closing && progress >= .99f && ending == confirm,
                            modifier=Modifier.weight(1f).heightIn(min=60.dp),colors=ButtonDefaults.buttonColors(mint,deep)) {
                            Text(if(ending) "返回" else if(paused) "继续训练" else "暂停训练",fontWeight=Bold,fontSize=16.sp)
                        }
                        FormButton(secondary=LocalMi.current,onClick = { if (ending == confirm) { if(ending) finish() else confirm=true } },enabled=!pending && !closing && progress >= .99f && ending == confirm,
                            modifier=Modifier.weight(1f).heightIn(min=60.dp),colors=ButtonDefaults.buttonColors(if(ending) Color(0xffffb8aa) else secondaryButton,if(ending) deep else Color.White)) {
                            Text(if(ending) "确认结束" else "结束训练",fontWeight=Bold,fontSize=16.sp)
                        }
                    }
                }
            }
        }
        }
        }
    }
}

@Composable
private fun WaterGauge(amount:Int) {
    val level by animateFloatAsState((amount/500f).coerceIn(0f,1f),spring(stiffness=110f))
    val phase = remember { Animatable(0f) }
    val moving = decorativeMotionAllowed()
    LaunchedEffect(moving) {
        if (moving) {
            phase.snapTo(0f)
            phase.animateTo(6.283185f, infiniteRepeatable(tween(4200,easing=LinearEasing)))
        }
    }
    Box(Modifier.fillMaxWidth().height(138.dp).clip(continuousShape(24.dp))
        .background(Brush.verticalGradient(listOf(Color(0xffeaf7ff),Color(0xffccecff)))),contentAlignment=Alignment.Center) {
        val wave = remember { Path() }
        Canvas(Modifier.matchParentSize()) {
            val angle = if (moving) phase.value else 0f
            for(i in 0..1) {
                wave.reset()
                val h = size.height*(1f-.88f*level+.045f*i)
                wave.moveTo(0f,size.height)
                repeat(81) { n ->
                    val t=n/80f
                    wave.lineTo(t*size.width,h+sin(t*7f+angle*(if(i==0) 1 else -1))*size.height*.056f*level)
                }
                wave.lineTo(size.width,size.height)
                wave.close()
                drawPath(wave,if(i==0) Color(0xff7fceff) else Color(0xff53b8fa))
            }
            repeat(9) { i ->
                val rise=(i*.35f+angle/6.283185f)%1f
                drawCircle(Color.White.copy(.55f*(1-rise)),(3+i%4).dp.toPx(),
                    Offset((.05f+i*.113f)*size.width,size.height*(1-rise*.72f*level)))
            }
        }
        AnimatedContent(amount,label="volume") { ml ->
            Text("$ml mL",color=Color(0xff063961),fontSize=34.sp,fontWeight=Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DrinkSheet(initial:HydrationEntry?, dismiss:()->Unit, save:(Int)->Unit) {
    var raw by rememberSaveable(initial?.id) { mutableStateOf((initial?.volumeMl ?: 250).toString()) }
    var custom by rememberSaveable { mutableStateOf(initial != null) }
    val amount=raw.toIntOrNull() ?: 0
    val valid=amount in 1..5000
    val c=MaterialTheme.colorScheme
    EntryPanel(dismiss) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(horizontal=if(LocalMi.current) 2.dp else 20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text(if(initial==null) "记饮水" else "编辑饮水",fontWeight=Bold,fontSize=23.sp)
            WaterGauge(amount)
            if(LocalMi.current) {
                val sizes=listOf(150,250,350,500)
                if(!custom) top.yukonga.miuix.kmp.basic.TabRow(sizes.map { it.toString() },sizes.indexOf(amount).coerceAtLeast(0),
                    onTabSelected={ index -> raw=sizes[index].toString() })
            } else Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf(150,250,350,500).forEach { ml ->
                    val active = ml == amount
                    Box(Modifier.weight(1f).clip(continuousShape(16.dp)).background(if(active) Color(0xff196bc7) else c.onSurface.copy(.06f))
                        .selectable(active) { raw=ml.toString();custom=false }.heightIn(min=52.dp),contentAlignment=Alignment.Center) {
                        Text("$ml",color=if(active) Color.White else c.onSurface,fontWeight=Bold,fontSize=17.sp)
                    }
                }
            }
            if(custom) FormField(raw,{ raw=it },label="自定义水量（mL）",
                singleLine=true,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),
                isError=!valid,modifier=Modifier.fillMaxWidth(),supportingText={ Text("可输入 1–5000 mL") })
            if(LocalMi.current) FormLink(onClick={
                if(custom && amount !in listOf(150,250,350,500)) raw="250"
                custom=!custom
            }) { Text(if(custom) "返回常用水量" else "自定义水量") }
            else if(!custom) FormLink(onClick={ custom=true }) { Text("自定义水量") }
            FormButton(onClick={ if(valid) save(amount) },enabled=valid,modifier=Modifier.fillMaxWidth().heightIn(min=54.dp),
                colors=ButtonDefaults.buttonColors(Color(0xff196bc7),Color.White)) {
                Text(if(valid) "保存  $amount mL" else "保存",fontWeight=Bold,fontSize=16.sp)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
internal fun MealPicture(meal:MealEntity,dao:MealPhotoAttachmentDao,store:MealPhotoFileStore) {
    val sample=if(meal.id<0) when(meal.title) {
        "鸡肉彩蔬沙拉" -> "sample-0.jpg"
        "香草烤土豆配蔬菜和面包" -> "sample-1.jpg"
        "莓果燕麦碗" -> "sample-2.jpg"
        else -> null
    } else null
    if(sample!=null) {
        val assets=androidx.compose.ui.platform.LocalContext.current.assets
        val image by produceState<android.graphics.Bitmap?>(null,sample) {
            value=withContext(Dispatchers.IO) { assets.open(sample).use { android.graphics.BitmapFactory.decodeStream(it) } }
        }
        MealImage(meal,image,image==null)
        return
    }
    val photos by remember(meal.id) { dao.observeForMeal(meal.id) }.collectAsState(initial=emptyList())
    val photo=photos.firstOrNull() ?: return
    key(photo.storageKey) {
        var loading by remember { mutableStateOf(true) }
        val bitmap by produceState<android.graphics.Bitmap?>(null,photo.storageKey) {
            value=withContext(Dispatchers.IO) {
                try {
                    if(store.verify(photo.storageKey,photo.byteLength,photo.sha256))
                        MealPhotoThumbnail.decode(store.getFile(photo.storageKey)) else null
                } catch(e:CancellationException) { throw e } catch(_:Exception) { null }
            }
            loading=false
        }
        MealImage(meal,bitmap,loading)
    }
}

@Composable
private fun MealImage(meal:MealEntity,image:android.graphics.Bitmap?,loading:Boolean) {
        var expanded by remember { mutableStateOf(false) }
        if(image!=null) {
            val pixels=remember(image) { image.asImageBitmap() }
            val source = datePressSource()
            Image(pixels,"${meal.title}的照片，点击放大",contentScale=ContentScale.Crop,
                modifier=Modifier.fillMaxWidth().height(195.dp).motionPress(source).clip(continuousShape(18.dp))
                    .clickable(interactionSource=source, indication=ripple()) { expanded=true })
            if(expanded) Dialog(onDismissRequest={ expanded=false },properties=DialogProperties(usePlatformDefaultWidth=false)) {
                Box(Modifier.fillMaxSize().background(Color.Black).clickable { expanded=false },contentAlignment=Alignment.Center) {
                    Image(pixels,meal.title,modifier=Modifier.fillMaxWidth())
                    FormLink(onClick={ expanded=false },modifier=Modifier.align(Alignment.TopEnd).padding(20.dp)) { Text("关闭",color=Color.White) }
                }
            }
        } else if(loading) FormProgress(Modifier.fillMaxWidth())
        else Text("暂时无法显示照片",color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun MealLine(meal:MealEntity,time:String,dao:MealPhotoAttachmentDao,store:MealPhotoFileStore,preview:Boolean=false,edit:()->Unit={},actions:@Composable RowScope.()->Unit) {
    val c = MaterialTheme.colorScheme
    val mi = LocalMi.current
    val reduceMotion = LocalReduceMotion.current
    val tone = mealTone(meal.mealType)
    var expanded by rememberSaveable(meal.id) { mutableStateOf(false) }
    var canExpand by remember(meal.id, meal.title) { mutableStateOf(false) }
    TimelineRail(time,tone,"饮食") {
        Surface(
            modifier=Modifier.fillMaxWidth(),
            shape=continuousShape(if(mi) 18.dp else 22.dp),
            color=if(mi) c.surface else c.surfaceContainerHigh,
            border=if(mi) BorderStroke(1.dp,c.onSurface.copy(alpha=.06f)) else null
        ) {
            Column(
                Modifier.then(if(reduceMotion) Modifier else Modifier.animateContentSize(tween(210)))
                    .padding(horizontal=14.dp,vertical=12.dp),
                verticalArrangement=Arrangement.spacedBy(8.dp)
            ) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(tone.copy(.13f),if(mi) CircleShape else continuousShape(13.dp)),contentAlignment=Alignment.Center) {
                        MealArt(meal.mealType,Modifier.size(34.dp))
                    }
                    Text(meal.mealType, modifier=Modifier.weight(1f).padding(start=8.dp),
                        fontWeight=Bold, fontSize=14.sp, maxLines=1, overflow=TextOverflow.Ellipsis)
                    if(!preview) actions() else meal.caloriesKcal?.let {
                        Row(Modifier.background(tone.copy(.14f),CircleShape).padding(horizontal=8.dp,vertical=4.dp),
                            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                            if(mi) Mark("热量",tone,14)
                            Text((if(meal.note.startsWith("AI 估算")) "AI 约 " else "")+"$it 千卡",
                                color=c.onSurface, fontWeight=Bold, fontSize=13.sp, maxLines=1)
                        }
                    }
                }
                Text(meal.title, fontWeight=Bold, fontSize=17.sp, lineHeight=23.sp,
                    maxLines=if(expanded || preview) Int.MAX_VALUE else 3, overflow=TextOverflow.Ellipsis,
                    onTextLayout={ if(!expanded && !preview) canExpand=it.hasVisualOverflow })
                if(!preview && canExpand) {
                    FormLink(onClick={ expanded=!expanded }) {
                        Text(if(expanded) "收起" else "展开全文",fontSize=13.sp)
                    }
                }
                if(!preview) {
                    MealEnergyLink(meal,edit)
                }
                MealPicture(meal,dao,store)
            }
        }
    }
}

internal val homeBlocks = listOf("步数","饮食与饮水","运动","身体与状态")

@Composable
internal fun CardOrder(order:List<Int>,change:(List<Int>)->Unit) {
    Panel {
        Text("首页卡片顺序",fontSize=18.sp,fontWeight=Bold)
        Text("拖动左侧手柄调整顺序",fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
        ReorderRows(order,change)
        FormLink(onClick={ change(homeBlocks.indices.toList()) }) { Text("恢复默认顺序") }
    }
}









