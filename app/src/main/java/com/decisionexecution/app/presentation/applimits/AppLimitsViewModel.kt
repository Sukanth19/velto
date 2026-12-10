package com.decisionexecution.app.presentation.applimits

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.repository.AppLimitRepository
import com.decisionexecution.app.domain.service.allowanceMillis
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import javax.inject.Inject

/** One limited app as the list shows it */
data class LimitRow(val limit: AppLimit, val usedMinutes: Int, val allowanceMinutes: Int) {
    val overLimit: Boolean get() = usedMinutes >= allowanceMinutes
    val minutesLeft: Int get() = (allowanceMinutes - usedMinutes).coerceAtLeast(0)
}

data class AppLimitsUiState(
    val settings: AppLimitSettings = AppLimitSettings(),
    val rows: List<LimitRow> = emptyList(),
    val hasUsageAccess: Boolean = false,
    val canDrawOverlays: Boolean = false,
    /** Apps to pick from while adding; null when the picker is closed */
    val appChoices: List<InstalledApp>? = null,
    /** The installed apps are being read for the picker */
    val loadingApps: Boolean = false,
    /** A limit just removed, kept so it can be put back; null once that's no longer offered */
    val removed: AppLimit? = null
) {
    val needsSetup: Boolean get() = !hasUsageAccess || !canDrawOverlays
    val usedMinutes: Int get() = rows.sumOf { it.usedMinutes }
    val lockedCount: Int get() = rows.count { it.overLimit }
}

@HiltViewModel
class AppLimitsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: AppLimitRepository,
    private val reader: UsageReader,
    private val controller: AppLimitController
) : ViewModel() {

    private val _uiState = MutableStateFlow(AppLimitsUiState())
    val uiState: StateFlow<AppLimitsUiState> = _uiState.asStateFlow()

    private var usage: Map<String, Long> = emptyMap()

    init {
        viewModelScope.launch {
            repository.settings().collect { settings ->
                _uiState.update { it.copy(settings = settings, rows = rows(settings)) }
            }
        }
    }

    /** Back on screen, perhaps from granting a permission: re-check it all */
    fun onResume() {
        _uiState.update { it.copy(hasUsageAccess = reader.hasUsageAccess(), canDrawOverlays = UsageReader.canDrawOverlays(context)) }
        controller.refresh()
        viewModelScope.launch {
            usage = withContext(Dispatchers.IO) { reader.usageToday() }
            _uiState.update { it.copy(rows = rows(it.settings)) }
        }
    }

    fun onEnabledChanged(enabled: Boolean) {
        viewModelScope.launch { repository.setEnabled(enabled) }
    }

    fun onAddApp() {
        if (_uiState.value.loadingApps) return
        _uiState.update { it.copy(loadingApps = true) }
        viewModelScope.launch {
            val limited = _uiState.value.settings.limits.map { it.packageName }.toSet()
            val apps = withContext(Dispatchers.IO) { launchableApps(context) }.filterNot { it.packageName in limited }
            _uiState.update { it.copy(appChoices = apps, loadingApps = false) }
        }
    }

    fun onPickerDismissed() = _uiState.update { it.copy(appChoices = null) }

    fun onAppPicked(app: InstalledApp) {
        _uiState.update { it.copy(appChoices = null) }
        viewModelScope.launch {
            repository.saveLimit(AppLimit(app.packageName, app.label, DEFAULT_LIMIT_MINUTES))
            // The first limit is the moment to switch the whole thing on
            if (!_uiState.value.settings.enabled) repository.setEnabled(true)
        }
    }

    fun onLimitChanged(limit: AppLimit) {
        viewModelScope.launch { repository.saveLimit(limit) }
    }

    fun onRemove(limit: AppLimit) {
        _uiState.update { it.copy(removed = limit) }
        viewModelScope.launch { repository.removeLimit(limit.packageName) }
    }

    fun onUndoRemove() {
        val limit = _uiState.value.removed ?: return
        _uiState.update { it.copy(removed = null) }
        viewModelScope.launch { repository.saveLimit(limit) }
    }

    fun onRemovedShown() = _uiState.update { it.copy(removed = null) }

    fun onUnlockMinutesChanged(minutes: Int) {
        viewModelScope.launch { repository.setUnlockMinutes(minutes) }
    }

    fun onFocusMinutesChanged(minutes: Int) {
        viewModelScope.launch { repository.setFocusMinutes(minutes) }
    }

    fun onBreatheSecondsChanged(seconds: Int) {
        viewModelScope.launch { repository.setBreatheSeconds(seconds) }
    }

    fun onShrinkUnlocksChanged(shrink: Boolean) {
        viewModelScope.launch { repository.setShrinkUnlocks(shrink) }
    }

    fun onShowCountdownChanged(show: Boolean) {
        viewModelScope.launch { repository.setShowCountdown(show) }
    }

    fun onQuietHoursChanged(quietHours: com.decisionexecution.app.domain.model.QuietHours) {
        viewModelScope.launch { repository.setQuietHours(quietHours) }
    }

    private fun rows(settings: AppLimitSettings): List<LimitRow> = settings.limits.map { limit ->
        LimitRow(
            limit = limit,
            usedMinutes = ((usage[limit.packageName] ?: 0L) / 60_000L).toInt(),
            allowanceMinutes = (allowanceMillis(limit.limitOn(LocalDate.now()), repository.bonusMinutes(limit.packageName)) / 60_000L).toInt()
        )
    }

    companion object {
        const val DEFAULT_LIMIT_MINUTES = 30
    }
}
