package com.decisionexecution.app.presentation.tasks

import com.decisionexecution.app.presentation.components.enterInOrder
import com.decisionexecution.app.presentation.components.rememberListEntrance
import com.decisionexecution.app.presentation.components.EmptyArt
import com.decisionexecution.app.presentation.components.EmptyMotion
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import com.decisionexecution.app.presentation.components.Overshoot
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.decisionexecution.app.domain.model.EisenhowerQuadrant
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.presentation.components.ConfettiBurst
import com.decisionexecution.app.presentation.components.QuadrantBadge
import com.decisionexecution.app.presentation.components.SectionHeader
import com.decisionexecution.app.presentation.components.TaskAttributeRow
import com.decisionexecution.app.presentation.components.color
import com.decisionexecution.app.presentation.components.colors
import com.decisionexecution.app.presentation.components.hint
import com.decisionexecution.app.presentation.components.label
import com.decisionexecution.app.presentation.components.quadrant
import com.decisionexecution.app.presentation.navigation.sharedTaskTitle
import com.decisionexecution.app.presentation.navigation.sharedTaskCard
import com.decisionexecution.app.presentation.theme.Spacing

/**
 * Tasks as a list grouped by category, or as a priority matrix.
 * Swipe right or tap the circle to complete; swipe left for edit and delete; both can be undone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onOpenTask: (String) -> Unit,
    onEditTask: (String) -> Unit,
    onAddTask: () -> Unit,
    viewModel: TasksViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var actionsFor by remember { mutableStateOf<Task?>(null) }
    var confettiKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(uiState.error) {
        uiState.error?.let { message ->
            val retry = uiState.canRetry
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = if (retry) "Retry" else null,
                duration = if (retry) SnackbarDuration.Indefinite else SnackbarDuration.Short
            )
            viewModel.onErrorShown()
            if (retry && result == SnackbarResult.ActionPerformed) viewModel.onRetry()
        }
    }
    LaunchedEffect(uiState.undo) {
        uiState.undo?.let { action ->
            val verb = when {
                action is UndoAction.Deleted -> "Deleted"
                // A repeating task isn't gone, it's moved on to its next date
                action.task.recurrence != null -> "Done for now:"
                else -> "Completed"
            }
            val result = snackbarHostState.showSnackbar(
                message = "$verb \"${action.task.title}\"",
                actionLabel = "Undo",
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed) viewModel.onUndo() else viewModel.onUndoDismissed()
        }
    }

    Box {
        Scaffold(
            topBar = {
                LargeTopAppBar(
                    title = {
                        Column {
                            Text("Tasks")
                            Text(
                                if (uiState.activeTaskCount == 1) "1 active" else "${uiState.activeTaskCount} active",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    actions = { ViewModeToggle(uiState.viewMode, viewModel::onViewModeChange) }
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = onAddTask) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add task")
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                CategoryFilter(selected = uiState.selectedCategory, onSelect = viewModel::onCategoryFilter)

                val sections = uiState.tasksByCategory.filterValues { it.isNotEmpty() }
                AnimatedContent(
                    targetState = uiState.viewMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "viewMode"
                ) { mode ->
                    when {
                        !uiState.isLoading && sections.isEmpty() -> EmptyTasks(uiState.selectedCategory, onAddTask)
                        mode == TasksViewMode.MATRIX -> MatrixView(uiState.matrix, onOpenTask)
                        else -> TaskList(
                            sections = sections,
                            onComplete = {
                                viewModel.onTaskComplete(it)
                                confettiKey++
                            },
                            onShowActions = { actionsFor = it },
                            onOpenTask = onOpenTask
                        )
                    }
                }
            }
        }

        ConfettiBurst(confettiKey, origin = androidx.compose.ui.geometry.Offset(0.5f, 0.5f))
    }

    actionsFor?.let { task ->
        AlertDialog(
            onDismissRequest = { actionsFor = null },
            title = { Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            confirmButton = {
                TextButton(onClick = { actionsFor = null; onEditTask(task.id) }) { Text("Edit") }
            },
            dismissButton = {
                TextButton(
                    onClick = { actionsFor = null; viewModel.onTaskDelete(task.id) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            }
        )
    }
}

/** Connected button group: the selected half morphs to a pill, the other keeps its squarer outer corners. */
@Composable
private fun ViewModeToggle(mode: TasksViewMode, onChange: (TasksViewMode) -> Unit) {
    val options = listOf(
        Triple(TasksViewMode.LIST, Icons.Rounded.ViewAgenda, "List view"),
        Triple(TasksViewMode.MATRIX, Icons.Rounded.GridView, "Priority matrix")
    )
    Row(
        Modifier.padding(end = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, (value, icon, description) ->
            ToggleButton(
                checked = mode == value,
                onCheckedChange = { onChange(value) },
                shapes = if (index == 0) {
                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                } else {
                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = Spacing.md),
                modifier = Modifier.semantics { contentDescription = description }
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(ToggleButtonDefaults.IconSize))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryFilter(selected: TaskCategory?, onSelect: (TaskCategory?) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All") }, shape = CircleShape)
        TaskCategory.entries.forEach { category ->
            FilterChip(
                selected = selected == category,
                onClick = { onSelect(category) },
                label = { Text(category.label) },
                shape = CircleShape,
                leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(category.color())) }
            )
        }
    }
}

@Composable
private fun TaskList(
    sections: Map<TaskCategory, List<Task>>,
    onComplete: (String) -> Unit,
    onShowActions: (Task) -> Unit,
    onOpenTask: (String) -> Unit
) {
    val entrance = rememberListEntrance()
    // One running order down the whole list, headers included, for the entrance
    val order = remember(sections) {
        var n = 0
        buildMap { sections.forEach { (category, tasks) -> put("header-$category", n++); tasks.forEach { put(it.id, n++) } } }
    }
    LazyColumn(
        contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.sm, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        modifier = Modifier.fillMaxSize()
    ) {
        sections.forEach { (category, tasks) ->
            item(key = "header-$category") {
                SectionHeader(
                    category.label,
                    tasks.size,
                    accent = category.color(),
                    modifier = Modifier
                        .animateItem()
                        .enterInOrder(entrance, order["header-$category"] ?: 0)
                        .padding(top = Spacing.md, bottom = Spacing.xs)
                )
            }
            items(tasks, key = { it.id }) { task ->
                SwipeableTaskCard(
                    task = task,
                    onComplete = { onComplete(task.id) },
                    onShowActions = { onShowActions(task) },
                    onClick = { onOpenTask(task.id) },
                    modifier = Modifier.animateItem().enterInOrder(entrance, order[task.id] ?: 0)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableTaskCard(
    task: Task,
    onComplete: () -> Unit,
    onShowActions: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val currentOnComplete by rememberUpdatedState(onComplete)
    val currentOnShowActions by rememberUpdatedState(onShowActions)
    val scope = rememberCoroutineScope()
    val dismissState = rememberSwipeToDismissBoxState()
    val shape = RoundedCornerShape(20.dp)
    // Tapping the circle plays the tick before the task actually goes
    var completing by remember { mutableStateOf(false) }
    LaunchedEffect(completing) {
        if (!completing) return@LaunchedEffect
        delay(COMPLETE_ANIMATION_MS)
        currentOnComplete()
        // A repeating task stays in the list with its next date, so the circle empties again
        delay(COMPLETE_ANIMATION_MS)
        completing = false
    }
    val struck by animateFloatAsState(if (completing) 1f else 0f, tween(320, delayMillis = 120), label = "strike")

    SwipeToDismissBox(
        state = dismissState,
        modifier = modifier,
        onDismiss = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    currentOnComplete()
                }
                // Left swipe only reveals actions; the card snaps back
                SwipeToDismissBoxValue.EndToStart -> {
                    currentOnShowActions()
                    scope.launch { dismissState.reset() }
                }
                SwipeToDismissBoxValue.Settled -> Unit
            }
        },
        backgroundContent = {
            val toEnd = dismissState.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val container = if (toEnd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
            val tint = if (toEnd) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(container)
                    .padding(horizontal = Spacing.lg),
                contentAlignment = if (toEnd) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Icon(if (toEnd) Icons.Rounded.Check else Icons.Rounded.Edit, contentDescription = null, tint = tint)
                    Text(if (toEnd) "Done" else "Edit or delete", color = tint, style = MaterialTheme.typography.labelLarge)
                }
            }
        },
        content = {
            Surface(
                shape = shape,
                // Opaque so the swipe background only shows once the card moves
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .sharedTaskCard(task.id, shape)
                    .fillMaxWidth()
                    .clip(shape)
                    .clickable(onClick = onClick)
                    // Swipes aren't reachable with TalkBack, so offer the same actions in its menu
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction("Complete task") { currentOnComplete(); true },
                            CustomAccessibilityAction("Edit or delete") { currentOnShowActions(); true }
                        )
                    }
            ) {
                Row(
                    Modifier.padding(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md)
                ) {
                    CompleteButton(task.category.color(), checked = completing) {
                        if (!completing) {
                            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                            completing = true
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        val strikeColor = MaterialTheme.colorScheme.onSurfaceVariant
                        var titleLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
                        Text(
                            task.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = lerp(MaterialTheme.colorScheme.onSurface, strikeColor, struck),
                            onTextLayout = { titleLayout = it },
                            modifier = Modifier
                                .sharedTaskTitle(task.id)
                                // A line drawn through the title as it's ticked off, one line of text after another
                                .drawWithContent {
                                    drawContent()
                                    val layout = titleLayout ?: return@drawWithContent
                                    if (struck <= 0f) return@drawWithContent
                                    val lines = layout.lineCount
                                    for (i in 0 until lines) {
                                        val part = (struck * lines - i).coerceIn(0f, 1f)
                                        if (part <= 0f) break
                                        val left = layout.getLineLeft(i)
                                        val right = layout.getLineRight(i)
                                        val y = (layout.getLineTop(i) + layout.getLineBottom(i)) / 2
                                        drawLine(
                                            strikeColor,
                                            Offset(left, y),
                                            Offset(left + (right - left) * part, y),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                    }
                                }
                        )
                        TaskAttributeRow(task)
                    }
                    QuadrantBadge(task.quadrant)
                }
            }
        }
    )
}

/**
 * Hollow circle in the category colour; tapping it completes the task. Once [checked] it fills,
 * draws a tick through itself and throws out a little ring of sparks.
 */
@Composable
private fun CompleteButton(color: Color, checked: Boolean, onClick: () -> Unit) {
    val fill by animateFloatAsState(if (checked) 1f else 0f, tween(220, easing = FastOutSlowInEasing), label = "fill")
    val tick by animateFloatAsState(if (checked) 1f else 0f, tween(260, delayMillis = if (checked) 140 else 0), label = "tick")
    val pop = remember { Animatable(1f) }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(checked) {
        if (!checked) return@LaunchedEffect
        launch { burst.snapTo(0f); burst.animateTo(1f, tween(480, easing = FastOutSlowInEasing)) }
        pop.animateTo(0.8f, tween(90))
        pop.animateTo(1f, tween(380, easing = Overshoot))
    }
    val tickColor = MaterialTheme.colorScheme.surface
    Box(
        // 48dp touch target around a 26dp circle
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClickLabel = "Complete task", onClick = onClick)
            .semantics { stateDescription = if (checked) "Done" else "Not done" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(26.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
            val r = size.minDimension / 2
            val stroke = 2.dp.toPx()
            val b = burst.value
            if (b > 0f && b < 1f) {
                repeat(SPARKS) { i ->
                    val angle = i * (2 * PI / SPARKS)
                    val d = r * (1.15f + 0.75f * b)
                    drawCircle(
                        color.copy(alpha = 1f - b),
                        radius = 2.dp.toPx() * (1f - b * 0.5f),
                        center = center + Offset(cos(angle).toFloat() * d, sin(angle).toFloat() * d)
                    )
                }
            }
            drawCircle(color, radius = r - stroke / 2, style = Stroke(stroke))
            if (fill > 0f) drawCircle(color, radius = (r - stroke / 2) * fill)
            if (tick > 0f) {
                val check = Path().apply {
                    moveTo(size.width * 0.28f, size.height * 0.52f)
                    lineTo(size.width * 0.44f, size.height * 0.68f)
                    lineTo(size.width * 0.73f, size.height * 0.36f)
                }
                val measure = PathMeasure().apply { setPath(check, false) }
                val drawn = Path()
                measure.getSegment(0f, measure.length * tick, drawn, true)
                drawPath(drawn, tickColor, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private const val SPARKS = 8
private const val COMPLETE_ANIMATION_MS = 520L

@Composable
private fun MatrixView(matrix: Map<EisenhowerQuadrant, List<Task>>, onOpenTask: (String) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        listOf(
            EisenhowerQuadrant.URGENT_IMPORTANT to EisenhowerQuadrant.NOT_URGENT_IMPORTANT,
            EisenhowerQuadrant.URGENT_NOT_IMPORTANT to EisenhowerQuadrant.NEITHER
        ).forEach { (left, right) ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                QuadrantCell(left, matrix[left].orEmpty(), onOpenTask, Modifier.weight(1f).fillMaxHeight())
                QuadrantCell(right, matrix[right].orEmpty(), onOpenTask, Modifier.weight(1f).fillMaxHeight())
            }
        }
        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun QuadrantCell(
    quadrant: EisenhowerQuadrant,
    tasks: List<Task>,
    onOpenTask: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val (container, content) = quadrant.colors()
    Surface(modifier = modifier.heightIn(min = 180.dp), shape = RoundedCornerShape(24.dp), color = container, contentColor = content) {
        Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(quadrant.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(tasks.size.toString(), style = MaterialTheme.typography.titleMedium)
            }
            Text(quadrant.hint, style = MaterialTheme.typography.bodySmall, color = content.copy(alpha = 0.7f))
            Spacer(Modifier.height(Spacing.xs))
            if (tasks.isEmpty()) {
                Text("Nothing here", style = MaterialTheme.typography.bodyMedium, color = content.copy(alpha = 0.6f))
            }
            tasks.take(MATRIX_PREVIEW).forEach { task ->
                Text(
                    "• ${task.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpenTask(task.id) }
                        .padding(vertical = Spacing.xs)
                )
            }
            if (tasks.size > MATRIX_PREVIEW) {
                Text("+${tasks.size - MATRIX_PREVIEW} more", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private const val MATRIX_PREVIEW = 4

@Composable
private fun EmptyTasks(selected: TaskCategory?, onAddTask: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(Spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyArt(
            Icons.Rounded.Check,
            EmptyMotion.ORBIT,
            container = MaterialTheme.colorScheme.primaryContainer,
            content = MaterialTheme.colorScheme.onPrimaryContainer,
            accent = MaterialTheme.colorScheme.tertiary
        )
        Text(if (selected == null) "All clear" else "No ${selected.label} tasks", style = MaterialTheme.typography.titleLarge)
        Text(
            "Add something and it'll show up here.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(Spacing.md))
        FilledTonalButton(onClick = onAddTask, shapes = ButtonDefaults.shapes()) { Text("Add a task") }
    }
}
