package com.decisionexecution.app.presentation.widget

import com.decisionexecution.app.domain.model.ThemePalette
import androidx.glance.appwidget.GlanceAppWidgetManager
import android.os.Build
import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.decisionexecution.app.domain.service.FocusSessionManager
import com.decisionexecution.app.domain.repository.HabitRepository
import com.decisionexecution.app.domain.repository.InboxRepository
import com.decisionexecution.app.domain.repository.MoodRepository
import com.decisionexecution.app.domain.repository.PreferencesRepository
import com.decisionexecution.app.domain.usecase.GetProgressUseCase
import com.decisionexecution.app.domain.usecase.GetBestTaskUseCase
import com.decisionexecution.app.domain.usecase.GetInsightsUseCase
import com.decisionexecution.app.domain.usecase.GetProductivityMetricsUseCase
import com.decisionexecution.app.domain.usecase.GetTopThreeTasksUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Refreshes widgets as soon as what they show changes, while the app process is alive.
 */
@Singleton
class WidgetUpdater @Inject constructor(
    @ApplicationContext private val context: Context,
    private val getBestTaskUseCase: GetBestTaskUseCase,
    private val focusSessionManager: FocusSessionManager,
    private val getTopThreeTasksUseCase: GetTopThreeTasksUseCase,
    private val getProductivityMetricsUseCase: GetProductivityMetricsUseCase,
    private val getInsightsUseCase: GetInsightsUseCase,
    private val preferencesRepository: PreferencesRepository,
    private val habitRepository: HabitRepository,
    private val moodRepository: MoodRepository,
    private val inboxRepository: InboxRepository,
    private val getProgressUseCase: GetProgressUseCase
) {
    fun start(scope: CoroutineScope) {
        scope.launch {
            // Widgets follow the palette chosen in Settings, so a change redraws them all
            preferencesRepository.getPreferences().map { it.themePalette }.distinctUntilChanged().drop(1)
                .collect { safely { refreshedWidgets().forEach { it.updateAll(context) }; FocusTimerWidget().updateAll(context) } }
        }
        scope.launch {
            preferencesRepository.getPreferences().map { it.themePalette }.distinctUntilChanged()
                .collect { palette -> safely { publishPreviews(context, palette) } }
        }
        scope.launch {
            getBestTaskUseCase()
                .map(::bestTaskWidgetState)
                .distinctUntilChanged()
                .collect { safely { BestTaskWidget().updateAll(context) } }
        }
        scope.launch {
            focusSessionManager.sessionState
                .map(::timerWidgetKey)
                .distinctUntilChanged()
                // The first value is whatever the widget already shows
                .drop(1)
                .collect { safely { FocusTimerWidget().updateAll(context) } }
        }
        scope.launch {
            getTopThreeTasksUseCase()
                .map(::topTaskRows)
                .distinctUntilChanged()
                .collect { safely { TopTasksWidget().updateAll(context) } }
        }
        scope.launch {
            // Today's bounds are fixed when the app starts; the periodic refresh rolls them over at midnight
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            combine(
                getProductivityMetricsUseCase(start, end, 7),
                getInsightsUseCase(today, zone),
                preferencesRepository.getPreferences()
            ) { metrics, insights, prefs ->
                TodayWidgetState(metrics.totalFocusTime, prefs.dailyFocusGoalMinutes, metrics.completedTasks, insights.streakDays)
            }
                .distinctUntilChanged()
                .collect { safely { TodayWidget().updateAll(context) } }
        }
        val today = LocalDate.now()
        scope.launch {
            habitRepository.getHabits(today)
                .map { habitWidgetRows(it, today) }
                .distinctUntilChanged()
                .collect { safely { HabitsWidget().updateAll(context) } }
        }
        scope.launch {
            moodRepository.getEntry(today)
                .distinctUntilChanged()
                .collect { safely { MoodWidget().updateAll(context) } }
        }
        scope.launch {
            inboxRepository.getItems()
                .map { it.size }
                .distinctUntilChanged()
                .collect { safely { CaptureWidget().updateAll(context) } }
        }
        scope.launch {
            getProgressUseCase()
                .map { it.level }
                .distinctUntilChanged()
                .collect { safely { LevelWidget().updateAll(context) } }
        }
    }

    // A widget refresh failing must never take the app down
    private suspend fun safely(block: suspend () -> Unit) {
        runCatching { block() }
    }
}

/**
 * Fallback refresh for every widget except the timer when the app isn't running:
 * the best task can change without user action as tasks age, today's stats reset at midnight,
 * and the spec allows up to 15 minutes. Keeps its old name so already-scheduled work still resolves.
 */
class BestTaskWidgetUpdateWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = try {
        refreshedWidgets().forEach { it.updateAll(applicationContext) }
        Result.success()
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "best_task_widget_refresh"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BestTaskWidgetUpdateWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(UNIQUE_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

/**
 * On Android 15+ the widget picker shows each widget drawn live from [GlanceAppWidget.providePreview]
 * once it's been handed over. Android limits how often that can happen, so it's done once per app
 * version and palette; older versions use the picture in each widget's info file instead.
 */
internal suspend fun publishPreviews(context: Context, palette: ThemePalette) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
    val prefs = context.getSharedPreferences("widget_previews", Context.MODE_PRIVATE)
    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode }.getOrDefault(0L)
    val key = "$version:${palette.name}"
    if (prefs.getString("published", null) == key) return
    val manager = GlanceAppWidgetManager(context)
    val results = PREVIEW_RECEIVERS.map { manager.setWidgetPreviews(it) }
    // Rate limited means try again another time; anything else is as done as it'll get
    if (results.none { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_RATE_LIMITED }) {
        prefs.edit().putString("published", key).apply()
    }
}

private val PREVIEW_RECEIVERS = listOf(
    BestTaskWidgetReceiver::class, FocusTimerWidgetReceiver::class, TodayWidgetReceiver::class, TopTasksWidgetReceiver::class,
    HabitsWidgetReceiver::class, MoodWidgetReceiver::class, CaptureWidgetReceiver::class, LevelWidgetReceiver::class
)
