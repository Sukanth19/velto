package com.decisionexecution.app.presentation.applimits

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.decisionexecution.app.domain.model.FocusSessionState
import com.decisionexecution.app.domain.model.PendingFocusUnlock
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.repository.AppLimitRepository
import com.decisionexecution.app.domain.service.FocusSessionManager
import com.decisionexecution.app.domain.usecase.GetBestTaskUseCase
import com.decisionexecution.app.domain.usecase.StartTimeboxedFocusUseCase
import com.decisionexecution.app.domain.service.allowanceMillis
import com.decisionexecution.app.domain.service.nextUnlockMinutes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

data class LockUiState(
    val packageName: String = "",
    val label: String = "",
    val usedMinutes: Int = 0,
    val allowanceMinutes: Int = 0,
    val challenge: UnlockChallenge = UnlockChallenge.FOCUS,
    /** What the next unlock is worth, after any shrinking for unlocks already taken today */
    val unlockMinutes: Int = 10,
    /** Unlocks this app has had today */
    val unlocksToday: Int = 0,
    val shrinkUnlocks: Boolean = true,
    val focusMinutes: Int = 5,
    val breatheSeconds: Int = 20,
    /** What the focus challenge would work on; null when there are no tasks */
    val bestTask: Task? = null,
    /** A focus session is running right now */
    val focusing: Boolean = false,
    /** This app's focus challenge has been taken and is waiting on the focus time */
    val focusPending: Boolean = false,
    /** Time was granted and the app can be opened */
    val unlocked: Boolean = false,
    /** Locked for quiet hours rather than for time used; nothing unlocks it until they end */
    val quiet: Boolean = false,
    /** When quiet hours end, as a minute of the day */
    val quietEndMinute: Int = 0
) {
    /** The challenge actually offered: focusing needs a task, so with none it's a breather */
    val effectiveChallenge: UnlockChallenge
        get() = if (challenge == UnlockChallenge.FOCUS && bestTask == null && !focusing) UnlockChallenge.BREATHE else challenge
}

@HiltViewModel
class LockViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: AppLimitRepository,
    private val reader: UsageReader,
    private val focusSessionManager: FocusSessionManager,
    private val getBestTaskUseCase: GetBestTaskUseCase,
    private val startTimeboxedFocusUseCase: StartTimeboxedFocusUseCase
) : ViewModel() {

    private val packageName: String = savedStateHandle[LockActivity.EXTRA_PACKAGE] ?: ""

    private val _uiState = MutableStateFlow(LockUiState(packageName = packageName))
    val uiState: StateFlow<LockUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val used = withContext(Dispatchers.IO) { reader.usageToday()[packageName] ?: 0L }
            _uiState.update { it.copy(usedMinutes = (used / 60_000L).toInt()) }
        }
        viewModelScope.launch {
            combine(
                repository.settings(),
                repository.pendingFocusUnlock(),
                focusSessionManager.sessionState,
                getBestTaskUseCase()
            ) { settings, pending, session, best ->
                val limit = settings.limitFor(packageName)
                // Re-read on every change: a focus unlock paid out clears the pending challenge, which lands here
                val bonus = repository.bonusMinutes(packageName)
                val taken = repository.unlockCount(packageName)
                val allowance = (allowanceMillis(limit?.limitOn(LocalDate.now()) ?: 0, bonus) / 60_000L).toInt()
                val current = _uiState.value
                val quiet = limit != null && settings.enabled && settings.quietHours.isQuiet(LocalTime.now())
                current.copy(
                    quiet = quiet,
                    quietEndMinute = settings.quietHours.endMinute,
                    label = limit?.label ?: packageName,
                    allowanceMinutes = allowance,
                    challenge = limit?.challenge ?: UnlockChallenge.BREATHE,
                    // Frozen once unlocked, so the screen keeps saying what was just earned
                    unlockMinutes = if (current.unlocked) current.unlockMinutes
                    else nextUnlockMinutes(settings.unlockMinutes, taken, settings.shrinkUnlocks),
                    unlocksToday = if (current.unlocked) current.unlocksToday else taken,
                    shrinkUnlocks = settings.shrinkUnlocks,
                    focusMinutes = settings.focusMinutes,
                    breatheSeconds = settings.breatheSeconds,
                    bestTask = best,
                    focusing = session is FocusSessionState.Focusing || session is FocusSessionState.Paused,
                    focusPending = pending?.packageName == packageName,
                    // No limit any more (removed, or limits turned off), or time to spare, means nothing to hold back
                    unlocked = !quiet && (current.unlocked || limit == null || !settings.enabled ||
                        (current.focusPending && pending == null && bonus > 0) ||
                        // Locked only for quiet hours, which have just been turned off, with time to spare
                        (current.quiet && usedMinutesNow() < allowance))
                )
            }.collect { state -> _uiState.value = state }
        }
    }

    /**
     * Takes the focus challenge: starts a short session on the best task, or counts the one already
     * running. The unlock itself is paid out by [AppLimitController] once the time is recorded.
     *
     * @return whether there's a session to go to
     */
    suspend fun takeFocusChallenge(): Boolean {
        val state = _uiState.value
        val running = focusSessionManager.sessionState.value.let { it is FocusSessionState.Focusing || it is FocusSessionState.Paused }
        if (!running) {
            val task = state.bestTask ?: getBestTaskUseCase().first() ?: return false
            startTimeboxedFocusUseCase(task, state.focusMinutes)
        }
        if (!state.focusPending) {
            repository.setPendingFocusUnlock(PendingFocusUnlock(packageName, System.currentTimeMillis(), state.focusMinutes))
        }
        return true
    }

    private fun usedMinutesNow(): Int = _uiState.value.usedMinutes

    /** The breather ran to the end */
    fun onBreathingDone() {
        if (_uiState.value.unlocked) return
        viewModelScope.launch {
            repository.grantUnlock(packageName, _uiState.value.unlockMinutes)
            _uiState.update { it.copy(unlocked = true) }
        }
    }
}
