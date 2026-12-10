package com.decisionexecution.app.presentation.alarm

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.decisionexecution.app.domain.model.UserPreferences
import com.decisionexecution.app.domain.repository.PreferencesRepository
import com.decisionexecution.app.domain.service.formatMinuteOfDay
import com.decisionexecution.app.presentation.theme.VeltoTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The full-screen alarm, over the lock screen and waking the display. Its buttons go through
 * [TaskAlarmReceiver] like the notification's, so both stay in step, and it closes itself when
 * the alarm is answered from the notification instead or rings out.
 */
@AndroidEntryPoint
class AlarmActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepository: PreferencesRepository

    private val taskId: String get() = intent.getStringExtra(EXTRA_TASK_ID).orEmpty()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        // Back mustn't silently leave it ringing; it counts as dismissing
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = answer(TaskAlarmReceiver.ACTION_DISMISS)
        })
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                TaskAlarmReceiver.handled.collect { if (it == taskId) finish() }
            }
        }
        lifecycleScope.launch {
            delay(TaskAlarmNotifier.RING_MILLIS)
            finish()
        }
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        render()
    }

    private fun render() {
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val minute = intent.getIntExtra(EXTRA_MINUTE, -1).takeIf { it >= 0 }
        val time = minute?.let { formatMinuteOfDay(it, DateFormat.is24HourFormat(this)) }
        setContent {
            val preferences by preferencesRepository.getPreferences().collectAsState(initial = UserPreferences())
            VeltoTheme(themeMode = preferences.themeMode, palette = preferences.themePalette, pureBlack = preferences.pureBlack) {
                AlarmScreen(
                    title = title,
                    time = time,
                    onDone = {
                        // Let the thumb land and the check show before the screen goes
                        lifecycleScope.launch {
                            delay(450)
                            answer(TaskAlarmReceiver.ACTION_DONE)
                        }
                    },
                    onSnooze = { answer(TaskAlarmReceiver.ACTION_SNOOZE) },
                    onDismiss = { answer(TaskAlarmReceiver.ACTION_DISMISS) }
                )
            }
        }
    }

    private fun answer(action: String) {
        sendBroadcast(TaskAlarmReceiver.intent(this, action, taskId))
        finish()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        // Answering opens nothing else, so the phone can stay locked the whole time
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    companion object {
        private const val EXTRA_TASK_ID = "taskId"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_MINUTE = "minute"

        fun intent(context: Context, taskId: String, title: String, minuteOfDay: Int?): Intent =
            Intent(context, AlarmActivity::class.java)
                .putExtra(EXTRA_TASK_ID, taskId)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_MINUTE, minuteOfDay ?: -1)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
    }
}
