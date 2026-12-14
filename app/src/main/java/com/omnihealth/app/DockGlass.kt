package com.omnihealth.app

import android.os.Build
import androidx.compose.foundation.background
import androidx.annotation.RequiresApi
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.dp

internal class DockBackdrop(val layer:GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberDockBackdrop(enabled:Boolean):DockBackdrop? {
    if(!enabled || Build.VERSION.SDK_INT<31) return null
    val layer=rememberGraphicsLayer()
    return remember(layer) { DockBackdrop(layer) }
}

internal fun Modifier.recordBackdrop(source:DockBackdrop?):Modifier {
    if(source==null) return this
    return onGloballyPositioned { source.origin=it.positionInRoot() }.drawWithContent {
        source.layer.record { this@drawWithContent.drawContent() }
        drawLayer(source.layer)
    }
}

@Composable
internal fun Modifier.dockGlass(source:DockBackdrop?,night:Boolean):Modifier {
    val base=if(night) Color(0xff24262b) else Color.White
    if(source==null || Build.VERSION.SDK_INT<31) return background(base.copy(.94f))
    var origin by remember { mutableStateOf(Offset.Zero) }
    val lens=rememberGraphicsLayer()
    return onGloballyPositioned { origin=it.positionInRoot() }.drawWithCache {
        val blur=android.graphics.RenderEffect.createBlurEffect(6.dp.toPx(),6.dp.toPx(),android.graphics.Shader.TileMode.CLAMP)
        val effect=if(Build.VERSION.SDK_INT>=33) runCatching { refract(size,blur) }.getOrDefault(blur) else blur
        lens.renderEffect=effect.asComposeRenderEffect()
        val glaze=Brush.verticalGradient(listOf(base.copy(if(night) .82f else .76f),
            base.copy(if(night) .66f else .56f),base.copy(if(night) .77f else .69f)))
        onDrawBehind {
            val offset=source.origin-origin
            lens.record {
                translate(offset.x,offset.y) { drawLayer(source.layer) }
            }
            drawLayer(lens)
            drawRect(glaze)
        }
    }
}

@RequiresApi(33)
private fun refract(size:Size,blur:android.graphics.RenderEffect):android.graphics.RenderEffect {
    val shader=android.graphics.RuntimeShader("""
        uniform shader scene;
        uniform float2 extent;
        half4 main(float2 p) {
            float r = extent.y * 0.5;
            float2 q = p - float2(clamp(p.x,r,extent.x-r),r);
            float edge = smoothstep(0.54,1.0,length(q)/r);
            float2 samplePos = p - q * (0.19 * edge * edge);
            return scene.eval(samplePos);
        }
    """)
    shader.setFloatUniform("extent",size.width,size.height)
    return android.graphics.RenderEffect.createChainEffect(
        android.graphics.RenderEffect.createRuntimeShaderEffect(shader,"scene"),blur)
}
