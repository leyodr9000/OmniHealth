package com.omnihealth.app

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Shapes
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.min

// Generic paths keep the outline identical for drawing, clipping and shadows,
// independently of any system modifications to Android round-rect rendering.
internal fun continuousShape(
    topStart:Dp, topEnd:Dp=topStart, bottomEnd:Dp=topStart, bottomStart:Dp=topStart
):CornerBasedShape = ContinuousCorners(CornerSize(topStart),CornerSize(topEnd),CornerSize(bottomEnd),CornerSize(bottomStart))

internal val healthShapes=Shapes(
    extraSmall=continuousShape(4.dp),small=continuousShape(8.dp),
    medium=continuousShape(12.dp),large=continuousShape(16.dp),extraLarge=continuousShape(28.dp)
)

private class ContinuousCorners(
    val a:CornerSize, val b:CornerSize, val c:CornerSize, val d:CornerSize
):CornerBasedShape(a,b,c,d) {
    override fun equals(other:Any?):Boolean=other is ContinuousCorners &&
        a==other.a && b==other.b && c==other.c && d==other.d
    override fun hashCode():Int=31*(31*(31*a.hashCode()+b.hashCode())+c.hashCode())+d.hashCode()

    override fun copy(topStart:CornerSize,topEnd:CornerSize,bottomEnd:CornerSize,bottomStart:CornerSize):CornerBasedShape =
        ContinuousCorners(topStart,topEnd,bottomEnd,bottomStart)

    override fun createOutline(size:Size,topStart:Float,topEnd:Float,bottomEnd:Float,bottomStart:Float,
                               layoutDirection:LayoutDirection):Outline {
        val w=size.width
        val h=size.height
        val half=min(w,h)*.5f
        val rtl=layoutDirection==LayoutDirection.Rtl
        val path=Path()
        // Two reflected cubics meet at the 45-degree point of the nominal circle.
        // The first two controls lie on the straight edge for zero initial curvature.
        // Tight corners blend into circular arcs so the two ends never overlap.
        fun corner(ox:Float,oy:Float,dx:Float,dy:Float,radius:Float,reverse:Boolean,first:Boolean=false) {
            val r=min(radius,half)
            val span=min(1.5f*r,half)
            val smooth=if(r>0f) ((span-r)*2f/r).coerceIn(0f,1f) else 0f
            val mid=.29289322f*r
            val handle=.2652165f*r
            val edge=(r-handle)*(1-smooth)+.95f*r*smooth
            val inner=(mid-handle*.70710678f)*(1-smooth)
            val outer=2*mid-inner
            val sx=ox+dx*(if(reverse) span else 0f)
            val sy=oy+dy*(if(reverse) 0f else span)
            if(first) path.moveTo(sx,sy) else path.lineTo(sx,sy)
            if(r==0f) return
            if(reverse) {
                path.cubicTo(ox+dx*edge,oy,ox+dx*outer,oy+dy*inner,ox+dx*mid,oy+dy*mid)
                path.cubicTo(ox+dx*inner,oy+dy*outer,ox,oy+dy*edge,ox,oy+dy*span)
            } else {
                path.cubicTo(ox,oy+dy*edge,ox+dx*inner,oy+dy*outer,ox+dx*mid,oy+dy*mid)
                path.cubicTo(ox+dx*outer,oy+dy*inner,ox+dx*edge,oy,ox+dx*span,oy)
            }
        }
        corner(0f,0f,1f,1f,if(rtl) topEnd else topStart,false,true)
        corner(w,0f,-1f,1f,if(rtl) topStart else topEnd,true)
        corner(w,h,-1f,-1f,if(rtl) bottomStart else bottomEnd,false)
        corner(0f,h,1f,-1f,if(rtl) bottomEnd else bottomStart,true)
        path.close()
        return Outline.Generic(path)
    }
}
