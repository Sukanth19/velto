package com.decisionexecution.app.presentation.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How an empty screen's picture moves, each suiting what the screen is for */
enum class EmptyMotion {
    /** Little bits circling the picture, for a clear list */
    ORBIT,

    /** The icon flickers and embers rise, for a streak waiting to start */
    FLICKER,

    /** Stars blink on and off around it, for an empty inbox */
    TWINKLE,

    /** The icon turns over now and then, like an hourglass */
    FLIP,

    /** The icon grows up out of the shape and settles, for something just beginning */
    SPROUT
}

/**
 * A small looping illustration for an empty screen: an icon on a slowly turning, gently bobbing
 * expressive shape, with [motion] adding something of its own around it. Purely decorative, so
 * screen readers skip it.
 */
@Composable
fun EmptyArt(
    icon: ImageVector,
    motion: EmptyMotion,
    container: Color,
    content: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    shape: RoundedPolygon = MaterialShapes.Cookie9Sided,
    size: Dp = 112.dp
) {
    val loop = rememberInfiniteTransition(label = "empty art")
    val bob by loop.animateFloat(-1f, 1f, infiniteRepeatable(tween(2_400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(28_000, easing = LinearEasing)), label = "turn")
    val cycle by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "cycle")
    val flicker by loop.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 900
            1f at 0
            1.08f at 150
            0.96f at 320
            1.05f at 520
            0.98f at 700
            1f at 900
        }),
        label = "flicker"
    )
    val flip by loop.animateFloat(
        0f, 180f,
        infiniteRepeatable(keyframes {
            durationMillis = 4_000
            0f at 0
            0f at 2_800 using FastOutSlowInEasing
            180f at 3_400
            180f at 4_000
        }),
        label = "flip"
    )
    // Starts full size, so a first frame before the loop runs never shows an empty shape
    val sprout by loop.animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 4_200
            0.55f at 0 using FastOutSlowInEasing
            1.1f at 900
            1f at 1_200
            1f at 3_600
            0.55f at 4_200
        }),
        label = "sprout"
    )

    Box(modifier.size(size * 1.5f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2, this.size.height / 2 + bob * 3.dp.toPx())
            val radius = size.toPx() / 2
            when (motion) {
                EmptyMotion.ORBIT -> repeat(3) { i ->
                    val angle = (cycle + i / 3f) * 2f * PI.toFloat()
                    val d = radius * 1.18f
                    val at = Offset(center.x + cos(angle) * d, center.y + sin(angle) * d * 0.55f)
                    drawCircle(if (i == 1) accent else content.copy(alpha = 0.5f), radius * (0.07f + 0.02f * i), at)
                }
                EmptyMotion.FLICKER -> repeat(4) { i ->
                    val t = (cycle + i / 4f) % 1f
                    val x = center.x + radius * 0.5f * sin((t * 3f + i) * PI.toFloat())
                    val y = center.y - radius * (0.6f + 0.9f * t)
                    drawCircle(accent.copy(alpha = (1f - t) * 0.8f), radius * 0.06f * (1f - t * 0.5f), Offset(x, y))
                }
                EmptyMotion.TWINKLE -> STARS.forEachIndexed { i, (dx, dy) ->
                    val phase = (cycle + i * 0.27f) % 1f
                    val glow = sin(phase * PI.toFloat()).coerceAtLeast(0f)
                    val at = Offset(center.x + dx * radius, center.y + dy * radius)
                    val r = radius * 0.09f * glow
                    drawLine(accent.copy(alpha = glow), Offset(at.x - r, at.y), Offset(at.x + r, at.y), radius * 0.03f)
                    drawLine(accent.copy(alpha = glow), Offset(at.x, at.y - r), Offset(at.x, at.y + r), radius * 0.03f)
                }
                EmptyMotion.FLIP, EmptyMotion.SPROUT -> Unit
            }
        }
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    translationY = bob * 3.dp.toPx()
                    rotationZ = turn
                }
                .clip(shape.toShape())
                .background(Brush.linearGradient(listOf(container, container.copy(alpha = 0.7f))))
        )
        Icon(
            icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier
                .size(size * 0.4f)
                .graphicsLayer {
                    translationY = bob * 3.dp.toPx()
                    when (motion) {
                        EmptyMotion.FLICKER -> { scaleX = flicker; scaleY = flicker * 1.02f }
                        EmptyMotion.FLIP -> rotationZ = flip
                        EmptyMotion.SPROUT -> {
                            scaleX = sprout
                            scaleY = sprout
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        }
                        else -> Unit
                    }
                }
        )
    }
}

/** Where the twinkles sit around the picture, as fractions of its radius */
private val STARS = listOf(-1.15f to -0.7f, 1.2f to -0.45f, 0.95f to 0.85f, -1.05f to 0.75f, 0.1f to -1.25f)
