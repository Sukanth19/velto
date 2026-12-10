package com.decisionexecution.app.presentation.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat

/** Something Android needs the user to allow before an alarm can ring properly, and where to allow it */
enum class AlarmPermission(val title: String, val body: String) {
    NOTIFICATIONS("Turn on notifications", "Alarms ring through a notification, so they're silent without it"),
    EXACT_ALARMS("Allow alarms & reminders", "So it rings right on time instead of up to a few minutes late"),
    FULL_SCREEN("Allow full-screen alarms", "So it fills the screen when your phone is locked, like a clock alarm");

    fun settingsIntent(context: Context): Intent = when (this) {
        NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        EXACT_ALARMS -> TaskAlarmScheduler.exactAlarmSettingsIntent(context) ?: appDetails(context)
        FULL_SCREEN -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
        } else appDetails(context)
    }

    private fun appDetails(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    companion object {
        /** The ones still missing, most important first */
        fun missing(context: Context): List<AlarmPermission> = buildList {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) add(NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
            ) add(EXACT_ALARMS)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                !context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
            ) add(FULL_SCREEN)
        }
    }
}
