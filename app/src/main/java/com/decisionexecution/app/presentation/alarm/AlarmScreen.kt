package com.decisionexecution.app.presentation.alarm

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.decisionexecution.app.domain.service.ALARM_SNOOZE_MINUTES
import com.decisionexecution.app.presentation.theme.Spacing
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A task's alarm going off: the time, the task, a shape that throbs with the ring and a bell that
 * shakes, and a slide to mark it done so it can't be done by a pocket tap. Snooze and Dismiss sit
 * underneath.
 */
@Composable
fun AlarmScreen(
    title: String,
    time: String?,
    onDone: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    var finished by remember { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            RingingGlow()
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    RingingBell(stopped = finished)
                    Spacer(Modifier.height(Spacing.xl))
                    if (time != null) {
                        Text(time, style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(Spacing.xs))
                    }
                    Text(
                        "TIME TO FINISH",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 360.dp)
                    )
                }
                Column(
                    Modifier.fillMaxWidth().widthIn(max = 420.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    SlideToFinish(onFinished = { finished = true; onDone() })
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        FilledTonalButton(onClick = onSnooze, shapes = ButtonDefaults.shapes(), modifier = Modifier.height(52.dp)) {
                            Icon(Icons.Rounded.Snooze, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.size(Spacing.sm))
                            Text("Snooze $ALARM_SNOOZE_MINUTES min")
                        }
                        TextButton(onClick = onDismiss, modifier = Modifier.height(52.dp)) {
                            Text("Dismiss", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/** Rings of colour pulsing outward from behind the bell, like sound */
@Composable
private fun RingingGlow() {
    val waves = rememberInfiniteTransition(label = "alarm waves")
    val wave by waves.animateFloat(0f, 1f, infiniteRepeatable(tween(2_400, easing = LinearEasing)), label = "wave")
    val tint = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val center = Offset(size.width / 2, size.height * 0.3f)
                drawCircle(
                    Brush.radialGradient(listOf(tint.copy(alpha = 0.22f), Color.Transparent), center, size.width * 0.9f),
                    size.width * 0.9f,
                    center
                )
                // Three rings a third of a cycle apart, each fading as it grows
                repeat(3) { i ->
                    val r = (wave + i / 3f) % 1f
                    drawCircle(
                        tint.copy(alpha = (1f - r) * 0.3f),
                        radius = size.width * (0.2f + 0.55f * r),
                        center = center,
                        style = Stroke(width = (3f - 2f * r) * density)
                    )
                }
            }
    )
}

/**
 * A soft cookie shape that swells with each ring, turning slowly, with the alarm icon shaking on
 * top in short bursts the way a bell does. Settles once the task is done.
 */
@Composable
private fun RingingBell(stopped: Boolean) {
    val ring = rememberInfiniteTransition(label = "bell")
    val shake by ring.animateFloat(
        0f, 0f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 1_400
                0f at 0
                -16f at 70
                16f at 140
                -14f at 210
                14f at 280
                -10f at 350
                10f at 420
                0f at 500
                0f at 1_400
            }
        ),
        label = "bell shake"
    )
    val swell by ring.animateFloat(
        0.92f, 1.06f,
        infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bell swell"
    )
    val turn by ring.animateFloat(0f, 360f, infiniteRepeatable(tween(20_000, easing = LinearEasing)), label = "bell turn")
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(168.dp)
                .graphicsLayer {
                    val s = if (stopped) 1f else swell
                    scaleX = s
                    scaleY = s
                    rotationZ = turn
                }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.tertiaryContainer)))
        )
        Icon(
            if (stopped) Icons.Rounded.Check else Icons.Rounded.Alarm,
            contentDescription = null,
            tint = scheme.onPrimaryContainer,
            modifier = Modifier
                .size(72.dp)
                .graphicsLayer { rotationZ = if (stopped) 0f else shake }
        )
    }
}

/**
 * A track with a thumb to drag across. Letting go most of the way finishes; anything less springs
 * back. For accessibility services it's a plain button.
 */
@Composable
private fun SlideToFinish(onFinished: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val scheme = MaterialTheme.colorScheme
    val thumbSize = 60.dp
    val padding = 6.dp
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(thumbSize + padding * 2)
            .clip(CircleShape)
            .background(scheme.surfaceContainerHighest)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick(label = "Mark done") { onFinished(); true }
            }
    ) {
        val travel = with(LocalDensity.current) { (maxWidth - thumbSize - padding * 2).toPx() }.coerceAtLeast(1f)
        val offset = remember { Animatable(0f) }
        var done by remember { mutableStateOf(false) }
        val progress = offset.value / travel
        // A hint that the thumb moves: it nudges right now and then until it's touched
        val nudge = rememberInfiniteTransition(label = "nudge")
        val hint by nudge.animateFloat(
            0f, 0f,
            infiniteRepeatable(
                keyframes {
                    durationMillis = 2_600
                    0f at 0
                    18f at 300
                    0f at 700
                    0f at 2_600
                }
            ),
            label = "nudge offset"
        )
        val touched = offset.value > 0f || done

        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    // The trail filling in behind the thumb
                    val width = offset.value + thumbSize.toPx() + padding.toPx() * 2
                    drawRoundRect(
                        scheme.primary.copy(alpha = 0.18f + 0.3f * progress),
                        size = size.copy(width = width),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2)
                    )
                }
        )
        Text(
            "Slide to mark done",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer { alpha = (1f - progress * 1.6f).coerceIn(0f, 1f) }
        )
        Box(
            Modifier
                .padding(padding)
                .offset { IntOffset((offset.value + if (touched) 0f else hint * density).roundToInt(), 0) }
                .size(thumbSize)
                .clip(CircleShape)
                .background(scheme.primary)
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !done,
                    state = rememberDraggableState { delta ->
                        scope.launch { offset.snapTo((offset.value + delta).coerceIn(0f, travel)) }
                    },
                    onDragStopped = {
                        if (offset.value / travel > FINISH_AT) {
                            done = true
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            offset.animateTo(travel, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium))
                            onFinished()
                        } else {
                            offset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (done) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

private const val FINISH_AT = 0.8f
