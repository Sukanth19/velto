package com.decisionexecution.app.presentation.applimits

import com.decisionexecution.app.presentation.components.EmptyArt
import com.decisionexecution.app.presentation.components.EmptyMotion
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.QuietHours
import com.decisionexecution.app.domain.service.WeekCompare
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.time.format.TextStyle
import java.util.Locale
import com.decisionexecution.app.domain.service.formatMinuteOfDay
import android.text.format.DateFormat
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.service.formatUsage
import com.decisionexecution.app.domain.service.nextUnlockMinutes
import com.decisionexecution.app.presentation.theme.Spacing
import kotlin.math.roundToInt

/**
 * Daily limits per app. Past its limit an app locks until the user earns more time with a short
 * focus session or a breather.
 */
@Composable
fun AppLimitsScreen(onBack: () -> Unit, viewModel: AppLimitsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<LimitRow?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.removed) {
        val removed = state.removed ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = "Removed the limit on ${removed.label}",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.onUndoRemove() else viewModel.onRemovedShown()
    }
    fun open(intent: Intent) = runCatching { context.startActivity(intent) }

    AppLimitsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onGrantUsage = { open(UsageReader.usageAccessIntent()) },
        onGrantOverlay = { open(UsageReader.overlayIntent(context)) },
        onEnabledChanged = viewModel::onEnabledChanged,
        onEdit = { editing = it },
        onAddApp = viewModel::onAddApp,
        onUnlockMinutesChanged = viewModel::onUnlockMinutesChanged,
        onFocusMinutesChanged = viewModel::onFocusMinutesChanged,
        onBreatheSecondsChanged = viewModel::onBreatheSecondsChanged,
        onShrinkUnlocksChanged = viewModel::onShrinkUnlocksChanged,
        onShowCountdownChanged = viewModel::onShowCountdownChanged,
        onQuietHoursChanged = viewModel::onQuietHoursChanged
    )

    editing?.let { row ->
        EditLimitDialog(
            row = row,
            showUsage = state.hasUsageAccess,
            onSave = { viewModel.onLimitChanged(it); editing = null },
            onRemove = { viewModel.onRemove(row.limit); editing = null },
            onDismiss = { editing = null }
        )
    }
    if (state.appChoices != null) {
        AppPickerDialog(state.appChoices.orEmpty(), onPick = viewModel::onAppPicked, onDismiss = viewModel::onPickerDismissed)
    }
}

/** The screen itself, without the view model, so it can be rendered on its own */
@Composable
fun AppLimitsContent(
    state: AppLimitsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onGrantUsage: () -> Unit,
    onGrantOverlay: () -> Unit,
    onEnabledChanged: (Boolean) -> Unit,
    onEdit: (LimitRow) -> Unit,
    onAddApp: () -> Unit,
    onUnlockMinutesChanged: (Int) -> Unit,
    onFocusMinutesChanged: (Int) -> Unit,
    onBreatheSecondsChanged: (Int) -> Unit,
    onShrinkUnlocksChanged: (Boolean) -> Unit,
    onShowCountdownChanged: (Boolean) -> Unit,
    onQuietHoursChanged: (QuietHours) -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App limits") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            AnimatedVisibility(state.needsSetup, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                SetupCard(
                    hasUsageAccess = state.hasUsageAccess,
                    canDrawOverlays = state.canDrawOverlays,
                    onGrantUsage = onGrantUsage,
                    onGrantOverlay = onGrantOverlay
                )
            }

            TodayCard(state, onEnabledChanged = onEnabledChanged)

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("Your limits", style = MaterialTheme.typography.titleMedium)
                if (state.rows.isEmpty()) {
                    EmptyLimits()
                } else {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                        state.rows.forEachIndexed { i, row ->
                            if (i > 0) HorizontalDivider(Modifier.padding(start = 72.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            LimitRowItem(row, showUsage = state.hasUsageAccess, active = state.settings.enabled) { onEdit(row) }
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onAddApp,
                    enabled = !state.loadingApps,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    if (state.loadingApps) {
                        LoadingIndicator(Modifier.size(24.dp))
                    } else {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text("Add an app")
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("Heads-up", style = MaterialTheme.typography.titleMedium)
                SwitchRow(
                    title = "Countdown over the app",
                    body = if (state.canDrawOverlays) "A small timer floats at the top for the last ${AppLimitSettings.WARN_MINUTES} minutes"
                    else "Needs \"display over other apps\". Without it you get a notification instead",
                    checked = state.settings.showCountdown,
                    onChange = onShowCountdownChanged
                )
                QuietHoursSetting(state.settings.quietHours, onQuietHoursChanged)
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text("Unlocking", style = MaterialTheme.typography.titleMedium)
                MinuteChoices(
                    title = "Each unlock gives",
                    choices = AppLimitSettings.UNLOCK_CHOICES,
                    selected = state.settings.unlockMinutes,
                    onSelect = onUnlockMinutesChanged
                )
                val unlockSteps = (0..2).map { nextUnlockMinutes(state.settings.unlockMinutes, it, shrink = true) }.distinct()
                SwitchRow(
                    title = "Each unlock gives less",
                    body = if (state.settings.shrinkUnlocks) unlockSteps.joinToString(", then ", postfix = " min on the same app")
                    else "Every unlock gives the full ${state.settings.unlockMinutes} min",
                    checked = state.settings.shrinkUnlocks,
                    onChange = onShrinkUnlocksChanged
                )
                MinuteChoices(
                    title = "Focus first means focusing for",
                    choices = AppLimitSettings.FOCUS_CHOICES,
                    selected = state.settings.focusMinutes,
                    onSelect = onFocusMinutesChanged
                )
                MinuteChoices(
                    title = "Breathe first means breathing for",
                    choices = AppLimitSettings.BREATHE_CHOICES,
                    selected = state.settings.breatheSeconds,
                    onSelect = onBreatheSecondsChanged,
                    unit = "sec"
                )
                Text(
                    "The breather starts over if you leave it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * The master switch, with today at a glance underneath: time spent on the limited apps and how
 * many are locked right now.
 */
@Composable
private fun TodayCard(state: AppLimitsUiState, onEnabledChanged: (Boolean) -> Unit) {
    val active = state.settings.active
    val container by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        label = "today card"
    )
    val content = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    Card(colors = CardDefaults.cardColors(containerColor = container, contentColor = content)) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(MaterialShapes.Cookie6Sided.toShape())
                        .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.HourglassBottom,
                        contentDescription = null,
                        tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text("Lock apps over their limit", style = MaterialTheme.typography.titleSmall)
                    Text(
                        when {
                            state.rows.isEmpty() -> "Add an app to get started"
                            active -> "On · limits reset at midnight"
                            else -> "Off · your limits are kept"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = content.copy(alpha = 0.75f)
                    )
                }
                Spacer(Modifier.width(Spacing.sm))
                // With no limits there's nothing to enforce, so it shows off whatever was saved
                Switch(checked = active, onCheckedChange = onEnabledChanged, enabled = state.rows.isNotEmpty())
            }
            if (state.hasUsageAccess && state.rows.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SummaryStat(formatUsage(state.usedMinutes), "used today", Modifier.weight(1f))
                    SummaryStat(
                        if (state.lockedCount == 0) "None" else "${state.lockedCount} of ${state.rows.size}",
                        "over their limit",
                        Modifier.weight(1f)
                    )
                }
                state.week?.let { week ->
                    Text(
                        weekLine(week),
                        style = MaterialTheme.typography.labelLarge,
                        color = content.copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryStat(value: String, caption: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge)
        Text(caption, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyLimits() {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(vertical = Spacing.lg, horizontal = Spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        EmptyArt(
            Icons.Rounded.HourglassBottom,
            EmptyMotion.FLIP,
            container = MaterialTheme.colorScheme.secondaryContainer,
            content = MaterialTheme.colorScheme.onSecondaryContainer,
            accent = MaterialTheme.colorScheme.primary,
            size = 72.dp
        )
        Text("No limits yet", style = MaterialTheme.typography.titleSmall)
        Text(
            "Add the apps that eat your day.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Asks for the two system permissions, saying plainly what they're for before sending the user
 * to the settings screens (Play wants that disclosure up front for usage access).
 */
@Composable
private fun SetupCard(hasUsageAccess: Boolean, canDrawOverlays: Boolean, onGrantUsage: () -> Unit, onGrantOverlay: () -> Unit) {
    val granted = listOf(hasUsageAccess, canDrawOverlays).count { it }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Two permissions first", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("$granted of 2", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f))
            }
            Text(
                "To lock an app, Velto needs to see which app is open and how long you've used it today, " +
                    "and to show the lock screen on top of it. This stays on your phone. Velto never sends it anywhere.",
                style = MaterialTheme.typography.bodySmall
            )
            PermissionRow("Usage access", "Which app is open, and for how long", hasUsageAccess, onGrantUsage)
            PermissionRow("Display over other apps", "Lets the lock screen come up", canDrawOverlays, onGrantOverlay)
        }
    }
}

@Composable
private fun PermissionRow(title: String, description: String, granted: Boolean, onGrant: () -> Unit) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Granted", tint = MaterialTheme.colorScheme.primary)
        } else {
            Button(onClick = onGrant, shapes = ButtonDefaults.shapes()) { Text("Allow") }
        }
    }
}

@Composable
private fun LimitRowItem(row: LimitRow, showUsage: Boolean, active: Boolean, onClick: () -> Unit) {
    val locked = showUsage && active && row.overLimit
    val progress by animateFloatAsState(
        (row.usedMinutes.toFloat() / row.allowanceMinutes.coerceAtLeast(1)).coerceIn(0f, 1f),
        tween(700),
        label = "limit progress"
    )
    val nearlyOut = !row.overLimit && row.minutesLeft <= NEARLY_OUT_MINUTES
    val barColor = if (row.overLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit limit", role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            AppIcon(row.limit.packageName, 40.dp, Modifier.clip(MaterialTheme.shapes.small))
            if (locked) {
                Box(
                    Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(11.dp))
                }
            }
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.limit.label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                if (showUsage) {
                    Text(
                        if (row.overLimit) "Over" else "${formatUsage(row.minutesLeft)} left",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (row.overLimit || nearlyOut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (showUsage) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = barColor,
                    strokeCap = StrokeCap.Round,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (showUsage) "${formatUsage(row.usedMinutes)} of ${formatUsage(row.allowanceMinutes)} today"
                    else row.limit.weekendLimitMinutes?.let { "${formatUsage(row.limit.dailyLimitMinutes)} weekdays · ${formatUsage(it)} weekends" }
                        ?: "${formatUsage(row.limit.dailyLimitMinutes)} a day",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    row.limit.challenge.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(Spacing.xxs))
                Text(row.limit.challenge.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(Spacing.sm))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val UnlockChallenge.icon get() = when (this) {
    UnlockChallenge.FOCUS -> Icons.Rounded.Bolt
    UnlockChallenge.BREATHE -> Icons.Rounded.Air
}

/** "5 h 20 min this week, 1 h 10 min less than last week" */
internal fun weekLine(week: WeekCompare): String {
    val total = "${formatUsage(week.thisWeekMinutes)} this week"
    val saved = week.savedMinutes ?: return total
    return when {
        saved > 0 -> "$total, ${formatUsage(saved)} less than last week"
        saved < 0 -> "$total, ${formatUsage(-saved)} more than last week"
        else -> "$total, the same as last week"
    }
}

/**
 * The last seven days as bars, today last and filled in, with a tick for each day's limit and
 * days over it in the error colour. Bars grow in when the dialog opens.
 */
@Composable
internal fun UsageBars(history: List<DayUsage>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val top = (history.maxOfOrNull { maxOf(it.minutes, it.limitMinutes) } ?: 1).coerceAtLeast(1) * 1.1f
    val description = history.joinToString { "${it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${formatUsage(it.minutes)}" }
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "Last 7 days: $description" }) {
        Canvas(Modifier.fillMaxWidth().height(96.dp)) {
            val slot = size.width / history.size
            val barWidth = slot * 0.56f
            history.forEachIndexed { i, day ->
                val left = i * slot + (slot - barWidth) / 2
                val height = size.height * (day.minutes / top) * grow.value
                val today = i == history.lastIndex
                val color = when {
                    day.over -> scheme.error
                    today -> scheme.primary
                    else -> scheme.primary.copy(alpha = 0.45f)
                }
                drawRoundRect(
                    color,
                    topLeft = Offset(left, size.height - height),
                    size = Size(barWidth, height.coerceAtLeast(2.dp.toPx())),
                    cornerRadius = CornerRadius(6.dp.toPx())
                )
                val limitY = size.height - size.height * (day.limitMinutes / top)
                drawLine(
                    scheme.onSurfaceVariant.copy(alpha = 0.6f),
                    Offset(left - 3.dp.toPx(), limitY),
                    Offset(left + barWidth + 3.dp.toPx(), limitY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            history.forEachIndexed { i, day ->
                Text(
                    day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == history.lastIndex) scheme.primary else scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/** A limit in minutes, snapping to [step], with the value shown beside its name */
@Composable
private fun LimitSlider(title: String, minutes: Float, range: IntRange, step: Int, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(formatUsage(minutes.roundToInt()), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = minutes,
            onValueChange = { onChange(((it / step).roundToInt() * step).toFloat().coerceIn(range.first.toFloat(), range.last.toFloat())) },
            valueRange = range.first.toFloat()..range.last.toFloat()
        )
    }
}

/**
 * Quiet hours: on or off, and from and to times that open a picker. While they're on, limited
 * apps stay locked with no way to earn time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QuietHoursSetting(quiet: QuietHours, onChange: (QuietHours) -> Unit) {
    val context = LocalContext.current
    val use24Hour = remember { DateFormat.is24HourFormat(context) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true for the start, false for the end
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        SwitchRow(
            title = "Quiet hours",
            body = if (quiet.enabled) "Limited apps stay locked, with no unlocking, from ${formatMinuteOfDay(quiet.startMinute, use24Hour)} to ${formatMinuteOfDay(quiet.endMinute, use24Hour)}"
            else "Lock limited apps completely overnight, whatever time is left",
            checked = quiet.enabled,
            onChange = { onChange(quiet.copy(enabled = it)) }
        )
        AnimatedVisibility(quiet.enabled, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                FilledTonalButton(onClick = { picking = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Text("From ${formatMinuteOfDay(quiet.startMinute, use24Hour)}")
                }
                FilledTonalButton(onClick = { picking = false }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Text("To ${formatMinuteOfDay(quiet.endMinute, use24Hour)}")
                }
            }
        }
    }
    picking?.let { start ->
        val minute = if (start) quiet.startMinute else quiet.endMinute
        val state = rememberTimePickerState(minute / 60, minute % 60, use24Hour)
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(if (start) "Quiet from" else "Quiet until") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    val picked = state.hour * 60 + state.minute
                    onChange(if (start) quiet.copy(startMinute = picked) else quiet.copy(endMinute = picked))
                    picking = null
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } }
        )
    }
}

/** A setting that's on or off, with a line saying what it does; the whole row toggles it */
@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(Spacing.sm))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinuteChoices(title: String, choices: List<Int>, selected: Int, onSelect: (Int) -> Unit, unit: String = "min") {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            choices.forEach { minutes ->
                FilterChip(
                    selected = minutes == selected,
                    onClick = { onSelect(minutes) },
                    label = { Text("$minutes $unit") },
                    leadingIcon = if (minutes == selected) {
                        { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                    } else null
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EditLimitDialog(row: LimitRow, showUsage: Boolean, onSave: (AppLimit) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val limit = row.limit
    val range = AppLimitSettings.LIMIT_RANGE
    val step = AppLimitSettings.LIMIT_STEP
    var minutes by remember(limit) { mutableFloatStateOf(limit.dailyLimitMinutes.toFloat()) }
    var weekendOn by remember(limit) { mutableStateOf(limit.weekendLimitMinutes != null) }
    var weekendMinutes by remember(limit) { mutableFloatStateOf((limit.weekendLimitMinutes ?: limit.dailyLimitMinutes * 2).coerceIn(range).toFloat()) }
    var challenge by remember(limit) { mutableStateOf(limit.challenge) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { AppIcon(limit.packageName, 40.dp, Modifier.clip(MaterialTheme.shapes.small)) },
        title = { Text(limit.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (showUsage && row.history.any { it.minutes > 0 }) {
                    val over = row.history.count { it.over }
                    Text(
                        "Last 7 days · ${formatUsage(row.history.sumOf { it.minutes } / row.history.size)} a day on average" +
                            if (over > 0) ", over the limit on $over" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    UsageBars(row.history)
                    Spacer(Modifier.height(Spacing.xs))
                }
                if (showUsage) {
                    Text(
                        "Used ${formatUsage(row.usedMinutes)} today",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LimitSlider(if (weekendOn) "Weekdays" else "Daily limit", minutes, range, step) { minutes = it }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .toggleable(weekendOn, role = Role.Switch, onValueChange = { weekendOn = it }),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Different limit on weekends", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                    Switch(checked = weekendOn, onCheckedChange = null)
                }
                AnimatedVisibility(weekendOn, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    LimitSlider("Saturday and Sunday", weekendMinutes, range, step) { weekendMinutes = it }
                }
                Spacer(Modifier.height(Spacing.xs))
                Text("To unlock", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    UnlockChallenge.entries.forEach { option ->
                        FilterChip(
                            selected = option == challenge,
                            onClick = { challenge = option },
                            label = { Text(option.label) },
                            leadingIcon = { Icon(option.icon, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(
                    limit.copy(
                        dailyLimitMinutes = minutes.roundToInt(),
                        challenge = challenge,
                        weekendLimitMinutes = weekendMinutes.roundToInt().takeIf { weekendOn }
                    )
                )
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(
                onClick = onRemove,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Remove") }
        }
    )
}

@Composable
private fun AppPickerDialog(apps: List<InstalledApp>, onPick: (InstalledApp) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val shown = remember(apps, query) { apps.filter { it.label.contains(query.trim(), ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Limit an app") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search apps") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                )
                if (shown.isEmpty()) {
                    Text(
                        if (apps.isEmpty()) "Every app already has a limit." else "No apps match “${query.trim()}”.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = Spacing.md)
                    )
                }
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .clickable { onPick(app) }
                                .padding(vertical = Spacing.sm, horizontal = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.packageName, 36.dp, Modifier.clip(MaterialTheme.shapes.small))
                            Spacer(Modifier.width(Spacing.md))
                            Text(app.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/** The service warns at five minutes left; the row flags it from there too */
private const val NEARLY_OUT_MINUTES = 5
