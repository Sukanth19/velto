package com.decisionexecution.app.presentation.widget

import android.content.Context
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.layout.wrapContentSize
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.decisionexecution.app.R
import com.decisionexecution.app.domain.model.MoodEntry
import com.decisionexecution.app.domain.service.LevelProgress
import com.decisionexecution.app.domain.usecase.ExtendFocusSessionUseCase
import com.decisionexecution.app.presentation.components.moodLabel
import com.decisionexecution.app.presentation.navigation.DeepLinks

/*
 * What each widget shows, from its state alone, so the live widget, the picker preview and the
 * rendered thumbnails all draw the same thing.
 */

/** The best task, big, with Just Start under it and a cookie shape peeking in behind */
@Composable
fun BestTaskContent(context: Context, state: BestTaskWidgetState) {
    WidgetCard(deepLinkAction(context, state.taskId?.let(DeepLinks::openTask) ?: DeepLinks.HOME)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(GlanceModifier.defaultWeight()) {
                WidgetLabel("Up next", R.drawable.ic_widget_bolt)
                VSpace(6.dp)
                Text(
                    state.title,
                    maxLines = 3,
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            ShapeBadge(
                if (state.taskId != null) R.drawable.ic_widget_bolt else R.drawable.ic_widget_check,
                48.dp,
                container = GlanceTheme.colors.tertiaryContainer,
                content = GlanceTheme.colors.onTertiaryContainer
            )
        }
        state.details?.let {
            VSpace(4.dp)
            Text(it, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
        }
        Spacer(GlanceModifier.defaultWeight())
        if (state.taskId != null) {
            WidgetButton("Just start", R.drawable.ic_widget_play, deepLinkAction(context, DeepLinks.JUST_START), GlanceModifier.fillMaxWidth())
        } else {
            WidgetButton("Add a task", R.drawable.ic_widget_add, deepLinkAction(context, DeepLinks.ADD_TASK), GlanceModifier.fillMaxWidth())
        }
    }
}

/** A live countdown with its controls on the primary container, or an invitation to start one */
@Composable
fun TimerContent(context: Context, state: TimerWidgetState, countdown: RemoteViews? = null) {
    val active = state as? TimerWidgetState.Active
    WidgetCard(deepLinkAction(context, if (active == null) DeepLinks.JUST_START else DeepLinks.FOCUS), highlighted = active != null) {
        Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
            if (active == null) {
                ShapeBadge(R.drawable.ic_widget_timer, 64.dp, R.drawable.widget_shape_sunny)
                VSpace(10.dp)
                Text("Ready to focus", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Text("Tap to just start", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
            } else {
                WidgetLabel(active.label, color = GlanceTheme.colors.onPrimaryContainer)
                Text(
                    active.title,
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 13.sp, textAlign = TextAlign.Center)
                )
                if (countdown != null) {
                    // Without wrapContentSize the RemoteViews box fills the widget and pins the time top-left
                    AndroidRemoteViews(countdown, GlanceModifier.wrapContentSize())
                } else {
                    Text(clock(active.remainingMillis), style = TextStyle(color = GlanceTheme.colors.onPrimaryContainer, fontSize = 34.sp, fontWeight = FontWeight.Bold))
                }
                VSpace(6.dp)
                TimerControls(active)
            }
        }
    }
}

@Composable
private fun TimerControls(state: TimerWidgetState.Active) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (state.isBreak) {
            ControlButton(R.drawable.ic_widget_skip, "Skip break", TimerControlAction.STOP, primary = true)
            return@Row
        }
        ControlButton(R.drawable.ic_widget_stop, "End session", TimerControlAction.STOP, primary = false)
        Spacer(GlanceModifier.width(6.dp))
        if (state.isRunning) ControlButton(R.drawable.ic_widget_pause, "Pause", TimerControlAction.PAUSE, primary = true)
        else ControlButton(R.drawable.ic_widget_play, "Resume", TimerControlAction.RESUME, primary = true)
        Spacer(GlanceModifier.width(6.dp))
        ControlButton(R.drawable.ic_widget_add, "Add ${ExtendFocusSessionUseCase.DEFAULT_MINUTES} minutes", TimerControlAction.EXTEND, primary = false)
    }
}

@Composable
private fun ControlButton(icon: Int, description: String, command: String, primary: Boolean) {
    CircleIconButton(
        imageProvider = ImageProvider(icon),
        contentDescription = description,
        onClick = actionRunCallback<TimerControlAction>(actionParametersOf(TimerControlAction.COMMAND to command)),
        backgroundColor = if (primary) GlanceTheme.colors.primary else GlanceTheme.colors.surface,
        contentColor = if (primary) GlanceTheme.colors.onPrimary else GlanceTheme.colors.onSurface,
        modifier = GlanceModifier.size(if (primary) 46.dp else 36.dp)
    )
}

/** A system Chronometer counts down on its own, so the widget doesn't need per-minute updates */
fun countdownViews(context: Context, state: TimerWidgetState.Active): RemoteViews =
    RemoteViews(context.packageName, R.layout.widget_countdown).apply {
        setChronometer(R.id.countdown, SystemClock.elapsedRealtime() + state.remainingMillis, null, state.isRunning)
        setChronometerCountDown(R.id.countdown, true)
    }

private fun clock(millis: Long): String {
    val s = (millis / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

/** Today's focus as a big number and a thick bar against the goal, with tasks done and the streak */
@Composable
fun TodayContent(context: Context, state: TodayWidgetState) {
    WidgetCard(deepLinkAction(context, DeepLinks.HOME)) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                WidgetLabel("Today", R.drawable.ic_widget_timer)
                Text(state.focusLabel, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold))
                Text(
                    if (state.goalReached) "focused · goal reached" else "focused",
                    style = TextStyle(color = if (state.goalReached) GlanceTheme.colors.tertiary else GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)
                )
            }
            ShapeBadge(
                if (state.goalReached) R.drawable.ic_widget_check else R.drawable.ic_widget_spa,
                52.dp,
                R.drawable.widget_shape_flower,
                container = if (state.goalReached) GlanceTheme.colors.tertiaryContainer else GlanceTheme.colors.primaryContainer,
                content = if (state.goalReached) GlanceTheme.colors.onTertiaryContainer else GlanceTheme.colors.onPrimaryContainer
            )
        }
        Spacer(GlanceModifier.defaultWeight())
        WidgetBar(
            state.progress,
            color = if (state.goalReached) GlanceTheme.colors.tertiary else GlanceTheme.colors.primary,
            track = GlanceTheme.colors.secondaryContainer,
            width = innerWidth()
        )
        VSpace(8.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            WidgetPill(if (state.completedTasks == 1) "1 done" else "${state.completedTasks} done", R.drawable.ic_widget_check)
            state.streakLabel?.let {
                Spacer(GlanceModifier.width(6.dp))
                WidgetPill(
                    it,
                    R.drawable.ic_widget_flame,
                    container = GlanceTheme.colors.tertiaryContainer,
                    content = GlanceTheme.colors.onTertiaryContainer
                )
            }
        }
    }
}

/** The widget's width inside the card's padding, for things Glance can't size by fraction */
@Composable
private fun innerWidth(padding: Dp = 16.dp): Dp = (LocalSize.current.width - padding * 2).coerceAtLeast(40.dp)

/** The three best tasks as rounded rows, each with a box to tick it off right there */
@Composable
fun TopTasksContent(context: Context, rows: List<TopTaskRow>) {
    WidgetCard(null) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight().clickable(deepLinkAction(context, DeepLinks.HOME))) {
                WidgetLabel("Top tasks", R.drawable.ic_widget_bolt)
                Text(
                    if (rows.isEmpty()) "All clear" else "${rows.size} to go",
                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                )
            }
            CircleIconButton(
                imageProvider = ImageProvider(R.drawable.ic_widget_add),
                contentDescription = "Add task",
                onClick = deepLinkAction(context, DeepLinks.ADD_TASK),
                backgroundColor = GlanceTheme.colors.primary,
                contentColor = GlanceTheme.colors.onPrimary,
                modifier = GlanceModifier.size(40.dp)
            )
        }
        VSpace(8.dp)
        if (rows.isEmpty()) {
            Row(GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                ShapeBadge(R.drawable.ic_widget_check, 48.dp)
                Spacer(GlanceModifier.width(10.dp))
                Text("Nothing waiting on you", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
            }
        }
        rows.forEachIndexed { i, row ->
            if (i > 0) VSpace(6.dp)
            Row(
                GlanceModifier
                    .fillMaxWidth()
                    .rounded(GlanceTheme.colors.surfaceVariant, WidgetShape.ROW)
                    .padding(start = 2.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TickCircle(
                    done = false,
                    action = actionRunCallback<CompleteTopTaskAction>(actionParametersOf(CompleteTopTaskAction.TASK_ID to row.taskId)),
                    description = "Complete ${row.title}"
                )
                Column(GlanceModifier.defaultWeight().clickable(deepLinkAction(context, DeepLinks.openTask(row.taskId)))) {
                    Text(row.title, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium))
                    Text(row.quadrantLabel, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 11.sp))
                }
            }
        }
    }
}

/** Today's habits as tickable rows, with how many are done in the corner */
@Composable
fun HabitsContent(context: Context, rows: List<HabitWidgetRow>) {
    WidgetCard(deepLinkAction(context, DeepLinks.HABITS), padding = 14.dp) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetLabel("Habits", R.drawable.ic_widget_flame)
            Spacer(GlanceModifier.defaultWeight())
            if (rows.isNotEmpty()) {
                val done = rows.count { it.done }
                WidgetPill(
                    "$done/${rows.size}",
                    null,
                    container = if (done == rows.size) GlanceTheme.colors.tertiaryContainer else GlanceTheme.colors.secondaryContainer,
                    content = if (done == rows.size) GlanceTheme.colors.onTertiaryContainer else GlanceTheme.colors.onSecondaryContainer
                )
            }
        }
        VSpace(4.dp)
        if (rows.isEmpty()) {
            Column(GlanceModifier.fillMaxWidth().defaultWeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(R.drawable.ic_widget_flame, 52.dp, R.drawable.widget_shape_flower, GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
                VSpace(6.dp)
                Text("Add a habit in Velto", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
            }
        }
        rows.take(HABITS_SHOWN).forEach { row ->
            val toggle = actionRunCallback<ToggleHabitAction>(
                actionParametersOf(ToggleHabitAction.HABIT_ID to row.habitId, ToggleHabitAction.DONE to !row.done)
            )
            Row(GlanceModifier.fillMaxWidth().clickable(toggle), verticalAlignment = Alignment.CenterVertically) {
                TickCircle(row.done, toggle, if (row.done) "${row.name}, done. Untick" else "Tick off ${row.name}", GlanceTheme.colors.tertiary, size = 22.dp)
                Text(
                    row.name,
                    maxLines = 1,
                    style = TextStyle(
                        color = if (row.done) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                        fontSize = 14.sp,
                        fontWeight = if (row.done) FontWeight.Normal else FontWeight.Medium
                    )
                )
            }
        }
        if (rows.size > HABITS_SHOWN) {
            Text("+${rows.size - HABITS_SHOWN} more", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp))
        }
    }
}

private const val HABITS_SHOWN = 3

/** Five faces in rounded wells; the one picked today sits in the primary container */
@Composable
fun MoodContent(context: Context, mood: Int?) {
    WidgetCard(deepLinkAction(context, DeepLinks.JOURNAL), padding = 14.dp) {
        WidgetLabel("Mood")
        Text(
            mood?.let { "Feeling ${moodLabel(it).lowercase()}" } ?: "How's today?",
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        )
        Spacer(GlanceModifier.defaultWeight())
        // Five faces have to fit a 2x2 widget as well as a wide one
        val face = ((innerWidth(14.dp) - 8.dp) / 5).coerceIn(24.dp, 40.dp)
        Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            MoodEntry.SCALE.forEachIndexed { i, value ->
                if (i > 0) Spacer(GlanceModifier.width(2.dp))
                val selected = mood == value
                Box(
                    GlanceModifier
                        .size(face)
                        .rounded(if (selected) GlanceTheme.colors.primary else GlanceTheme.colors.surfaceVariant, WidgetShape.CIRCLE)
                        .clickable(actionRunCallback<LogMoodAction>(actionParametersOf(LogMoodAction.MOOD to value))),
                    contentAlignment = Alignment.Center
                ) {
                    Text(MOOD_EMOJI[value - 1], style = TextStyle(fontSize = (face.value * if (selected) 0.6f else 0.52f).sp, textAlign = TextAlign.Center))
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
    }
}

private val MOOD_EMOJI = listOf("😫", "😕", "😐", "🙂", "😄")

/** One big capture button on a shape, and how much is waiting to be sorted */
@Composable
fun CaptureContent(context: Context, count: Int) {
    val capture = deepLinkAction(context, DeepLinks.CAPTURE)
    WidgetCard(capture, padding = 14.dp) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetLabel("Inbox", R.drawable.ic_widget_inbox)
            Spacer(GlanceModifier.defaultWeight())
            if (count > 0) WidgetPill(count.toString(), null)
        }
        Spacer(GlanceModifier.defaultWeight())
        Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(GlanceModifier.clickable(capture), contentAlignment = Alignment.Center) {
                ShapeBadge(
                    R.drawable.ic_widget_add,
                    72.dp,
                    R.drawable.widget_shape_cookie,
                    container = GlanceTheme.colors.primary,
                    content = GlanceTheme.colors.onPrimary,
                    iconScale = 0.42f
                )
            }
        }
        VSpace(6.dp)
        Text(
            when (count) {
                0 -> "Capture a thought"
                1 -> "1 thought to sort"
                else -> "$count thoughts to sort"
            },
            maxLines = 1,
            modifier = GlanceModifier.fillMaxWidth(),
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center)
        )
        Spacer(GlanceModifier.defaultWeight())
    }
}

/** The level number on a sunburst, its title, and a bar to the next */
@Composable
fun LevelContent(context: Context, level: LevelProgress?) {
    WidgetCard(deepLinkAction(context, DeepLinks.PROGRESS), padding = 14.dp) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(56.dp), contentAlignment = Alignment.Center) {
                ShapeBadge(R.drawable.ic_widget_trophy, 56.dp, R.drawable.widget_shape_sunny, GlanceTheme.colors.primary, GlanceTheme.colors.primary, iconScale = 0f)
                Text(
                    (level?.level ?: 1).toString(),
                    style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(GlanceModifier.defaultWeight()) {
                WidgetLabel("Level")
                Text(level?.title ?: "Spark", maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Bold))
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        level?.let {
            WidgetPill("${it.totalXp} XP earned", R.drawable.ic_widget_trophy, GlanceTheme.colors.tertiaryContainer, GlanceTheme.colors.onTertiaryContainer)
            Spacer(GlanceModifier.defaultWeight())
        }
        WidgetBar(level?.fraction ?: 0f, GlanceTheme.colors.primary, GlanceTheme.colors.secondaryContainer, innerWidth(14.dp))
        VSpace(6.dp)
        Text(
            level?.let { "${it.xpToGo} XP to level ${it.level + 1}" } ?: "Earn XP by getting things done",
            maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)
        )
    }
}

/** Believable sample data for the widget picker's previews */
object WidgetSamples {
    val bestTask = BestTaskWidgetState("sample", "Finish the history essay", "Due tomorrow · Do first · ~45 min")
    val timer = TimerWidgetState.Active("Focus", "Finish the history essay", 18 * 60_000L + 42_000L, isRunning = true)
    val today = TodayWidgetState(focusMinutes = 85, goalMinutes = 120, completedTasks = 4, streakDays = 6)
    val topTasks = listOf(
        TopTaskRow("a", "Finish the history essay", "Tomorrow · Do first"),
        TopTaskRow("b", "Reply to Sam about Friday", "Quick win"),
        TopTaskRow("c", "Book the dentist", "Schedule")
    )
    val habits = listOf(
        HabitWidgetRow("1", "Drink water", true),
        HabitWidgetRow("2", "Read 20 pages", true),
        HabitWidgetRow("3", "Stretch", false)
    )
    const val MOOD = 4
    const val INBOX = 3
    val level = LevelProgress(level = 7, totalXp = 1_240, xpIntoLevel = 160, xpForNextLevel = 240)
}
