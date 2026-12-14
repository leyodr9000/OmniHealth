package com.omnihealth.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal val LocalStyleOrigin = staticCompositionLocalOf<(Offset)->Unit> { {} }

// Only the old pixels survive a switch. There is one live screen and one set of data collectors.
@Composable
internal fun ThemeReveal(enabled:Boolean, change:()->Unit, content:@Composable (()->Unit)->Unit) {
    val reduce by rememberSystemReduceMotion()
    val scope=rememberCoroutineScope()
    val layer=rememberGraphicsLayer()
    val progress=remember { Animatable(0f) }
    var old by remember { mutableStateOf<ImageBitmap?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var root by remember { mutableStateOf(Offset.Zero) }
    var switching by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(change)
    val switch:()->Unit={
        if(!switching) {
            if(reduce || !enabled) latest()
            else {
                switching=true
                scope.launch {
                    try {
                        progress.snapTo(0f)
                        old=try { layer.toImageBitmap() }
                        catch(cancel:CancellationException) { throw cancel }
                        catch(_:Exception) { null }
                        latest()
                        if(old!=null) {
                            withFrameNanos { }
                            progress.animateTo(1f,tween(430,easing=FastOutSlowInEasing))
                        }
                    } finally { old=null; switching=false }
                }
            }
        }
    }
    LaunchedEffect(enabled) { if(!enabled) old=null }
    CompositionLocalProvider(LocalStyleOrigin provides { origin=it-root }) {
        Box(Modifier.fillMaxSize().onGloballyPositioned { root=it.positionInRoot() }
            .drawWithContent {
                if(enabled && !reduce && old==null) {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                } else drawContent()
                if(enabled && !reduce) old?.let { frame ->
                    val radius=Offset(maxOf(origin.x,size.width-origin.x),maxOf(origin.y,size.height-origin.y)).getDistance()
                    val hole=Path().apply { addOval(Rect(origin,radius*progress.value)) }
                    clipPath(hole,ClipOp.Difference) { drawImage(frame) }
                }
            }) { content(switch) }
    }
}
