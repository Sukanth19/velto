package com.decisionexecution.app.presentation.applimits

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.decisionexecution.app.domain.model.PendingFocusUnlock
import com.decisionexecution.app.domain.repository.AppLimitRepository
import com.decisionexecution.app.domain.repository.PerformanceRepository
import com.decisionexecution.app.domain.service.nextUnlockMinutes
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps the watcher service running exactly when there are limits to enforce, and pays out focus
 * unlocks: once enough focus time is recorded after the user took the challenge, the app gets its
 * extra minutes. Reading the recorded sessions (rather than listening for a timer event) means an
 * unlock still comes through if the process died mid-session.
 */
@Singleton
class AppLimitController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AppLimitRepository,
    private val performanceRepository: PerformanceRepository,
    private val reader: UsageReader,
    private val notifications: AppLimitNotifications
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun start(scope: CoroutineScope) {
        scope.launch {
            repository.settings().map { it.active }.distinctUntilChanged().collect { refresh() }
        }
        scope.launch {
            // The watching notification names how many apps are limited; keep it true as limits come and go
            repository.settings().map { it.limits.size }.distinctUntilChanged().collect { count ->
                if (AppLimitService.running && repository.currentSettings().active) notifications.reshowWatching(count)
            }
        }
        scope.launch {
            repository.pendingFocusUnlock()
                .flatMapLatest { pending ->
                    if (pending == null) flowOf(null)
                    else performanceRepository.getTotalFocusTimeInPeriod(pending.sinceMillis, Long.MAX_VALUE).map { pending to it }
                }
                .collect { progress -> progress?.let { (pending, minutes) -> payOut(pending, minutes) } }
        }
    }

    /** Starts or stops the watcher to match the settings and permissions as they are now */
    fun refresh() {
        if (repository.currentSettings().active && reader.hasUsageAccess()) AppLimitService.start(context)
        else AppLimitService.stop(context)
    }

    private suspend fun payOut(pending: PendingFocusUnlock, focusedMinutes: Int) {
        // A challenge taken yesterday and never finished doesn't carry over
        val now = System.currentTimeMillis()
        if (pending.sinceMillis < UsageReader.startOfDay(now)) {
            repository.setPendingFocusUnlock(null)
            return
        }
        if (!isEarned(pending, focusedMinutes)) return
        val settings = repository.currentSettings()
        val minutes = nextUnlockMinutes(settings.unlockMinutes, repository.unlockCount(pending.packageName), settings.shrinkUnlocks)
        repository.grantUnlock(pending.packageName, minutes)
        repository.setPendingFocusUnlock(null)
        val label = settings.limitFor(pending.packageName)?.label ?: pending.packageName
        notifications.unlocked(pending.packageName, label, minutes)
    }
}

/** Whether the focus put in since the challenge started covers it */
internal fun isEarned(pending: PendingFocusUnlock, focusedMinutes: Int): Boolean = focusedMinutes >= pending.requiredMinutes

/** Picks the watcher back up after a restart, an app update, or its notification being swiped away */
@AndroidEntryPoint
class AppLimitBootReceiver : BroadcastReceiver() {
    @Inject lateinit var controller: AppLimitController
    @Inject lateinit var repository: AppLimitRepository
    @Inject lateinit var notifications: AppLimitNotifications

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> controller.refresh()
            AppLimitNotifications.ACTION_WATCH_DISMISSED -> {
                val settings = repository.currentSettings()
                if (!settings.active) return
                if (AppLimitService.running) notifications.reshowWatching(settings.limits.size) else controller.refresh()
            }
        }
    }
}
