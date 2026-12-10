package com.decisionexecution.app.presentation.addedit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Place
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.decisionexecution.app.domain.model.Place
import com.decisionexecution.app.presentation.place.PlaceReminders
import com.decisionexecution.app.presentation.place.currentLocation
import kotlinx.coroutines.launch
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.shape.CircleShape
import com.decisionexecution.app.domain.service.QuickTask
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import android.text.format.DateFormat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.decisionexecution.app.domain.service.formatMinuteOfDay
import com.decisionexecution.app.presentation.alarm.AlarmPermission
import java.time.LocalTime
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.decisionexecution.app.domain.model.Recurrence
import com.decisionexecution.app.domain.model.Subtask
import com.decisionexecution.app.domain.service.dueLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.decisionexecution.app.domain.model.EnergyTag
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.domain.model.TaskEffort
import com.decisionexecution.app.domain.service.ESTIMATE_CHOICES
import com.decisionexecution.app.domain.service.EstimateCalibration
import com.decisionexecution.app.presentation.home.formatMinutes
import com.decisionexecution.app.presentation.components.label
import com.decisionexecution.app.presentation.theme.Spacing
import kotlin.math.roundToInt

/**
 * Form for creating or editing a task.
 * The spec calls for dropdowns; with only 2-3 options per field, chips need one tap instead of two.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditTaskScreen(
    onDone: () -> Unit,
    viewModel: AddEditTaskViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved) onDone()
    }
    LaunchedEffect(uiState.error) {
        uiState.error?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.onErrorShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (uiState.isEditing) "Edit task" else "New task") },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.Default.Close, contentDescription = "Cancel") }
                },
                actions = { TextButton(onClick = viewModel::onSave) { Text("Save") } }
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
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            OutlinedTextField(
                value = uiState.title,
                onValueChange = viewModel::onTitleChange,
                label = { Text("Title") },
                isError = uiState.titleError != null,
                supportingText = uiState.titleError?.let { { Text(it) } },
                singleLine = true,
                placeholder = if (!uiState.isEditing) { { Text("e.g. call mom tomorrow 6pm #personal") } } else null,
                modifier = Modifier.fillMaxWidth()
            )
            QuickSuggestion(uiState.quick, viewModel::onApplyQuick, viewModel::onDismissQuick)
            OutlinedTextField(
                value = uiState.description,
                onValueChange = viewModel::onDescriptionChange,
                label = { Text("Description (optional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            ChoiceGroup("Category", TaskCategory.entries, uiState.category, { it.label }, viewModel::onCategoryChange)

            RatingSlider("Urgency", uiState.urgency, viewModel::onUrgencyChange)
            RatingSlider("Importance", uiState.importance, viewModel::onImportanceChange)

            ChoiceGroup(
                "Effort",
                TaskEffort.entries,
                uiState.effort,
                { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                viewModel::onEffortChange
            )

            EstimatePicker(uiState.estimateMinutes, uiState.calibration, viewModel::onEstimateChange)

            DueDatePicker(uiState.dueDate, viewModel::onDueDateChange)
            ChoiceGroup(
                "Repeat",
                listOf<Recurrence?>(null) + Recurrence.entries,
                uiState.recurrence,
                { it?.label ?: "Never" },
                viewModel::onRecurrenceChange
            )
            if (uiState.dueDate != null || uiState.recurrence != null) {
                CalendarToggle(uiState.calendarLinked, uiState.addToCalendar, uiState.alarmMinute, viewModel::onAddToCalendarChange)
            }
            AlarmToggle(
                minuteOfDay = uiState.alarmMinute,
                dueDate = uiState.dueDate,
                onToggle = { viewModel.onAlarmChange(it) },
                onTimeChange = { viewModel.onAlarmTimeChange(it) }
            )
            PlacePicker(
                places = uiState.places,
                selected = uiState.placeId,
                onSelect = viewModel::onPlaceChange,
                onSave = viewModel::onSavePlace,
                onRemove = viewModel::onRemovePlace
            )

            StepsEditor(
                steps = uiState.steps,
                draft = uiState.stepDraft,
                onDraftChange = viewModel::onStepDraftChange,
                onAdd = viewModel::onAddStep,
                onRemove = viewModel::onRemoveStep
            )

            ChoiceGroup(
                "Energy",
                listOf<EnergyTag?>(null) + EnergyTag.entries,
                uiState.energyTag,
                { it?.label ?: "Any" },
                viewModel::onEnergyTagChange
            )
        }
    }
}

/**
 * What Velto read out of the title, as chips, with Apply to fill the form in and take those words
 * out of the title. Slides in while typing and out once applied or waved away.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickSuggestion(quick: QuickTask?, onApply: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // Keeps the last one for the exit animation
    var shown by remember { mutableStateOf(quick) }
    if (quick != null) shown = quick
    AnimatedVisibility(
        quick != null,
        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
    ) {
        val q = shown ?: return@AnimatedVisibility
        val today = LocalDate.now()
        val chips = buildList {
            q.dueDate?.let { add(dueLabel(it, today)) }
            q.alarmMinute?.let { add("Alarm ${formatMinuteOfDay(it, DateFormat.is24HourFormat(context))}") }
            q.recurrence?.let { add("Repeats ${it.label.lowercase()}") }
            q.category?.let { add(it.label) }
            if ((q.urgency ?: 0) >= 5) add("Urgent") else if (q.urgency != null) add("Urgency ${q.urgency}")
            if (q.importance != null) add("Important")
            q.estimateMinutes?.let { add(formatMinutes(it)) }
            q.placeName?.let { add("At $it") }
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Column(Modifier.padding(start = Spacing.md, end = Spacing.xs, top = Spacing.sm, bottom = Spacing.sm)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text("“${q.title}”", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Keep the title as typed") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    chips.forEach { chip ->
                        Text(
                            chip,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f))
                                .padding(horizontal = Spacing.sm, vertical = Spacing.xxs)
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onApply) { Text("Apply") }
                }
            }
        }
    }
}

/**
 * How long the user thinks it'll take. Once Velto knows how their guesses usually turn out, it
 * says what to really plan for.
 */
@Composable
private fun EstimatePicker(estimate: Int?, calibration: EstimateCalibration?, onChange: (Int?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        ChoiceGroup(
            "How long will it take?",
            listOf<Int?>(null) + ESTIMATE_CHOICES,
            estimate,
            { it?.let(::formatMinutes) ?: "Not sure" },
            onChange
        )
        if (calibration != null && !calibration.isAccurate) {
            Text(
                calibration.summary + (estimate?.let { ", so plan for about ${formatMinutes(calibration.likelyMinutes(it))}" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * Put a task with a due date on the linked calendar, so the calendar app reminds about it.
 * Without a linked calendar it points to where to link one.
 */
@Composable
private fun CalendarToggle(linked: Boolean, checked: Boolean, alarmMinute: Int?, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    if (!linked) {
        Text(
            "Link Google Calendar in Settings to add tasks like this to your calendar with a reminder",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Add to Google Calendar", style = MaterialTheme.typography.labelLarge)
            Text(
                alarmMinute?.let { "An event at ${formatMinuteOfDay(it, DateFormat.is24HourFormat(context))} on the due date, with your reminder" }
                    ?: "An all-day event on the due date, with your reminder",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * An alarm that rings on the due date at a set time, loud like a clock alarm, until the task is
 * marked done, snoozed or dismissed. Underneath, whatever Android still needs allowing for it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmToggle(minuteOfDay: Int?, dueDate: LocalDate?, onToggle: (Boolean) -> Unit, onTimeChange: (Int) -> Unit) {
    val context = LocalContext.current
    val use24Hour = remember { DateFormat.is24HourFormat(context) }
    var picking by remember { mutableStateOf(false) }
    var missing by remember { mutableStateOf(emptyList<AlarmPermission>()) }
    // Checked again on coming back from settings
    LifecycleResumeEffect(Unit) {
        missing = AlarmPermission.missing(context)
        onPauseOrDispose { }
    }
    val on = minuteOfDay != null
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Alarm", style = MaterialTheme.typography.labelLarge)
                Text(
                    if (on && dueDate != null) alarmSummary(dueDate)
                    else "Rings like a clock alarm until you mark it done",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(Spacing.sm))
            AnimatedVisibility(on, enter = fadeIn() + expandHorizontally(), exit = fadeOut() + shrinkHorizontally()) {
                FilledTonalButton(onClick = { picking = true }, shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.xs))
                    Text(minuteOfDay?.let { formatMinuteOfDay(it, use24Hour) }.orEmpty())
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            Switch(
                checked = on,
                onCheckedChange = { checked ->
                    onToggle(checked)
                    // Straight to choosing the time, since the one picked for them is only a guess
                    if (checked) picking = true
                }
            )
        }
        val passed = on && dueDate == LocalDate.now() && LocalTime.now() >= LocalTime.of(minuteOfDay!! / 60, minuteOfDay % 60)
        AnimatedVisibility(passed) {
            Text(
                "That time has already passed today, so it won't ring",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        AnimatedVisibility(on && missing.isNotEmpty()) {
            missing.firstOrNull()?.let { permission ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(permission.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        Text(permission.body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    TextButton(onClick = { runCatching { context.startActivity(permission.settingsIntent(context)) } }) { Text("Allow") }
                }
            }
        }
    }
    if (picking && minuteOfDay != null) {
        val state = rememberTimePickerState(minuteOfDay / 60, minuteOfDay % 60, use24Hour)
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Ring at") },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = {
                    onTimeChange(state.hour * 60 + state.minute)
                    picking = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }
        )
    }
}

/**
 * Remind on arriving somewhere: the saved places as chips, and saving where the phone is now as a
 * new one. Asks for location only when saving a place, and for "all the time" once a place is
 * picked, since that's what lets the reminder come while Velto is closed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlacePicker(
    places: List<Place>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onSave: (String, Double, Double) -> Unit,
    onRemove: (String) -> Unit
) {
    val context = LocalContext.current
    var naming by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var background by remember { mutableStateOf(true) }
    LifecycleResumeEffect(Unit) {
        background = PlaceReminders.hasBackgroundLocation(context)
        onPauseOrDispose { }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) naming = true
    }
    val askBackground = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { background = it }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Remind me when I arrive", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (places.isNotEmpty()) TextButton(onClick = { editing = true }) { Text("Edit places") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("Nowhere") })
            places.forEach { place ->
                FilterChip(
                    selected = selected == place.id,
                    onClick = { onSelect(place.id) },
                    leadingIcon = { Icon(Icons.Rounded.Place, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    label = { Text(place.name) }
                )
            }
            AssistChip(
                onClick = {
                    if (PlaceReminders.hasLocation(context)) naming = true
                    else askLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                leadingIcon = { Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Save this place") }
            )
        }
        AnimatedVisibility(selected != null && !background) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(start = Spacing.md, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Allow location all the time", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        "So the reminder can come while Velto is closed. Your location stays on this phone",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                TextButton(onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) askBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }) { Text("Allow") }
            }
        }
    }
    if (naming) SavePlaceDialog(onSave = { name, lat, lng -> onSave(name, lat, lng); naming = false }, onDismiss = { naming = false })
    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Your places") },
            text = {
                Column {
                    places.forEach { place ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(Spacing.sm))
                            Text(place.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onRemove(place.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove ${place.name}")
                            }
                        }
                    }
                    if (places.isEmpty()) Text("No places saved")
                }
            },
            confirmButton = { TextButton(onClick = { editing = false }) { Text("Done") } }
        )
    }
}

/** Names the place, then finds where the phone is and saves it there */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavePlaceDialog(onSave: (String, Double, Double) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var locating by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!locating) onDismiss() },
        icon = { Icon(Icons.Rounded.MyLocation, contentDescription = null) },
        title = { Text("Save where you are") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text("Stand where the reminder should come, then name it.", style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Place.SUGGESTED_NAMES.forEach { suggestion ->
                        FilterChip(selected = name == suggestion, onClick = { name = suggestion }, label = { Text(suggestion) })
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(30) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (locating) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(
                    "Couldn't find where you are. Turn on location and try again.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !locating,
                onClick = {
                    locating = true
                    failed = false
                    scope.launch {
                        val here = currentLocation(context)
                        locating = false
                        if (here == null) failed = true else onSave(name, here.latitude, here.longitude)
                    }
                }
            ) { Text("Save here") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !locating) { Text("Cancel") } }
    )
}

/** "Rings today", "Rings tomorrow", "Rings Fri 12 Dec"; the time is on the button beside it */
internal fun alarmSummary(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val day = when (date) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        else -> date.format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM"))
    }
    return "Rings $day"
}

/** Quick picks for the common cases, and a calendar for anything else */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DueDatePicker(due: LocalDate?, onChange: (LocalDate?) -> Unit) {
    val today = remember { LocalDate.now() }
    var showCalendar by remember { mutableStateOf(false) }
    val quick = listOf<Pair<String, LocalDate?>>(
        "None" to null,
        "Today" to today,
        "Tomorrow" to today.plusDays(1),
        "Next week" to today.plusWeeks(1)
    )
    val custom = due != null && quick.none { it.second == due }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text("Due", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            quick.forEach { (label, date) ->
                FilterChip(selected = due == date, onClick = { onChange(date) }, label = { Text(label) })
            }
            FilterChip(
                selected = custom,
                onClick = { showCalendar = true },
                leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text(if (custom) dueLabel(due!!, today) else "Pick a date") }
            )
        }
    }
    if (showCalendar) {
        val zone = ZoneOffset.UTC
        val state = rememberDatePickerState(
            initialSelectedDateMillis = (due ?: today).atStartOfDay(zone).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                // Due dates in the past aren't useful to set
                override fun isSelectableDate(utcTimeMillis: Long) =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(zone).toLocalDate().isBefore(today)
            }
        )
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onChange(Instant.ofEpochMilli(it).atZone(zone).toLocalDate()) }
                    showCalendar = false
                }) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { showCalendar = false }) { Text("Cancel") } }
        ) { DatePicker(state) }
    }
}

/** Break the task into steps; Focus shows the next one while you work */
@Composable
private fun StepsEditor(
    steps: List<Subtask>,
    draft: String,
    onDraftChange: (String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text("Steps", style = MaterialTheme.typography.labelLarge)
        steps.forEachIndexed { index, step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${index + 1}.",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(28.dp)
                )
                Text(step.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onRemove(step.id) }) {
                    Icon(Icons.Default.Close, contentDescription = "Remove step ${step.title}")
                }
            }
        }
        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            placeholder = { Text(if (steps.isEmpty()) "First step, e.g. open the doc" else "Next step") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAdd() }),
            trailingIcon = {
                IconButton(onClick = onAdd, enabled = draft.isNotBlank()) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add step")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun <T> ChoiceGroup(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(label(option)) }
                )
            }
        }
    }
}

@Composable
private fun RatingSlider(title: String, value: Int, onChange: (Int) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text("$value / 5", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = 1f..5f,
            steps = 3
        )
    }
}
