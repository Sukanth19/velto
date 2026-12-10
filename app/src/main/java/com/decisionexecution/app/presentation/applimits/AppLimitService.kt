package com.decisionexecution.app.presentation.applimits

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.repository.AppLimitRepository
import com.decisionexecution.app.domain.service.ForegroundTracker
import com.decisionexecution.app.domain.service.allowanceMillis
import com.decisionexecution.app.domain.service.usageMinutesLeft
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/**
 * Watches which app is in front, about once a second while the screen is on, and opens the lock
 * screen over an app that has used up today's allowance. Runs as a foreground service so Android
 * doesn't stop it, with a minimised notification.
 */
@AndroidEntryPoint
class AppLimitService : Service() {

    @Inject lateinit var repository: AppLimitRepository
    @Inject lateinit var reader: UsageReader
    @Inject lateinit var notifications: AppLimitNotifications

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val pill by lazy { CountdownPill(this) }
    private var loop: Job? = null

    private val tracker = ForegroundTracker()
    private var lastQuery = 0L
    private var usageCache: Map<String, Long> = emptyMap()
    private var usageCacheAt = 0L
    private var usageCacheDay = 0L
    private var lastLockPackage: String? = null
    private var lastLockAt = 0L
    // "<package>@<allowance>" already warned about, so each extra unlock gets its own warning
    private val warned = mutableSetOf<String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val settings = repository.currentSettings()
        ServiceCompat.startForeground(
            this,
            AppLimitNotifications.WATCH_ID,
            notifications.watching(settings.limits.size),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        if (!settings.active || !reader.hasUsageAccess()) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        if (loop?.isActive != true) loop = scope.launch { watch() }
        // Brought back by Android after being killed, the loop simply starts again
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        pill.hide()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun watch() {
        val power = getSystemService(PowerManager::class.java)
        val start = System.currentTimeMillis()
        // Work out what's in front right now from the last little while
        tracker.feed(reader.events(start - SEED_WINDOW, start))
        lastQuery = start
        while (scope.isActive) {
            val settings = repository.currentSettings()
            if (!settings.active || !reader.hasUsageAccess()) {
                stopSelf()
                return
            }
            if (!power.isInteractive) {
                pill.hide()
                delay(SCREEN_OFF_TICK)
                continue
            }
            val now = System.currentTimeMillis()
            tracker.feed(reader.events(lastQuery, now))
            lastQuery = now
            val app = tracker.current
            val limit = app?.takeIf { it != packageName }?.let(settings::limitFor)
            if (limit != null && settings.quietHours.isQuiet(LocalTime.now())) {
                // Quiet hours: locked whatever's left, and no countdown to watch
                pill.hide()
                lock(limit.packageName, limit.label, now)
            } else if (limit != null) {
                val used = usedToday(limit.packageName, now)
                val allowance = allowanceMillis(limit.limitOn(LocalDate.now()), repository.bonusMinutes(limit.packageName))
                val left = usageMinutesLeft(used, allowance)
                val counting = settings.showCountdown && used < allowance && left < WARN_MINUTES &&
                    UsageReader.canDrawOverlays(this)
                if (counting) pill.show(limit.packageName, limit.label, allowance - used) else pill.hide()
                when {
                    used >= allowance -> lock(limit.packageName, limit.label, now)
                    // The countdown already says it on screen, so the notification is only for when it can't
                    left < WARN_MINUTES && warned.add("${limit.packageName}@$allowance") && !counting ->
                        notifications.nearlyOut(limit.packageName, limit.label, left + 1)
                }
            } else {
                pill.hide()
            }
            delay(TICK)
        }
    }

    /**
     * Today's time in front for one app. The full count reads the whole day's log, so it's
     * refreshed now and then and the current stretch is added on top in between.
     */
    private fun usedToday(pkg: String, now: Long): Long {
        val day = UsageReader.startOfDay(now)
        if (now - usageCacheAt > CACHE_MILLIS || day != usageCacheDay) {
            usageCache = reader.usageToday(now)
            usageCacheAt = now
            if (day != usageCacheDay) warned.clear()
            usageCacheDay = day
        }
        val running = if (tracker.current == pkg) (now - maxOf(usageCacheAt, tracker.since)).coerceAtLeast(0L) else 0L
        return (usageCache[pkg] ?: 0L) + running
    }

    private suspend fun lock(pkg: String, label: String, now: Long) {
        // The lock screen takes a moment to come up and push the app out of the way
        if (pkg == lastLockPackage && now - lastLockAt < RELOCK_GAP) return
        lastLockPackage = pkg
        lastLockAt = now
        if (!UsageReader.canDrawOverlays(this)) {
            notifications.overLimit(pkg, label)
            return
        }
        withContext(Dispatchers.Main) { launchOverApps(LockActivity.intent(this@AppLimitService, pkg)) }
    }

    /**
     * Since Android 15, holding "display over other apps" only lets a background app open an
     * activity while it has a window showing, so a 1px invisible one is put up for the moment it
     * takes to launch.
     */
    private fun launchOverApps(intent: Intent) {
        val windows = getSystemService(WindowManager::class.java)
        val pixel = View(this)
        val added = runCatching {
            windows.addView(
                pixel,
                WindowManager.LayoutParams(
                    1, 1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT
                )
            )
        }.isSuccess
        runCatching { startActivity(intent) }
        if (added) pixel.postDelayed({ runCatching { windows.removeView(pixel) } }, PIXEL_MILLIS)
    }

    companion object {
        private const val TICK = 1_000L
        private const val SCREEN_OFF_TICK = 5_000L
        private const val SEED_WINDOW = 60 * 60 * 1000L
        private const val CACHE_MILLIS = 30_000L
        private const val RELOCK_GAP = 2_000L
        private const val PIXEL_MILLIS = 1_500L
        private const val WARN_MINUTES = AppLimitSettings.WARN_MINUTES

        /** Whether the watcher is up in this process */
        @Volatile var running = false
            private set

        /** Returns false if Android wouldn't allow starting it right now */
        fun start(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, AppLimitService::class.java))
        }.isSuccess

        fun stop(context: Context) {
            context.stopService(Intent(context, AppLimitService::class.java))
        }
    }
}
