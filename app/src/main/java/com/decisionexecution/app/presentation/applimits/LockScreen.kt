package com.decisionexecution.app.presentation.applimits

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import android.text.format.DateFormat
import com.decisionexecution.app.domain.service.formatMinuteOfDay
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.service.formatUsage
import com.decisionexecution.app.presentation.theme.Spacing
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private enum class Stage { QUIET, LOCKED, BREATHING, UNLOCKED }

/**
 * The app, how much of today went to it against its limit, and one clear way to earn more: a short
 * focus session or a short breather that only counts while it's on screen.
 */
@Composable
fun LockScreen(
    state: LockUiState,
    onStartFocus: () -> Unit,
    onBreathingDone: () -> Unit,
    onOpenApp: () -> Unit,
    onLeave: () -> Unit
) {
    val total = state.breatheSeconds
    var breathing by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    // Leaving the screen starts the breather over, so it can't run out in the background
    LifecycleResumeEffect(Unit) {
        visible = true
        onPauseOrDispose {
            visible = false
            seconds = 0
        }
    }
    LaunchedEffect(breathing, visible) {
        if (!breathing || !visible) return@LaunchedEffect
        while (seconds < total) {
            delay(1_000)
            seconds++
        }
        onBreathingDone()
    }
    val stage = when {
        state.quiet -> Stage.QUIET
        state.unlocked -> Stage.UNLOCKED
        breathing -> Stage.BREATHING
        else -> Stage.LOCKED
    }
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(stage) { if (stage == Stage.UNLOCKED && breathing) haptics.performHapticFeedback(HapticFeedbackType.Confirm) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            AmbientGlow(stage)
            Column(
                Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    AnimatedContent(
                        targetState = stage,
                        transitionSpec = {
                            (fadeIn(tween(400, delayMillis = 100)) + scaleIn(spring(0.7f, Spring.StiffnessLow), initialScale = 0.85f)) togetherWith
                                (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 1.08f))
                        },
                        label = "lock stage"
                    ) { shown ->
                        when (shown) {
                            Stage.QUIET -> QuietHeader(state)
                            Stage.LOCKED -> LockedHeader(state)
                            Stage.BREATHING -> Breather(seconds, total)
                            Stage.UNLOCKED -> UnlockedHeader(state)
                        }
                    }
                }

                AnimatedContent(
                    targetState = stage,
                    transitionSpec = {
                        (fadeIn(tween(300, delayMillis = 150)) + slideInVertically(spring(0.8f, Spring.StiffnessLow)) { it / 3 }) togetherWith
                            (fadeOut(tween(150)) + slideOutVertically(tween(200)) { it / 4 })
                    },
                    contentAlignment = Alignment.BottomCenter,
                    label = "lock actions",
                    modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)
                ) { shown ->
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        when (shown) {
                            Stage.QUIET -> Unit
                            Stage.UNLOCKED -> Button(
                                onClick = onOpenApp,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth().height(60.dp).rise(order = 4)
                            ) {
                                Text("Open ${state.label}", style = MaterialTheme.typography.titleMedium)
                            }
                            Stage.BREATHING -> Text(
                                "${total - seconds}s left. Stay on this screen.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = Spacing.md)
                            )
                            Stage.LOCKED -> if (state.effectiveChallenge == UnlockChallenge.BREATHE) {
                                ChallengeCard(
                                    icon = Icons.Rounded.Spa,
                                    title = "Earn ${state.unlockMinutes} more minutes",
                                    body = (if (state.challenge == UnlockChallenge.FOCUS) "No tasks to focus on, so take a breather instead."
                                    else "Breathe slowly with the shape for ${state.breatheSeconds} seconds.") + shrinkNote(state),
                                    actionIcon = Icons.Rounded.Air,
                                    action = "Start breathing",
                                    onAction = { seconds = 0; breathing = true }
                                )
                            } else {
                                ChallengeCard(
                                    icon = Icons.Rounded.Bolt,
                                    title = "Earn ${state.unlockMinutes} more minutes",
                                    body = when {
                                        state.focusPending && state.focusing -> "Finish your focus session and ${state.label} unlocks."
                                        state.focusing -> "You're mid-session. Finish it and ${state.label} unlocks."
                                        else -> "Focus for ${state.focusMinutes} minutes on “${state.bestTask?.title}”."
                                    } + shrinkNote(state),
                                    actionIcon = Icons.Rounded.Bolt,
                                    action = if (state.focusing) "Back to focus" else "Focus ${state.focusMinutes} min",
                                    onAction = onStartFocus
                                )
                            }
                        }
                        TextButton(onClick = onLeave, modifier = Modifier.fillMaxWidth().height(48.dp).rise(order = 5)) {
                            Text(
                                if (state.unlocked) "Not now" else "Close ${state.label}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Says why this unlock is worth less than the first one was, when it is */
private fun shrinkNote(state: LockUiState): String =
    if (state.shrinkUnlocks && state.unlocksToday > 0) {
        val nth = when (state.unlocksToday + 1) { 2 -> "second"; 3 -> "third"; else -> "${state.unlocksToday + 1}th" }
        " This is your $nth unlock today, so it's shorter."
    } else ""

/** A soft wash of colour behind the top half that slowly swells, stronger while breathing */
@Composable
private fun AmbientGlow(stage: Stage) {
    val pulse = rememberInfiniteTransition(label = "glow")
    val swell by pulse.animateFloat(
        0.85f, 1.1f,
        infiniteRepeatable(tween(5_000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow swell"
    )
    val strength by animateFloatAsState(if (stage == Stage.BREATHING) 0.26f else 0.18f, tween(800), label = "glow strength")
    val tint = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                val center = Offset(size.width / 2, size.height * 0.36f)
                val radius = size.width * 0.9f * swell
                drawCircle(
                    Brush.radialGradient(listOf(tint.copy(alpha = strength), tint.copy(alpha = strength * 0.35f), Color.Transparent), center, radius),
                    radius,
                    center
                )
            }
    )
}

/** Quiet hours: a moon instead of the app's time, and when it opens again */
@Composable
private fun QuietHeader(state: LockUiState) {
    val context = LocalContext.current
    val until = formatMinuteOfDay(state.quietEndMinute, DateFormat.is24HourFormat(context))
    val drift = rememberInfiniteTransition(label = "moon")
    val bob by drift.animateFloat(-6f, 6f, infiniteRepeatable(tween(3_200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "moon bob")
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .rise(order = 0, distance = 0.dp, startScale = 0.6f)
                .size(132.dp)
                .graphicsLayer { translationY = bob * density }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(Brush.linearGradient(listOf(scheme.tertiaryContainer, scheme.primaryContainer))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Bedtime, contentDescription = null, tint = scheme.onTertiaryContainer, modifier = Modifier.size(56.dp))
        }
        Spacer(Modifier.height(Spacing.lg))
        Row(
            Modifier
                .rise(order = 1)
                .clip(CircleShape)
                .background(scheme.tertiary.copy(alpha = 0.12f))
                .padding(horizontal = Spacing.md, vertical = Spacing.xs + Spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Text("QUIET HOURS", style = MaterialTheme.typography.labelMedium, color = scheme.tertiary)
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            "${state.label} is resting",
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 340.dp).rise(order = 2)
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "It opens again at $until. Time to wind down.",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).rise(order = 3)
        )
    }
}

@Composable
private fun LockedHeader(state: LockUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconHalo(state.packageName, Modifier.rise(order = 0, distance = 0.dp, startScale = 0.6f))
        Spacer(Modifier.height(Spacing.lg))
        Row(
            Modifier
                .rise(order = 1)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                .padding(horizontal = Spacing.md, vertical = Spacing.xs + Spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Icon(Icons.Rounded.HourglassBottom, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            Text("DAILY LIMIT REACHED", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            "Time's up on ${state.label}",
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 340.dp).rise(order = 2)
        )
        Spacer(Modifier.height(Spacing.xl))
        UsageStats(state, Modifier.rise(order = 3))
    }
}

/** The app's icon sitting on a slowly turning cookie shape, with a ring that breathes out from it */
@Composable
private fun IconHalo(packageName: String, modifier: Modifier = Modifier) {
    val spin = rememberInfiniteTransition(label = "halo")
    val rotation by spin.animateFloat(0f, 360f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "halo turn")
    val ripple by spin.animateFloat(0f, 1f, infiniteRepeatable(tween(2_800, easing = FastOutSlowInEasing)), label = "halo ripple")
    val scheme = MaterialTheme.colorScheme
    Box(modifier.size(148.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(116.dp)
                .graphicsLayer {
                    scaleX = 1f + ripple * 0.28f
                    scaleY = 1f + ripple * 0.28f
                    alpha = (1f - ripple) * 0.6f
                }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(scheme.primaryContainer)
        )
        Box(
            Modifier
                .size(116.dp)
                .graphicsLayer { rotationZ = rotation }
                .clip(MaterialShapes.Cookie9Sided.toShape())
                .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.secondaryContainer)))
        )
        AppIcon(packageName, 60.dp, Modifier.clip(MaterialTheme.shapes.large))
    }
}

@Composable
private fun UsageStats(state: LockUiState, modifier: Modifier = Modifier) {
    val over = state.usedMinutes - state.allowanceMinutes
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Row(
            Modifier
                .height(IntrinsicSize.Min)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f))
                .padding(vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Stat(state.usedMinutes, "today", MaterialTheme.colorScheme.primary)
            Box(
                Modifier
                    .padding(vertical = Spacing.xs)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            // Unlocks add to the limit, so this is what today allows rather than the bare limit
            Stat(state.allowanceMinutes, "allowed today", MaterialTheme.colorScheme.onSurface)
        }
        if (over > 0) {
            Text(
                "${formatUsage(over)} over",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = Spacing.md, vertical = Spacing.xs)
            )
        }
    }
}

/** A number that counts up to its value as the screen comes in */
@Composable
private fun Stat(minutes: Int, caption: String, color: Color) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(minutes) {
        shown.animateTo(minutes.toFloat(), tween(900, delayMillis = STAGGER_MS * 3, easing = FastOutSlowInEasing))
    }
    Column(Modifier.widthIn(min = 132.dp).padding(horizontal = Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(formatUsage(shown.value.toInt()), style = MaterialTheme.typography.titleLarge, color = color)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UnlockedHeader(state: LockUiState) {
    val burst = remember { Animatable(0f) }
    val badge = remember { Animatable(0f) }
    LaunchedEffect(Unit) { badge.animateTo(1f, tween(500, delayMillis = 250, easing = Overshoot)) }
    LaunchedEffect(Unit) { burst.animateTo(1f, tween(900, delayMillis = 200, easing = FastOutSlowInEasing)) }
    val scheme = MaterialTheme.colorScheme
    val sparks = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            // A ring of sparks thrown out from the icon, once
            Canvas(Modifier.fillMaxSize()) {
                val p = burst.value
                if (p <= 0f || p >= 1f) return@Canvas
                val center = Offset(size.width / 2, size.height / 2)
                val distance = size.minDimension * (0.22f + 0.28f * p)
                repeat(SPARKS) { i ->
                    val angle = (i / SPARKS.toFloat()) * 2 * PI + PI / SPARKS
                    val at = Offset(center.x + cos(angle).toFloat() * distance, center.y + sin(angle).toFloat() * distance)
                    drawCircle(sparks[i % sparks.size].copy(alpha = 1f - p), radius = (1f - p * 0.6f) * 5.dp.toPx(), center = at)
                }
            }
            Box(
                Modifier
                    .size(116.dp)
                    .clip(MaterialShapes.SoftBurst.toShape())
                    .background(Brush.linearGradient(listOf(scheme.tertiaryContainer, scheme.primaryContainer)))
            )
            Box(contentAlignment = Alignment.BottomEnd) {
                AppIcon(state.packageName, 60.dp, Modifier.clip(MaterialTheme.shapes.large))
                Box(
                    Modifier
                        .graphicsLayer {
                            scaleX = badge.value
                            scaleY = badge.value
                            translationX = 8.dp.toPx()
                            translationY = 8.dp.toPx()
                        }
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(scheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(18.dp))
                }
            }
        }
        Spacer(Modifier.height(Spacing.md))
        Text(
            "${state.label} is open again",
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 340.dp).rise(order = 2)
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "You earned more time. It locks again once that's used up.",
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).rise(order = 3)
        )
    }
}

@Composable
private fun ChallengeCard(
    icon: ImageVector,
    title: String,
    body: String,
    actionIcon: ImageVector,
    action: String,
    onAction: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .rise(order = 4, distance = 48.dp)
            .clip(MaterialTheme.shapes.extraLarge)
            .background(Brush.verticalGradient(listOf(scheme.surfaceContainerHigh, scheme.surfaceContainer)))
            .padding(Spacing.lg)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(MaterialShapes.Cookie6Sided.toShape())
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = scheme.onPrimaryContainer, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Button(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Icon(actionIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(action, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * A soft shape that swells for three seconds and settles for four and a half, turning slowly, with
 * ripples leaving it on each breath in and a ring that fills over the breather. The breaths are
 * short enough that even the quickest breather gets two whole ones.
 */
@Composable
private fun Breather(seconds: Int, total: Int) {
    val loop = rememberInfiniteTransition(label = "breath")
    val scale by loop.animateFloat(
        0.62f, 0.62f,
        infiniteRepeatable(
            keyframes {
                durationMillis = BREATHE_IN_MS + BREATHE_OUT_MS
                0.62f at 0 using FastOutSlowInEasing
                1f at BREATHE_IN_MS using FastOutSlowInEasing
                0.62f at BREATHE_IN_MS + BREATHE_OUT_MS
            }
        ),
        label = "breath scale"
    )
    val turn by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(30_000, easing = LinearEasing)), label = "breath turn")
    val ripple by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(BREATHE_IN_MS + BREATHE_OUT_MS, easing = LinearEasing)), label = "breath ripple")
    val progress by animateFloatAsState(seconds / total.toFloat(), tween(1_000, easing = LinearEasing), label = "breath progress")
    // Read off the same clock as the shape, so the cue can't drift from what it's doing
    val breathingIn = ripple < BREATHE_IN_MS / (BREATHE_IN_MS + BREATHE_OUT_MS).toFloat()
    val scheme = MaterialTheme.colorScheme

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 6.dp.toPx()
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                val topLeft = Offset(inset, inset)
                drawArc(scheme.surfaceContainerHighest, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
                drawArc(
                    Brush.sweepGradient(listOf(scheme.tertiary, scheme.primary, scheme.tertiary)),
                    -90f, 360f * progress, false, topLeft, arcSize,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                // Two ripples drifting outward, half a breath apart
                listOf(ripple, (ripple + 0.5f) % 1f).forEach { r ->
                    drawCircle(
                        scheme.primary.copy(alpha = (1f - r) * 0.25f),
                        radius = size.minDimension * (0.3f + 0.16f * r),
                        style = Stroke(2.dp.toPx())
                    )
                }
            }
            Box(
                Modifier
                    .size(210.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        rotationZ = turn
                    }
                    .clip(MaterialShapes.Cookie9Sided.toShape())
                    .background(Brush.radialGradient(listOf(scheme.primary.copy(alpha = 0.55f), scheme.primaryContainer)))
            )
            Crossfade(breathingIn, animationSpec = tween(600), label = "breath phase") { inhale ->
                Text(
                    if (inhale) "Breathe in" else "Breathe out",
                    style = MaterialTheme.typography.titleLarge,
                    color = scheme.onPrimaryContainer
                )
            }
        }
    }
}

/**
 * Fades and lifts something into place, [order] steps after the screen appears, so the parts
 * arrive one after another rather than all at once.
 */
@Composable
private fun Modifier.rise(order: Int, distance: Dp = 24.dp, startScale: Float = 1f): Modifier {
    val progress = remember { Animatable(0f) }
    // Delayed on the animation clock rather than with delay(), so it all settles together
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(650, delayMillis = order * STAGGER_MS, easing = Overshoot)) }
    val lift = with(LocalDensity.current) { distance.toPx() }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * lift
        val s = startScale + (1f - startScale) * p
        scaleX = s
        scaleY = s
    }
}

private const val STAGGER_MS = 70

/** Eases out a touch past the end and settles back, for things landing in place */
private val Overshoot = CubicBezierEasing(0.34f, 1.4f, 0.64f, 1f)
private const val SPARKS = 12
private const val BREATHE_IN_MS = 3_000
private const val BREATHE_OUT_MS = 4_500
