package com.omnihealth.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.omnihealth.app.domain.formatTrainingDuration

@Composable
internal fun RollingTimer(seconds:Long, size:TextUnit, color:Color, modifier:Modifier=Modifier) {
    val value=remember(seconds) { formatTrainingDuration(seconds) }
    val reduced=LocalReduceMotion.current
    val style=MaterialTheme.typography.displayMedium.copy(
        fontSize=size, lineHeight=size*1.15f, fontWeight=FontWeight.Bold,
        fontFeatureSettings="tnum", letterSpacing=0.sp, background=Color.Transparent
    )
    val measurer=rememberTextMeasurer(cacheSize=12)
    val density=LocalDensity.current
    val zero=value.first()-value.first().digitToInt()
    val numerals=remember(zero) {
        (0..9).map { zero+it }
    }
    val glyphs=remember(measurer,style,density,numerals) {
        (numerals+':').associateWith {
            measurer.measure(it.toString(),style,overflow=TextOverflow.Visible,softWrap=false)
        }
    }
    val digitWidth=numerals.maxOf { glyphs.getValue(it).size.width }
    val colonWidth=glyphs.getValue(':').size.width
    val height=glyphs.values.maxOf { it.size.height }
    val width=value.sumOf { if(it==':') colonWidth else digitWidth }
    val progress=remember { Animatable(1f) }
    var previous by remember { mutableStateOf(value) }
    var current by remember { mutableStateOf(value) }
    LaunchedEffect(value,reduced) {
        val old=current
        val roll=!reduced && old!=value
        progress.snapTo(if(roll) 0f else 1f)
        previous=if(roll) old else value
        current=value
        if(roll) progress.animateTo(1f,tween(285,easing=FastOutSlowInEasing))
    }

    Canvas(modifier.clearAndSetSemantics { text=AnnotatedString(value) }
        .size(with(density) { width.toDp() },with(density) { height.toDp() })) {
        val from=if(current!=value) current else previous
        val t=when { reduced -> 1f; current!=value -> 0f; else -> progress.value }
        val em=style.fontSize.toPx()
        val yCenter=height*.5f
        var x=0f
        // One transparent drawing surface. Only the changing glyphs move, with no cell clipping.
        fun glyph(char:Char,cx:Float,travel:Float) {
            val distance=kotlin.math.abs(travel)
            if(distance>=1f) return
            val layout=glyphs.getValue(char)
            val y=yCenter+travel*em*.58f
            val origin=Offset(cx-layout.size.width*.5f,y-layout.size.height*.5f)
            if(distance==0f) {
                drawText(layout,color=color,topLeft=origin)
            } else {
                // Shorten the face as it turns away, and disappear before reaching the edge.
                val opacity=1f-distance*distance*(3f-2f*distance)
                scale(1f-.06f*distance,1f-.62f*distance,pivot=Offset(cx,y)) {
                    drawText(layout,color=color.copy(alpha=color.alpha*opacity),topLeft=origin)
                }
            }
        }
        value.forEachIndexed { i,char ->
            val cell=if(char==':') colonWidth else digitWidth
            val cx=x+cell*.5f
            val old=from.getOrNull(from.length-value.length+i)
            if(t<1f && char!=':' && old!=null && old!=':' && old!=char) {
                glyph(old,cx,-t)
                glyph(char,cx,1f-t)
            } else glyph(char,cx,0f)
            x+=cell
        }
    }
}


