package com.decisionexecution.app.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.roundToInt

/**
 * A number that counts up from zero the first time it's shown, and rolls to its new value when it
 * changes after that, so a stat ticking over is something you notice.
 */
@Composable
fun animatedCount(target: Int, durationMillis: Int = 900): Int {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) {
        shown.animateTo(target.toFloat(), tween(durationMillis, easing = FastOutSlowInEasing))
    }
    return shown.value.roundToInt()
}

/**
 * Swells a little and settles each time [key] goes up after the first showing: a nudge that this
 * just changed. Going down (an undo, say) stays quiet.
 */
@Composable
fun Modifier.bumpOnIncrease(key: Int): Modifier {
    val scale = remember { Animatable(1f) }
    val last = remember { intArrayOf(key) }
    LaunchedEffect(key) {
        val grew = key > last[0]
        last[0] = key
        if (!grew) return@LaunchedEffect
        scale.animateTo(1.12f, tween(140, easing = FastOutSlowInEasing))
        scale.animateTo(1f, tween(360, easing = Overshoot))
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Eases out a touch past the end and settles back, for things landing in place */
val Overshoot = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)
