package com.decisionexecution.app.presentation.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.decisionexecution.app.R
import com.decisionexecution.app.domain.service.ALARM_SNOOZE_MINUTES
import com.decisionexecution.app.domain.service.formatMinuteOfDay
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The ringing itself: a notification on an alarm-sound channel that keeps sounding until it's
 * dealt with, and opens [AlarmActivity] full screen when the phone is locked or asleep. While the
 * phone is in use Android shows it as a heads-up banner with Done and Snooze instead.
 */
@Singleton
class TaskAlarmNotifier @Inject constructor(@ApplicationContext private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        val channel = NotificationChannel(CHANNEL_ID, "Task alarms", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Rings when a task's alarm is due"
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        manager.createNotificationChannel(channel)
    }

    fun ring(taskId: String, title: String, minuteOfDay: Int?) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            // No banner allowed, but the full-screen alarm can still come up on its own
            runCatching { context.startActivity(AlarmActivity.intent(context, taskId, title, minuteOfDay).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        val fullScreen = PendingIntent.getActivity(
            context,
            0,
            AlarmActivity.intent(context, taskId, title, minuteOfDay).setData(dataFor(taskId)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val time = minuteOfDay?.let { formatMinuteOfDay(it, DateFormat.is24HourFormat(context)) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(if (time != null) "It's $time. Time to get this done" else "Time to get this done")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .setOngoing(true)
            .setAutoCancel(false)
            .setTimeoutAfter(RING_MILLIS)
            .addAction(0, "Done", action(taskId, TaskAlarmReceiver.ACTION_DONE))
            .addAction(0, "Snooze $ALARM_SNOOZE_MINUTES min", action(taskId, TaskAlarmReceiver.ACTION_SNOOZE))
            .setDeleteIntent(action(taskId, TaskAlarmReceiver.ACTION_DISMISS))
            .build()
            // Keeps the alarm sound going round until it's answered, like a clock alarm
            .apply { flags = flags or Notification.FLAG_INSISTENT }
        runCatching { manager.notify(notificationId(taskId), notification) }
    }

    fun stop(taskId: String) = manager.cancel(notificationId(taskId))

    private fun action(taskId: String, action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, TaskAlarmReceiver::class.java)
            .setAction(action)
            .setData(dataFor(taskId))
            .putExtra(TaskAlarmReceiver.EXTRA_TASK_ID, taskId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun dataFor(taskId: String): Uri = Uri.parse("velto-alarm://ringing/${Uri.encode(taskId)}")

    companion object {
        const val CHANNEL_ID = "task_alarms"
        /** Stops ringing on its own after a while, like a clock alarm left alone */
        const val RING_MILLIS = 5 * 60_000L

        fun notificationId(taskId: String): Int = "alarm:$taskId".hashCode()
    }
}
