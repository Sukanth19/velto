package com.decisionexecution.app.presentation.applimits

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.decisionexecution.app.domain.service.AppEvent
import com.decisionexecution.app.domain.service.dailyForegroundMillis
import com.decisionexecution.app.domain.service.foregroundMillis
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads Android's usage event log (needs the user to grant usage access in system settings) and
 * turns it into the plain [AppEvent]s the limit logic works with.
 */
@Singleton
class UsageReader @Inject constructor(@ApplicationContext private val context: Context) {

    private val usageStats = context.getSystemService(UsageStatsManager::class.java)

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Events between the two times, oldest first; empty without usage access */
    fun events(from: Long, to: Long): List<AppEvent> {
        val log = runCatching { usageStats.queryEvents(from, to) }.getOrNull() ?: return emptyList()
        val events = mutableListOf<AppEvent>()
        val event = UsageEvents.Event()
        while (log.hasNextEvent()) {
            log.getNextEvent(event)
            val kind = when (event.eventType) {
                EVENT_RESUMED -> AppEvent.Kind.OPENED
                EVENT_PAUSED, EVENT_STOPPED -> AppEvent.Kind.CLOSED
                EVENT_SCREEN_OFF -> AppEvent.Kind.SCREEN_OFF
                else -> continue
            }
            events += AppEvent(event.packageName.orEmpty(), event.timeStamp, kind, event.className.orEmpty())
        }
        return events
    }

    /** Time in front so far today, in milliseconds, for every app that has any */
    fun usageToday(now: Long = System.currentTimeMillis()): Map<String, Long> {
        val midnight = startOfDay(now)
        // Look back a little so an app opened just before midnight still counts from midnight on
        return foregroundMillis(events(midnight - LOOK_BEFORE_MIDNIGHT, now), midnight, now)
    }

    /**
     * Time in front per day for the last [days] days including today, oldest first, in
     * milliseconds. Android only keeps the log for a week or two, so older days may come back empty.
     */
    fun usageByDay(days: Int, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): List<Map<String, Long>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val starts = (days - 1 downTo 0).map { today.minusDays(it.toLong()).atStartOfDay(zone).toInstant().toEpochMilli() }
        return dailyForegroundMillis(events(starts.first() - LOOK_BEFORE_MIDNIGHT, now), starts, now)
    }

    companion object {
        // The raw values, since the named ACTIVITY_* constants only exist from API 29 (the values are older)
        private const val EVENT_RESUMED = 1
        private const val EVENT_PAUSED = 2
        private const val EVENT_SCREEN_OFF = 16
        private const val EVENT_STOPPED = 23
        private const val LOOK_BEFORE_MIDNIGHT = 2 * 60 * 60 * 1000L

        fun startOfDay(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
            Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()

        fun usageAccessIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

        fun canDrawOverlays(context: Context): Boolean = Settings.canDrawOverlays(context)

        fun overlayIntent(context: Context): Intent =
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
    }
}
