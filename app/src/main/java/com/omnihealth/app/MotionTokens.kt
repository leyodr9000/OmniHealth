package com.omnihealth.app

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/** Shared motion vocabulary for the two visual systems. */
internal object MotionTokens {
    val quick = tween<Float>(90, easing = CubicBezierEasing(.2f, 0f, 0f, 1f))
    val standard = tween<Float>(220, easing = CubicBezierEasing(.2f, 0f, 0f, 1f))
    val expressive = spring<Float>(dampingRatio = .82f, stiffness = Spring.StiffnessMediumLow)
    const val tapScale = .965f
    const val cardTapScale = .99f
    const val buttonTapScale = .975f
    const val pageDurationMillis = 270
    const val dateDurationMillis = 210
}
