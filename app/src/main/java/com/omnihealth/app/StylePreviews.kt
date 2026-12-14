package com.omnihealth.app

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
internal fun StylePreviews(mi:Boolean, toggle:()->Unit) {
    val c=MaterialTheme.colorScheme
    val dark=isSystemInDarkTheme()
    Row(Modifier.fillMaxWidth().selectableGroup(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
        listOf("Material 3","Miuix").forEachIndexed { index,label ->
            val xiaomi=index==1
            val active=mi==xiaomi
            var center by remember { mutableStateOf(Offset.Zero) }
            val setOrigin=LocalStyleOrigin.current
            val tint=if(xiaomi) Color(0xff3684ff) else Color(0xff008768)
            val shape=continuousShape(if(mi) 16.dp else 22.dp)
            val source=remember { MutableInteractionSource() }
            Column(Modifier.weight(1f).onGloballyPositioned { center=it.boundsInRoot().center }.motionPress(source,MotionTokens.buttonTapScale)
                .clip(shape).background(if(active) tint.copy(.12f) else c.onSurface.copy(.05f))
                .border(if(active) 2.dp else 1.dp,if(active) tint else c.onSurface.copy(.08f),shape)
                .selectable(active,interactionSource=source,indication=LocalIndication.current,role=Role.RadioButton) {
                    if(!active) { setOrigin(center); toggle() }
                }.padding(horizontal=12.dp,vertical=10.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                    val w=size.width
                    val h=size.height
                    val bg=if(dark) Color(0xff25292e) else Color.White
                    fun pill(ink:Color,x:Float,y:Float,width:Float,height:Float,r:Float) {
                        drawRoundRect(ink,Offset(x*w,y*h),Size(width*w,height*h),CornerRadius(r*h))
                    }
                    if(xiaomi) {
                        pill(tint,0f,0f,1f,.55f,.16f)
                        pill(Color.White,.08f,.14f,.26f,.09f,.05f)
                        pill(Color.White.copy(.55f),.08f,.31f,.39f,.06f,.03f)
                        drawCircle(Color.White.copy(.27f),h*.17f,Offset(w*.82f,h*.275f),style=Stroke(h*.055f))
                        drawArc(Color.White,-90f,230f,false,Offset(w*.82f-h*.17f,h*.105f),Size(h*.34f,h*.34f),style=Stroke(h*.055f,cap=StrokeCap.Round))
                        pill(bg,0f,.62f,1f,.38f,.14f)
                        listOf(Color(0xffff9a35),tint).forEachIndexed { i,ink ->
                            drawCircle(ink,h*.095f,Offset(w*(.12f+i*.46f),h*.81f))
                            pill(c.onSurface.copy(.28f),.20f+i*.46f,.77f,.20f,.08f,.04f)
                        }
                    } else {
                        pill(bg,0f,0f,.49f,1f,.23f)
                        val center=Offset(w*.245f,h*.49f)
                        drawCircle(tint.copy(.2f),h*.32f,center,style=Stroke(h*.10f))
                        drawArc(tint,-90f,265f,false,center-Offset(h*.32f,h*.32f),Size(h*.64f,h*.64f),style=Stroke(h*.10f,cap=StrokeCap.Round))
                        drawCircle(Color(0xffffa643),h*.10f,center)
                        pill(tint,.53f,0f,.47f,.45f,.22f)
                        pill(Color.White.copy(.9f),.62f,.18f,.28f,.09f,.05f)
                        pill(Color(0xffb8daa0),.53f,.54f,.47f,.46f,.12f)
                        repeat(4) { i -> pill(Color(0xff377256),.61f+i*.086f,.82f-i*.05f,.047f,.09f+i*.05f,.025f) }
                    }
                }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(label,Modifier.weight(1f),fontSize=14.sp,fontWeight=if(active) FontWeight.Bold else null,color=c.onSurface)
                    Canvas(Modifier.size(17.dp)) {
                        if(active) {
                            if(!mi) drawCircle(tint)
                            drawLine(if(mi) tint else Color.White,Offset(size.width*.26f,size.height*.5f),Offset(size.width*.44f,size.height*.68f),2.dp.toPx(),StrokeCap.Round)
                            drawLine(if(mi) tint else Color.White,Offset(size.width*.44f,size.height*.68f),Offset(size.width*.75f,size.height*.32f),2.dp.toPx(),StrokeCap.Round)
                        } else if(!mi) drawCircle(c.onSurface.copy(.25f),size.width*.43f,style=Stroke(1.5.dp.toPx()))
                    }
                }
            }
        }
    }
}

@Composable
internal fun StyleHeading() {
    Box(Modifier.fillMaxWidth().heightIn(min=30.dp),contentAlignment=Alignment.CenterStart) {
        Text("界面风格",fontSize=17.sp,lineHeight=24.sp,fontWeight=FontWeight.SemiBold)
    }
}
