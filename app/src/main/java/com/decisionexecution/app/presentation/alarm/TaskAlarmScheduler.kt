package com.decisionexecution.app.presentation.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.edit
import com.decisionexecution.app.MainActivity
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.repository.TaskRepository
import com.decisionexecution.app.domain.service.ALARM_SNOOZE_MINUTES
import com.decisionexecution.app.domain.service.planAlarms
import com.decisionexecution.app.presentation.navigation.DeepLinks
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps one system alarm booked for each active task with an alarm, by following the task list:
 * completing, deleting, editing, a repeating task moving on, or restoring a backup all come
 * through the same way, so no screen has to remember to book or cancel anything.
 *
 * What's booked is written down, because Android doesn't say which alarms an app has waiting.
 * A reboot wipes them all, so a forced pass books everything again.
 */
@Singleton
class TaskAlarmScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val taskRepository: TaskRepository
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Mutex()

    fun start(scope: CoroutineScope) {
        scope.launch {
            taskRepository.getAllTasks().collect { tasks -> runCatching { follow(tasks) } }
        }
    }

    /** Brings the booked alarms in line with [tasks], changing only what differs */
    internal suspend fun follow(tasks: List<Task>) = sync(tasks, force = false)

    /** Books every alarm again from scratch: after a reboot, a clock change or a permission change */
    suspend fun resync() = sync(taskRepository.getAllTasks().first(), force = true)

    /** Puts [taskId]'s alarm off for a few minutes */
    suspend fun snooze(taskId: String, now: Long = System.currentTimeMillis()) {
        lock.withLock {
            val snoozes = read(KEY_SNOOZES)
            snoozes.put(taskId, now + ALARM_SNOOZE_MINUTES * 60_000L)
            prefs.edit { putString(KEY_SNOOZES, snoozes.toString()) }
        }
        sync(taskRepository.getAllTasks().first(), force = false)
    }

    /** The alarm for [taskId] went off; its snooze, if that's what rang, is used up */
    suspend fun onRang(taskId: String) {
        lock.withLock {
            val snoozes = read(KEY_SNOOZES)
            val scheduled = read(KEY_SCHEDULED)
            if (snoozes.has(taskId) && snoozes.getLong(taskId) <= System.currentTimeMillis() + EARLY_MILLIS) snoozes.remove(taskId)
            scheduled.remove(taskId)
            prefs.edit {
                putString(KEY_SNOOZES, snoozes.toString())
                putString(KEY_SCHEDULED, scheduled.toString())
            }
        }
        // A repeating task's next date, or nothing; either way book what's next
        sync(taskRepository.getAllTasks().first(), force = false)
    }

    /** Stops a snoozed alarm coming back, once the task is dealt with */
    suspend fun clearSnooze(taskId: String) = lock.withLock {
        val snoozes = read(KEY_SNOOZES)
        if (snoozes.remove(taskId) != null) prefs.edit { putString(KEY_SNOOZES, snoozes.toString()) }
    }

    private suspend fun sync(tasks: List<Task>, force: Boolean) = lock.withLock {
        val now = System.currentTimeMillis()
        val snoozes = read(KEY_SNOOZES).toLongMap()
        val wanted = planAlarms(tasks, snoozes, now, ZoneId.systemDefault())
        val booked = if (force) emptyMap() else read(KEY_SCHEDULED).toLongMap()

        (booked.keys - wanted.keys).forEach(::cancel)
        if (force) (read(KEY_SCHEDULED).toLongMap().keys - wanted.keys).forEach(::cancel)
        wanted.forEach { (taskId, at) -> if (booked[taskId] != at) book(taskId, at) }

        // Snoozes for tasks that are gone or done, or that already rang, aren't needed any more
        val activeIds = tasks.map { it.id }.toSet()
        val keptSnoozes = snoozes.filter { (id, at) -> id in activeIds && at > now }
        prefs.edit {
            putString(KEY_SCHEDULED, JSONObject(wanted.mapValues { it.value }).toString())
            putString(KEY_SNOOZES, JSONObject(keptSnoozes.mapValues { it.value }).toString())
        }
    }

    private fun book(taskId: String, at: Long) {
        val operation = ringIntent(taskId, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        runCatching {
            if (canScheduleExact()) {
                // Shows as the next alarm in the status bar and the clock, and rings on time even in Doze
                alarms.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent(taskId)), operation)
            } else {
                // Without "Alarms & reminders" it may ring a few minutes late, which beats not at all
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
            }
        }
    }

    private fun cancel(taskId: String) {
        ringIntent(taskId, PendingIntent.FLAG_NO_CREATE)?.let { alarms.cancel(it); it.cancel() }
    }

    fun canScheduleExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    private fun ringIntent(taskId: String, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, TaskAlarmReceiver::class.java)
            .setAction(TaskAlarmReceiver.ACTION_RING)
            // The data makes each task's intent its own, whatever its id hashes to
            .setData(Uri.parse("velto-alarm://task/${Uri.encode(taskId)}"))
            .putExtra(TaskAlarmReceiver.EXTRA_TASK_ID, taskId),
        flag or PendingIntent.FLAG_IMMUTABLE
    )

    private fun showIntent(taskId: String): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(Intent.ACTION_VIEW, Uri.parse(DeepLinks.openTask(taskId)), context, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun read(key: String): JSONObject =
        runCatching { JSONObject(prefs.getString(key, null) ?: "{}") }.getOrElse { JSONObject() }

    private fun JSONObject.toLongMap(): Map<String, Long> =
        keys().asSequence().mapNotNull { key -> optLong(key, -1L).takeIf { it > 0 }?.let { key to it } }.toMap()

    companion object {
        private const val PREFS_NAME = "task_alarms"
        private const val KEY_SCHEDULED = "scheduled"
        private const val KEY_SNOOZES = "snoozes"
        /** Alarms can go off a moment before their time */
        private const val EARLY_MILLIS = 60_000L

        /** Where the user allows exact alarms ("Alarms & reminders"), for this app */
        fun exactAlarmSettingsIntent(context: Context): Intent? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))
            } else null
    }
}
