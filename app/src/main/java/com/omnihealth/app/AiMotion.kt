package com.omnihealth.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

@Composable
internal fun CaptureArt(recording:Boolean,ready:Boolean) {
    val mi=LocalMi.current
    val dark=isSystemInDarkTheme()
    val moving=decorativeMotionAllowed()
    val animation=if(moving) rememberInfiniteTransition(label="capture-art").animateFloat(
        0f,1f,infiniteRepeatable(tween(1900,easing=LinearEasing),RepeatMode.Restart),label="capture-art-phase"
    ) else null
    val bg=when {
        mi && dark -> Color(0xff1d293b)
        mi -> Color(0xffedf3ff)
        dark -> Color(0xff172e2a)
        else -> Color(0xffe8f7ef)
    }
    val ink=when {
        mi && dark -> Color(0xffa9c8ff)
        mi -> Color(0xff426da9)
        dark -> Color(0xffa5ebca)
        else -> Color(0xff267457)
    }
    val plate=if(dark) Color(0xff293b37) else Color(0xfffffff9)
    val orange=if(mi) Color(0xffd7a66b) else Color(0xffffa55f)
    val leaf=if(mi) Color(0xff82a991) else Color(0xff6cc58e)
    Canvas(Modifier.fillMaxWidth().height(116.dp).clip(continuousShape(if(mi) 20.dp else 26.dp)).background(bg)) {
        val phase=animation?.value ?: .35f
        val w=size.width;val h=size.height
        val frameL=w*.09f;val frameR=w*.59f;val frameT=h*.16f;val frameB=h*.84f
        // soft layered backdrop and camera body
        drawCircle(ink.copy(alpha=if(dark) .07f else .08f),h*.46f,Offset(w*.31f,h*.54f))
        drawRoundRect(ink.copy(alpha=if(mi) .16f else .2f),Offset(frameL,frameT),androidx.compose.ui.geometry.Size(frameR-frameL,frameB-frameT),androidx.compose.ui.geometry.CornerRadius(15.dp.toPx()))
        drawRoundRect(if(dark) Color(0xff202c29) else Color(0xfff9fff9),Offset(frameL+3.dp.toPx(),frameT+3.dp.toPx()),androidx.compose.ui.geometry.Size(frameR-frameL-6.dp.toPx(),frameB-frameT-6.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(12.dp.toPx()))
        // camera finder and lens detail
        drawRoundRect(ink,Offset(frameL+10.dp.toPx(),frameT-4.dp.toPx()),androidx.compose.ui.geometry.Size(18.dp.toPx(),7.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()))
        val cx=(frameL+frameR)*.5f;val cy=(frameT+frameB)*.51f
        drawCircle(ink.copy(alpha=.14f),h*.245f,Offset(cx,cy))
        drawCircle(ink.copy(alpha=.5f),h*.205f,Offset(cx,cy),style=Stroke(1.dp.toPx()))
        drawCircle(plate,h*.173f,Offset(cx,cy))
        drawCircle(orange,h*.061f,Offset(cx-12.dp.toPx(),cy-4.dp.toPx()))
        drawCircle(leaf,h*.052f,Offset(cx+8.dp.toPx(),cy-9.dp.toPx()))
        drawCircle(orange.copy(alpha=.86f),h*.044f,Offset(cx+13.dp.toPx(),cy+10.dp.toPx()))
        drawCircle(leaf.copy(alpha=.82f),h*.037f,Offset(cx-5.dp.toPx(),cy+13.dp.toPx()))
        if(!recording && !ready && moving) {
            val y=cy+cos(phase*2*PI).toFloat()*h*.24f
            drawLine(ink.copy(.38f),Offset(cx-h*.31f,y),Offset(cx+h*.31f,y),1.5.dp.toPx(),StrokeCap.Round)
        }
        // floating microphone and music-like sparkles
        val mx=w*.77f;val my=h*.48f+(if(moving) sin(phase*2*PI).toFloat()*2.dp.toPx() else 0f)
        drawCircle(ink.copy(alpha=.12f),h*.28f,Offset(mx,my))
        val mic=if(recording) Color(0xffdd6981) else ink
        drawRoundRect(mic,Offset(mx-5.dp.toPx(),my-15.dp.toPx()),androidx.compose.ui.geometry.Size(10.dp.toPx(),21.dp.toPx()),androidx.compose.ui.geometry.CornerRadius(6.dp.toPx()))
        drawArc(mic,0f,180f,false,Offset(mx-10.dp.toPx(),my-9.dp.toPx()),androidx.compose.ui.geometry.Size(20.dp.toPx(),19.dp.toPx()),style=Stroke(2.dp.toPx(),cap=StrokeCap.Round))
        drawLine(mic,Offset(mx,my+10.dp.toPx()),Offset(mx,my+16.dp.toPx()),2.dp.toPx(),cap=StrokeCap.Round)
        drawLine(mic,Offset(mx-5.dp.toPx(),my+16.dp.toPx()),Offset(mx+5.dp.toPx(),my+16.dp.toPx()),2.dp.toPx(),cap=StrokeCap.Round)
        for(i in 0..2) {
            val sx=w*(.9f+i*.025f);val sy=h*(.25f+i*.17f)
            val pulse=if(moving) .65f+.35f*abs(sin(phase*2*PI+i)).toFloat() else .72f
            val r=(if(i==1) 4.dp else 2.5.dp).toPx()
            drawLine(orange.copy(alpha=pulse),Offset(sx-r,sy),Offset(sx+r,sy),1.6.dp.toPx(),cap=StrokeCap.Round)
            drawLine(orange.copy(alpha=pulse),Offset(sx,sy-r),Offset(sx,sy+r),1.6.dp.toPx(),cap=StrokeCap.Round)
        }
        if(recording) {
            val waveCenter=Offset(w*.77f,h*.88f)
            for(i in 0..8) {
                val x=waveCenter.x+(i-4)*3.dp.toPx()
                val env=sin(PI*(i+1)/10).toFloat()
                val amp=if(moving) .35f+.65f*abs(sin(phase*2*PI+i*.7f)).toFloat() else .45f
                val hh=(3.dp.toPx()+7.dp.toPx()*env*amp)
                drawLine(mic.copy(alpha=.82f),Offset(x,waveCenter.y-hh),Offset(x,waveCenter.y+hh),2.dp.toPx(),cap=StrokeCap.Round)
            }
        }
        if(ready) {
            val bx=w*.92f;val by=h*.78f
            drawCircle(if(dark) Color(0xff64d5ad) else Color(0xff2b9a70),10.dp.toPx(),Offset(bx,by))
            drawLine(Color.White,Offset(bx-4.dp.toPx(),by),Offset(bx-1.dp.toPx(),by+3.dp.toPx()),2.dp.toPx(),cap=StrokeCap.Round)
            drawLine(Color.White,Offset(bx-1.dp.toPx(),by+3.dp.toPx()),Offset(bx+4.dp.toPx(),by-3.dp.toPx()),2.dp.toPx(),cap=StrokeCap.Round)
        }
    }
}

@Composable
internal fun AiMotion(kind: String, modifier: Modifier = Modifier) {
    val reduce = LocalReduceMotion.current
    val mi = LocalMi.current
    val dark = isSystemInDarkTheme()
    val c = MaterialTheme.colorScheme
    val phase = if(reduce) null else rememberInfiniteTransition(label = "ai-motion").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "ai-motion-phase"
    )
    val accent = when (kind) {
        "photo" -> if (dark) Color(0xffa9e889) else Color(0xff39825d)
        "voice" -> if (dark) Color(0xff8ee1d1) else Color(0xff168c7a)
        else -> if (dark) Color(0xffffc586) else Color(0xffa9662f)
    }
    val wash = if (dark) c.surfaceVariant.copy(alpha = .42f) else accent.copy(alpha = .075f)
    val title = when (kind) { "photo" -> "正在分析图片"; "voice" -> "正在本地转写"; else -> "正在整理记录" }
    val subtitle = when (kind) {
        "photo" -> "提取食物或读数"
        "voice" -> "录音不会上传"
        else -> "稍后请核对结果"
    }
    Row(modifier.fillMaxWidth().height(100.dp).clip(continuousShape(if (mi) 18.dp else 22.dp)).background(wash),
        verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val p=phase?.value ?: .42f
            val w = size.width
            val h = size.height
            when (kind) {
                "photo" -> {
                    val left=w*.2f; val right=w*.8f; val top=h*.22f; val bottom=h*.78f
                    val corner=w*.13f
                    listOf(Offset(left,top) to 1f, Offset(right,top) to 2f, Offset(left,bottom) to 3f, Offset(right,bottom) to 4f).forEach { (o,_) ->
                        val sx=if(o.x==left) 1f else -1f; val sy=if(o.y==top) 1f else -1f
                        drawLine(accent,o,Offset(o.x+sx*corner,o.y),3.dp.toPx(),cap=StrokeCap.Round)
                        drawLine(accent,o,Offset(o.x,o.y+sy*corner),3.dp.toPx(),cap=StrokeCap.Round)
                    }
                    val x=left+(right-left)*(.5f-.5f*cos(p*2*PI).toFloat())
                    drawLine(Brush.horizontalGradient(listOf(Color.Transparent,accent.copy(alpha=.9f),Color.Transparent),x-18.dp.toPx(),x+18.dp.toPx()),Offset(x,top+5.dp.toPx()),Offset(x,bottom-5.dp.toPx()),2.dp.toPx())
                    drawCircle(accent.copy(alpha=.18f),w*.18f,Offset(w*.5f,h*.5f))
                }
                "voice" -> {
                    val bars=25
                    for(i in 0 until bars) {
                        val x=w*(.1f+i*.8f/(bars-1))
                        val envelope=sin(PI*(i+1)/(bars+1)).toFloat()
                        val wave=if(reduce) .35f else (.18f+.82f*abs(sin(i*.63f+p*2*PI)).toFloat())
                        val half=h*.34f*envelope*wave
                        drawLine(accent.copy(alpha=.42f+.58f*envelope),Offset(x,h*.5f-half),Offset(x,h*.5f+half),2.dp.toPx(),cap=StrokeCap.Round)
                    }
                    drawCircle(accent.copy(alpha=.12f),h*.36f,Offset(w*.5f,h*.5f),style=Stroke(1.dp.toPx()))
                }
                else -> {
                    val pts=listOf(.18f to .62f,.34f to .38f,.49f to .56f,.65f to .3f,.81f to .48f)
                    val sway=if(reduce) 0f else sin(p*2*PI).toFloat()
                    for((i,pt) in pts.withIndex()) {
                        val x=w*pt.first
                        val y=h*pt.second+sway*sin(i*1.7f)*h*.045f
                        val radius=(if(i==2) 4.2f else 3f).dp.toPx()
                        drawCircle(accent.copy(alpha=.18f),radius*2.8f,Offset(x,y))
                        drawCircle(accent.copy(alpha=if(i==2) 1f else .68f),radius,Offset(x,y))
                        if(i>0) {
                            val prev=pts[i-1]
                            drawLine(Brush.horizontalGradient(listOf(accent.copy(alpha=.12f),accent.copy(alpha=.42f))),Offset(w*prev.first,h*prev.second+sway*sin((i-1)*1.7f)*h*.045f),Offset(x,y),1.dp.toPx())
                        }
                    }
                    val sparkleX=w*(.5f+.28f*cos(p*2*PI)).toFloat()
                    drawCircle(accent.copy(alpha=if(reduce) .45f else .3f+.7f*abs(sin(p*2*PI)).toFloat()),2.dp.toPx(),Offset(sparkleX,h*.22f))
                }
            }
        }
        Column(Modifier.weight(1.35f).padding(start=8.dp,end=16.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(title,color=c.onSurface,fontSize=15.sp,lineHeight=19.sp)
            Text(subtitle,color=c.onSurfaceVariant,fontSize=12.sp,lineHeight=16.sp)
        }
    }
}
