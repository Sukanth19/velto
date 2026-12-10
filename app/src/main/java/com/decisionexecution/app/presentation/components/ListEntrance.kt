package com.decisionexecution.app.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Remembers when a list first showed, so only the items that were there from the start slide in,
 * one after another. Items scrolled to or added later just appear (or use animateItem).
 */
@Stable
class ListEntrance internal constructor(private val startedAt: Long) {
    internal fun delayFor(index: Int, now: Long): Int? =
        if (now - startedAt > WINDOW_MS) null else index.coerceAtMost(MAX_STAGGERED) * STAGGER_MS

    internal companion object {
        const val WINDOW_MS = 600L
        const val STAGGER_MS = 45
        const val MAX_STAGGERED = 8
    }
}

@Composable
fun rememberListEntrance(): ListEntrance = remember { ListEntrance(System.currentTimeMillis()) }

/** Lifts and fades this item in, [index] steps after the list first appeared */
@Composable
fun Modifier.enterInOrder(entrance: ListEntrance, index: Int): Modifier {
    val delay = remember { entrance.delayFor(index, System.currentTimeMillis()) }
    val progress = remember { Animatable(if (delay == null) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (delay != null) progress.animateTo(1f, tween(420, delayMillis = delay, easing = Overshoot))
    }
    val lift = with(LocalDensity.current) { 28.dp.toPx() }
    return graphicsLayer {
        val p = progress.value
        alpha = p.coerceIn(0f, 1f)
        translationY = (1f - p) * lift
    }
}
