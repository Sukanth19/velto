package com.decisionexecution.app.presentation.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.size
import androidx.glance.layout.width
import com.decisionexecution.app.MainActivity
import com.decisionexecution.app.domain.repository.HabitRepository
import com.decisionexecution.app.domain.repository.InboxRepository
import com.decisionexecution.app.domain.repository.MoodRepository
import com.decisionexecution.app.domain.repository.PreferencesRepository
import com.decisionexecution.app.domain.usecase.GetProgressUseCase
import com.decisionexecution.app.domain.service.FocusSessionManager
import com.decisionexecution.app.domain.usecase.CompleteTaskUseCase
import com.decisionexecution.app.domain.usecase.GetBestTaskUseCase
import com.decisionexecution.app.domain.usecase.GetInsightsUseCase
import com.decisionexecution.app.domain.usecase.GetProductivityMetricsUseCase
import com.decisionexecution.app.domain.usecase.GetTopThreeTasksUseCase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Glance widgets can't be constructor-injected, so they reach the graph through this. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun getBestTaskUseCase(): GetBestTaskUseCase
    fun focusSessionManager(): FocusSessionManager
    fun getTopThreeTasksUseCase(): GetTopThreeTasksUseCase
    fun completeTaskUseCase(): CompleteTaskUseCase
    fun getProductivityMetricsUseCase(): GetProductivityMetricsUseCase
    fun getInsightsUseCase(): GetInsightsUseCase
    fun preferencesRepository(): PreferencesRepository
    fun habitRepository(): HabitRepository
    fun moodRepository(): MoodRepository
    fun inboxRepository(): InboxRepository
    fun getProgressUseCase(): GetProgressUseCase
}

internal fun Context.widgetEntryPoint(): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, WidgetEntryPoint::class.java)

internal fun deepLinkAction(context: Context, uri: String): Action =
    actionStartActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(uri), context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    )

/**
 * Best task with a Just Start button. Tapping the task opens its details.
 */
class BestTaskWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // A failed or slow load shows the last known task rather than a broken widget
        val state = loadBestTaskWidgetState(BestTaskWidgetCache(context), LOAD_TIMEOUT_MILLIS) {
            bestTaskWidgetState(context.widgetEntryPoint().getBestTaskUseCase()().first())
        }
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { BestTaskContent(context, state) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { BestTaskContent(context, WidgetSamples.bestTask) } }
    }

    private companion object {
        const val LOAD_TIMEOUT_MILLIS = 5_000L
    }
}

/**
 * Current focus session with a live countdown, or a way to start one. Tapping opens Focus.
 */
class FocusTimerWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = runCatching {
            val manager = context.widgetEntryPoint().focusSessionManager()
            manager.sync()
            timerWidgetState(manager.sessionState.value)
        }.getOrElse { TimerWidgetState.Idle }
        val palette = context.widgetPalette()
        provideContent {
            VeltoWidgetTheme(palette) {
                TimerContent(context, state, (state as? TimerWidgetState.Active)?.let { countdownViews(context, it) })
            }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { TimerContent(context, WidgetSamples.timer) } }
    }
}

/**
 * Focus time against the daily goal, tasks done today and the streak.
 */
class TodayWidget : GlanceAppWidget() {

    // The goal bar is measured against the widget's real width
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = runCatching { loadTodayWidgetState(context.widgetEntryPoint()) }
            .getOrElse { TodayWidgetState(0, 0, 0, 0) }
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { TodayContent(context, state) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { TodayContent(context, WidgetSamples.today) } }
    }
}

internal suspend fun loadTodayWidgetState(entryPoint: WidgetEntryPoint): TodayWidgetState {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    val metrics = entryPoint.getProductivityMetricsUseCase()(start, end, CONSISTENCY_DAYS).first()
    val insights = entryPoint.getInsightsUseCase()(today, zone).first()
    val goal = entryPoint.preferencesRepository().getPreferences().first().dailyFocusGoalMinutes
    return TodayWidgetState(metrics.totalFocusTime, goal, metrics.completedTasks, insights.streakDays)
}

private const val CONSISTENCY_DAYS = 7

/**
 * The three best tasks with a checkbox each, so small wins can be ticked off from the home screen.
 */
class TopTasksWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val rows = runCatching { topTaskRows(context.widgetEntryPoint().getTopThreeTasksUseCase()().first()) }
            .getOrElse { emptyList() }
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { TopTasksContent(context, rows) } }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val palette = context.widgetPalette()
        provideContent { VeltoWidgetTheme(palette) { TopTasksContent(context, WidgetSamples.topTasks) } }
    }
}

/**
 * Widgets that the periodic refresh keeps current; the timer widget redraws itself with a Chronometer.
 */
abstract class RefreshedWidgetReceiver : GlanceAppWidgetReceiver() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        BestTaskWidgetUpdateWorker.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // Only stop the refresh once the last widget of any refreshed kind is gone
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val manager = GlanceAppWidgetManager(context)
                val remaining = refreshedWidgets().sumOf { manager.getGlanceIds(it::class.java).size }
                if (remaining == 0) BestTaskWidgetUpdateWorker.cancel(context)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Every widget the periodic refresh redraws */
fun refreshedWidgets(): List<GlanceAppWidget> = listOf(
    BestTaskWidget(), TodayWidget(), TopTasksWidget(), HabitsWidget(), MoodWidget(), CaptureWidget(), LevelWidget()
)

class BestTaskWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BestTaskWidget()
}

class TodayWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

class TopTasksWidgetReceiver : RefreshedWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TopTasksWidget()
}

class FocusTimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FocusTimerWidget()
}
