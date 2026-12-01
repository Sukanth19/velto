package com.decisionexecution.app.presentation.applimits

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.service.formatUsage
import com.decisionexecution.app.presentation.theme.Spacing
import kotlinx.coroutines.delay

private enum class Stage { LOCKED, BREATHING, UNLOCKED }

/**
 * The app, how much of today went to it against its limit, and one clear way to earn more: a short
 * focus session or a one-minute breather that only counts while it's on screen.
 */
@Composable
fun LockScreen(
    state: LockUiState,
    onStartFocus: () -> Unit,
    onBreathingDone: () -> Unit,
    onOpenApp: () -> Unit,
    onLeave: () -> Unit
) {
    val total = AppLimitSettings.BREATHE_SECONDS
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
        state.unlocked -> Stage.UNLOCKED
        breathing -> Stage.BREATHING
        else -> Stage.LOCKED
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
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
                    transitionSpec = { (fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.96f)) togetherWith fadeOut(tween(150)) },
                    label = "lock stage"
                ) { shown ->
                    when (shown) {
                        Stage.LOCKED -> LockedHeader(state)
                        Stage.BREATHING -> BreathingCircle(seconds, total)
                        Stage.UNLOCKED -> UnlockedHeader(state)
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().widthIn(max = 420.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                when (stage) {
                    Stage.UNLOCKED -> Button(onClick = onOpenApp, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text("Open ${state.label}")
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
                            title = "Earn ${state.unlockMinutes} more minutes",
                            body = if (state.challenge == UnlockChallenge.FOCUS) "No tasks to focus on, so take a breather instead."
                            else "Breathe slowly with the circle for one minute.",
                            action = "Start breathing",
                            onAction = { seconds = 0; breathing = true }
                        )
                    } else {
                        ChallengeCard(
                            title = "Earn ${state.unlockMinutes} more minutes",
                            body = when {
                                state.focusPending && state.focusing -> "Finish your focus session and ${state.label} unlocks."
                                state.focusing -> "You're mid-session. Finish it and ${state.label} unlocks."
                                else -> "Focus for ${state.focusMinutes} minutes on “${state.bestTask?.title}”."
                            },
                            action = if (state.focusing) "Back to focus" else "Focus ${state.focusMinutes} min",
                            onAction = onStartFocus
                        )
                    }
                }
                TextButton(onClick = onLeave, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    Text(
                        if (state.unlocked) "Not now" else "Close ${state.label}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun LockedHeader(state: LockUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(state.packageName, 64.dp, Modifier.clip(MaterialTheme.shapes.large))
        Spacer(Modifier.height(Spacing.lg))
        Text(
            "DAILY LIMIT REACHED",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "Time's up on ${state.label}",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
        Spacer(Modifier.height(Spacing.xl))
        Row(
            Modifier
                .height(IntrinsicSize.Min)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Stat(formatUsage(state.usedMinutes), "today")
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
            Stat(formatUsage(state.allowanceMinutes), "daily limit")
        }
    }
}

@Composable
private fun Stat(value: String, caption: String) {
    Column(Modifier.widthIn(min = 128.dp).padding(horizontal = Spacing.lg), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UnlockedHeader(state: LockUiState) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(contentAlignment = Alignment.BottomEnd) {
            AppIcon(state.packageName, 64.dp, Modifier.clip(MaterialTheme.shapes.large))
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.height(Spacing.lg))
        Text("${state.label} is open again", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            "You earned more time. It locks again once that's used up.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp)
        )
    }
}

@Composable
private fun ChallengeCard(title: String, body: String, action: String, onAction: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Spacing.md))
        Button(onClick = onAction, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(52.dp)) { Text(action) }
    }
}

/** In for four seconds, out for six, with a ring filling up over the minute */
@Composable
private fun BreathingCircle(seconds: Int, total: Int) {
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        while (true) {
            scale.animateTo(1f, tween(BREATHE_IN_MS, easing = FastOutSlowInEasing))
            scale.animateTo(0.6f, tween(BREATHE_OUT_MS, easing = FastOutSlowInEasing))
        }
    }
    val progress by animateFloatAsState(seconds / total.toFloat(), tween(1_000, easing = LinearEasing), label = "breath progress")
    val breathingIn = (seconds * 1000 % (BREATHE_IN_MS + BREATHE_OUT_MS)) < BREATHE_IN_MS
    val track = MaterialTheme.colorScheme.surfaceContainerHigh
    val fill = MaterialTheme.colorScheme.primary

    Box(Modifier.size(260.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 6.dp.toPx()
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            drawArc(fill, -90f, 360f * progress, false, topLeft, arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Box(
            Modifier
                .size(200.dp)
                .scale(scale.value)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer)
        )
        Text(
            if (breathingIn) "Breathe in" else "Breathe out",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

private const val BREATHE_IN_MS = 4_000
private const val BREATHE_OUT_MS = 6_000
