package com.decisionexecution.app.presentation.applimits

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.decisionexecution.app.MainActivity
import com.decisionexecution.app.R
import com.decisionexecution.app.presentation.navigation.DeepLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The quiet "watching your limits" notification the service needs to keep running, plus heads-ups
 * when an app is nearly out of time and when an unlock comes through.
 */
@Singleton
class AppLimitNotifications @Inject constructor(@ApplicationContext private val context: Context) {

    init {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(WATCH_CHANNEL, "App limits running", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Shown while Velto keeps an eye on your app limits"
                    setShowBadge(false)
                },
                NotificationChannel(ALERT_CHANNEL, "App limits", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When an app is nearly out of time, and when you unlock more"
                }
            )
        )
    }

    fun watching(appCount: Int): Notification = NotificationCompat.Builder(context, WATCH_CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("App limits on")
        .setContentText(if (appCount == 1) "Keeping an eye on 1 app" else "Keeping an eye on $appCount apps")
        .setOngoing(true)
        .setSilent(true)
        .setShowWhen(false)
        .setContentIntent(openApp(WATCH_ID, DeepLinks.APP_LIMITS))
        // Since Android 14 this can be swiped away; put it straight back (and the watcher, if it died)
        .setDeleteIntent(
            PendingIntent.getBroadcast(
                context,
                WATCH_ID,
                Intent(context, AppLimitBootReceiver::class.java).setAction(ACTION_WATCH_DISMISSED),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        )
        .build()

    /** Puts the watching notification back while the service is still running */
    fun reshowWatching(appCount: Int) {
        try {
            NotificationManagerCompat.from(context).notify(WATCH_ID, watching(appCount))
        } catch (e: SecurityException) {
            // Notifications denied; the watcher keeps going without one
        }
    }

    fun nearlyOut(packageName: String, label: String, minutesLeft: Int) = post(
        ALERT_ID_BASE + packageName.hashCode(),
        "$label: $minutesLeft min left today",
        "Then it locks until you earn more time",
        openApp(ALERT_ID_BASE, DeepLinks.APP_LIMITS)
    )

    fun unlocked(packageName: String, label: String, minutes: Int) {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
        val tap = launch?.let {
            PendingIntent.getActivity(context, packageName.hashCode(), it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
        post(ALERT_ID_BASE + packageName.hashCode(), "$label unlocked", "You earned $minutes more minutes. Nice focus.", tap)
    }

    /** Fallback when Velto can't open the lock screen on its own (no "display over other apps") */
    fun overLimit(packageName: String, label: String) = post(
        ALERT_ID_BASE + packageName.hashCode(),
        "$label is over today's limit",
        "Tap to earn a few more minutes",
        PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            LockActivity.intent(context, packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    )

    private fun post(id: Int, title: String, text: String, tap: PendingIntent?) {
        val notification = NotificationCompat.Builder(context, ALERT_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .apply { tap?.let(::setContentIntent) }
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            // Notifications denied; the lock itself still works
        }
    }

    private fun openApp(requestCode: Int, deepLink: String): PendingIntent = PendingIntent.getActivity(
        context,
        requestCode,
        Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    companion object {
        const val WATCH_ID = 1101
        const val ACTION_WATCH_DISMISSED = "com.decisionexecution.app.APP_LIMITS_WATCH_DISMISSED"
        private const val ALERT_ID_BASE = 1200
        private const val WATCH_CHANNEL = "app_limits_watch"
        private const val ALERT_CHANNEL = "app_limits"
    }
}
