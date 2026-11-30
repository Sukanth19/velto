package com.decisionexecution.app.presentation.applimits

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.service.formatUsage
import com.decisionexecution.app.presentation.theme.Spacing
import kotlinx.coroutines.delay

/**
 * The app's icon and how much of today's time went to it, then the way to earn more: a short
 * focus session or a breather that only counts while it's on screen.
 */
@Composable
fun LockScreen(
    state: LockUiState,
    onStartFocus: () -> Unit,
    onBreathingDone: () -> Unit,
    onOpenApp: () -> Unit,
    onLeave: () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(Spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterVertically)
        ) {
            AppIcon(state.packageName, 72.dp, Modifier.clip(MaterialTheme.shapes.large))
            Text(
                if (state.unlocked) "${state.label} is open again" else "Time's up on ${state.label}",
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center
            )
            Text(
                if (state.unlocked) "You've earned more time. It locks again once that's used up."
                else "You've spent ${formatUsage(state.usedMinutes)} here today. Your limit is ${formatUsage(state.allowanceMinutes)}.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp)
            )
            Spacer(Modifier.height(Spacing.md))
            when {
                state.unlocked -> Button(onClick = onOpenApp, shapes = ButtonDefaults.shapes()) { Text("Open ${state.label}") }
                state.effectiveChallenge == UnlockChallenge.BREATHE -> Breather(
                    note = if (state.challenge == UnlockChallenge.FOCUS) "No tasks to focus on, so take a breather instead." else null,
                    unlockMinutes = state.unlockMinutes,
                    onDone = onBreathingDone
                )
                else -> FocusChallenge(state, onStartFocus)
            }
            Spacer(Modifier.height(Spacing.sm))
            TextButton(onClick = onLeave) { Text(if (state.unlocked) "Not now" else "Close ${state.label}") }
        }
    }
}

@Composable
private fun FocusChallenge(state: LockUiState, onStartFocus: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        val text = when {
            state.focusPending && state.focusing -> "Finish your focus session and ${state.label} gets ${state.unlockMinutes} more minutes."
            state.focusing -> "You're mid-session. Finish it and ${state.label} gets ${state.unlockMinutes} more minutes."
            else -> "Focus for ${state.focusMinutes} minutes on \"${state.bestTask?.title}\" to earn ${state.unlockMinutes} more minutes."
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp))
        Button(onClick = onStartFocus, shapes = ButtonDefaults.shapes()) {
            Text(if (state.focusing) "Back to focus" else "Focus ${state.focusMinutes} min")
        }
    }
}

/**
 * A breathing circle: in for four seconds, out for six, for a minute. Leaving the screen starts it
 * over, so it can't run out in the background.
 */
@Composable
private fun Breather(note: String?, unlockMinutes: Int, onDone: () -> Unit) {
    val total = AppLimitSettings.BREATHE_SECONDS
    var started by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var visible by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        visible = true
        onPauseOrDispose {
            visible = false
            seconds = 0
        }
    }
    LaunchedEffect(started, visible) {
        if (!started || !visible) return@LaunchedEffect
        while (seconds < total) {
            delay(1_000)
            seconds++
        }
        onDone()
    }
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(started, visible) {
        if (!started || !visible) {
            scale.snapTo(0.6f)
            return@LaunchedEffect
        }
        while (true) {
            scale.animateTo(1f, tween(BREATHE_IN_MS, easing = FastOutSlowInEasing))
            scale.animateTo(0.6f, tween(BREATHE_OUT_MS, easing = FastOutSlowInEasing))
        }
    }
    val breathingIn = (seconds * 1000 % (BREATHE_IN_MS + BREATHE_OUT_MS)) < BREATHE_IN_MS

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .scale(scale.value)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
            )
            Text(
                when {
                    !started -> "${total}s"
                    breathingIn -> "Breathe in"
                    else -> "Breathe out"
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        if (started) {
            Text(
                "${total - seconds}s left. Stay on this screen.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                "Breathe for a minute to earn $unlockMinutes more minutes.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().widthIn(max = 360.dp)
            )
            Button(onClick = { started = true }, shapes = ButtonDefaults.shapes()) { Text("Start breathing") }
        }
    }
}

private const val BREATHE_IN_MS = 4_000
private const val BREATHE_OUT_MS = 6_000
