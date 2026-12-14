package com.omnihealth.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.*

@Composable
internal fun MdTitle(label:String,modifier:Modifier=Modifier) {
    val c=MaterialTheme.colorScheme
    Row(modifier,verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(38.dp),contentAlignment=Alignment.Center) {
            Canvas(Modifier.matchParentSize()) {
                repeat(10) { rotate(36f*it) {
                    drawCircle(c.primary,size.width*.19f,Offset(center.x,size.height*.19f))
                } }
                drawCircle(c.primary,size.width*.414f)
            }
            Mark(when(label) {
                "今天","日览","早上好","中午好","下午好","晚上好" -> "心率"
                else -> label
            },c.onPrimary,21)
        }
        Text(label,color=c.onBackground,fontSize=if(label.endsWith("好")) 26.sp else 28.sp,lineHeight=36.sp,fontWeight=Bold,maxLines=1)
    }
}

@Composable
internal fun MdQuickActions(enabled:Boolean=true,retry:Boolean=false,open:(String)->Unit) {
    val dark=isSystemInDarkTheme()
    val reduce=LocalReduceMotion.current
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        repeat(2) { index ->
            val first=index==0
            val interaction=remember { MutableInteractionSource() }
            val down by interaction.collectIsPressedAsState()
            val corner by animateDpAsState(if(down && !reduce) 20.dp else 9.dp,spring(.72f,600f),label="capture-corner")
            val scale by animateFloatAsState(if(down && !reduce) .965f else 1f,spring(.72f,600f),label="capture-scale")
            val outer=22.dp
            val bg=when {
                first && dark -> Color(0xff94eccb)
                first -> Color(0xff006854)
                dark -> Color(0xff204b46)
                else -> Color(0xffd5f3e8)
            }
            val ink=when {
                first && dark -> Color(0xff00382a)
                first -> Color.White
                dark -> Color(0xffc1f4e2)
                else -> Color(0xff0d4c42)
            }
            Surface(enabled=enabled,onClick={open(if(first) "camera" else "voice")},
                modifier=Modifier.weight(1f).fillMaxHeight().graphicsLayer { scaleX=scale;scaleY=scale },interactionSource=interaction,
                shape=if(first) continuousShape(outer,corner,corner,outer) else continuousShape(corner,outer,outer,corner),
                color=bg,contentColor=ink) {
                Column(Modifier.padding(horizontal=15.dp,vertical=13.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                        Mark(if(first) "拍照" else "录音",ink,26)
                        Mark("后一天",ink.copy(.7f),16)
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(if(first) "拍照识别" else if(retry) "重新录音" else "语音速记",fontWeight=Bold,fontSize=16.sp)
                    Text(if(first) "识别餐食与份量" else "本机转写 · 60 秒",fontSize=12.sp,lineHeight=16.sp,color=ink.copy(.83f))
                }
            }
        }
    }
}

@Composable
internal fun MdSetting(title:String,open:Boolean,onClick:()->Unit) {
    val c=MaterialTheme.colorScheme
    val ai=title.startsWith("AI")
    val (icon,detail)=when {
        ai -> "录音" to "API 地址、密钥与模型"
        title.startsWith("自定义") -> "今天" to "调整首页卡片顺序"
        title.startsWith("健康") -> "心率" to "Health Connect"
        else -> "备份" to "导出或恢复记录和照片"
    }
    val rotation by animateFloatAsState(if(ai) 0f else if(open) -90f else 90f,label="expand")
    Surface(onClick=onClick,modifier=Modifier.fillMaxWidth(),shape=continuousShape(24.dp),
        color=if(ai) c.primaryContainer else c.surface) {
        Row(Modifier.padding(horizontal=16.dp,vertical=13.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            val tint=when(icon) {
                "今天" -> Color(0xff4785eb)
                "心率" -> Color(0xffea5578)
                else -> c.primary
            }
            Box(Modifier.size(42.dp).background(if(ai) c.primary else tint.copy(.14f),continuousShape(if(ai) 22.dp else 15.dp)),
                contentAlignment=Alignment.Center) { Mark(icon,if(ai) c.onPrimary else tint) }
            Column(Modifier.weight(1f)) {
                Text(if(ai) "AI 速记" else title.substringBefore("  ·"),fontWeight=Bold,fontSize=16.sp,color=c.onSurface)
                Text(detail,fontSize=13.sp,lineHeight=19.sp,color=c.onSurfaceVariant)
            }
            Box(Modifier.graphicsLayer { rotationZ=rotation }) { Mark("后一天",c.onSurfaceVariant,20) }
        }
    }
}
