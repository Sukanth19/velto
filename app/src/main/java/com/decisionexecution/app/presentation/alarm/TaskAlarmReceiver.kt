package com.decisionexecution.app.presentation.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.decisionexecution.app.domain.repository.TaskRepository
import com.decisionexecution.app.domain.usecase.CompleteTaskUseCase
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Everything that happens to a task alarm: it going off, Done, Snooze and Dismiss from the
 * notification or the alarm screen, and booking them all again after a reboot or clock change.
 */
@AndroidEntryPoint
class TaskAlarmReceiver : BroadcastReceiver() {

    @Inject lateinit var scheduler: TaskAlarmScheduler
    @Inject lateinit var notifier: TaskAlarmNotifier
    @Inject lateinit var taskRepository: TaskRepository
    @Inject lateinit var completeTaskUseCase: CompleteTaskUseCase

    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        scope.launch {
            try {
                handle(intent)
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun handle(intent: Intent) {
        val taskId = intent.getStringExtra(EXTRA_TASK_ID)
        when (intent.action) {
            ACTION_RING -> if (taskId != null) ring(taskId)
            ACTION_DONE -> if (taskId != null) {
                stop(taskId)
                scheduler.clearSnooze(taskId)
                // Still there and not already finished some other way
                if (taskRepository.getAllTasks().first().any { it.id == taskId }) runCatching { completeTaskUseCase(taskId) }
            }
            ACTION_SNOOZE -> if (taskId != null) {
                stop(taskId)
                scheduler.snooze(taskId)
            }
            ACTION_DISMISS -> if (taskId != null) {
                stop(taskId)
                scheduler.clearSnooze(taskId)
            }
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> runCatching { scheduler.resync() }
        }
    }

    private suspend fun ring(taskId: String) {
        // The task may have been finished or deleted in the moment before it went off
        val task = taskRepository.getAllTasks().first().find { it.id == taskId }
        if (task != null) notifier.ring(task.id, task.title, task.alarmMinute)
        scheduler.onRang(taskId)
    }

    private fun stop(taskId: String) {
        notifier.stop(taskId)
        _handled.tryEmit(taskId)
    }

    companion object {
        const val ACTION_RING = "com.decisionexecution.app.alarm.RING"
        const val ACTION_DONE = "com.decisionexecution.app.alarm.DONE"
        const val ACTION_SNOOZE = "com.decisionexecution.app.alarm.SNOOZE"
        const val ACTION_DISMISS = "com.decisionexecution.app.alarm.DISMISS"
        const val EXTRA_TASK_ID = "taskId"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val _handled = MutableSharedFlow<String>(extraBufferCapacity = 8)

        /** Alarms answered from anywhere, so an open alarm screen for one can close itself */
        val handled: SharedFlow<String> = _handled.asSharedFlow()

        fun intent(context: Context, action: String, taskId: String): Intent =
            Intent(context, TaskAlarmReceiver::class.java).setAction(action).putExtra(EXTRA_TASK_ID, taskId)
    }
}
