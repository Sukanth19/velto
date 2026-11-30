package com.decisionexecution.app.presentation.applimits

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.service.formatUsage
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
    var editing by remember { mutableStateOf<AppLimit?>(null) }
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    fun open(intent: Intent) = runCatching { context.startActivity(intent) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("App limits") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.lg)
        ) {
            if (state.needsSetup) {
                SetupCard(
                    hasUsageAccess = state.hasUsageAccess,
                    canDrawOverlays = state.canDrawOverlays,
                    onGrantUsage = { open(UsageReader.usageAccessIntent()) },
                    onGrantOverlay = { open(UsageReader.overlayIntent(context)) }
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Lock apps over their limit", style = MaterialTheme.typography.labelLarge)
                    Text(
                        "Limits reset at midnight",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                Switch(
                    checked = state.settings.enabled,
                    onCheckedChange = viewModel::onEnabledChanged,
                    enabled = state.settings.limits.isNotEmpty()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("Your limits", style = MaterialTheme.typography.titleMedium)
                if (state.rows.isEmpty()) {
                    Text(
                        "No limits yet. Add the apps that eat your day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                state.rows.forEach { row -> LimitRowItem(row, showUsage = state.hasUsageAccess) { editing = row.limit } }
                FilledTonalButton(onClick = viewModel::onAddApp, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text("Add an app")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("Unlocking", style = MaterialTheme.typography.titleMedium)
                MinuteChoices(
                    title = "Each unlock gives",
                    choices = AppLimitSettings.UNLOCK_CHOICES,
                    selected = state.settings.unlockMinutes,
                    onSelect = viewModel::onUnlockMinutesChanged
                )
                MinuteChoices(
                    title = "Focus first means focusing for",
                    choices = AppLimitSettings.FOCUS_CHOICES,
                    selected = state.settings.focusMinutes,
                    onSelect = viewModel::onFocusMinutesChanged
                )
                Text(
                    "Breathe first is a one-minute breather that starts over if you leave it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    editing?.let { limit ->
        EditLimitDialog(
            limit = limit,
            onSave = { viewModel.onLimitChanged(it); editing = null },
            onRemove = { viewModel.onRemove(limit.packageName); editing = null },
            onDismiss = { editing = null }
        )
    }
    state.appChoices?.let { apps ->
        AppPickerDialog(apps, onPick = viewModel::onAppPicked, onDismiss = viewModel::onPickerDismissed)
    }
}

/**
 * Asks for the two system permissions, saying plainly what they're for before sending the user
 * to the settings screens (Play wants that disclosure up front for usage access).
 */
@Composable
private fun SetupCard(hasUsageAccess: Boolean, canDrawOverlays: Boolean, onGrantUsage: () -> Unit, onGrantOverlay: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Text("Two permissions first", style = MaterialTheme.typography.titleSmall)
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
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "Granted", tint = MaterialTheme.colorScheme.primary)
        } else {
            TextButton(onClick = onGrant) { Text("Allow") }
        }
    }
}

@Composable
private fun LimitRowItem(row: LimitRow, showUsage: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .padding(vertical = Spacing.sm, horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(row.limit.packageName, 40.dp, Modifier.clip(MaterialTheme.shapes.small))
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Text(row.limit.label, style = MaterialTheme.typography.labelLarge)
            Text(
                buildString {
                    if (showUsage) append("${formatUsage(row.usedMinutes)} of ${formatUsage(row.allowanceMinutes)} today")
                    else append("${formatUsage(row.limit.dailyLimitMinutes)} a day")
                    append(" · ${row.limit.challenge.label}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (showUsage && row.overLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (showUsage) {
                LinearProgressIndicator(
                    progress = { (row.usedMinutes.toFloat() / row.allowanceMinutes.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinuteChoices(title: String, choices: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            choices.forEach { minutes ->
                FilterChip(selected = minutes == selected, onClick = { onSelect(minutes) }, label = { Text("$minutes min") })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditLimitDialog(limit: AppLimit, onSave: (AppLimit) -> Unit, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val range = AppLimitSettings.LIMIT_RANGE
    val step = AppLimitSettings.LIMIT_STEP
    var minutes by remember { mutableFloatStateOf(limit.dailyLimitMinutes.toFloat()) }
    var challenge by remember { mutableStateOf(limit.challenge) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { AppIcon(limit.packageName, 40.dp) },
        title = { Text(limit.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Daily limit", style = MaterialTheme.typography.labelLarge)
                    Text(formatUsage(minutes.roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(
                    value = minutes,
                    onValueChange = { minutes = ((it / step).roundToInt() * step).toFloat() },
                    valueRange = range.first.toFloat()..range.last.toFloat()
                )
                Text("To unlock", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    UnlockChallenge.entries.forEach { option ->
                        FilterChip(selected = option == challenge, onClick = { challenge = option }, label = { Text(option.label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(limit.copy(dailyLimitMinutes = minutes.roundToInt(), challenge = challenge)) }) { Text("Save") }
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
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(Modifier.heightIn(max = 400.dp)) {
                    items(shown, key = { it.packageName }) { app ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onPick(app) }
                                .padding(vertical = Spacing.sm, horizontal = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.packageName, 32.dp)
                            Spacer(Modifier.width(Spacing.md))
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
