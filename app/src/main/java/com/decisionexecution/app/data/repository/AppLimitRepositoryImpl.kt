package com.decisionexecution.app.data.repository

import android.content.SharedPreferences
import androidx.core.content.edit
import com.decisionexecution.app.domain.model.AppLimit
import com.decisionexecution.app.domain.model.AppLimitSettings
import com.decisionexecution.app.domain.model.PendingFocusUnlock
import com.decisionexecution.app.domain.model.QuietHours
import com.decisionexecution.app.domain.model.UnlockChallenge
import com.decisionexecution.app.domain.repository.AppLimitRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Plain shared preferences, like the calendar link: package names and today's unlocks are about
 * this phone, so they stay out of Android backup (see data_extraction_rules.xml).
 */
class AppLimitRepositoryImpl(private val prefs: SharedPreferences) : AppLimitRepository {

    private val settings = MutableStateFlow(readSettings())
    private val pending = MutableStateFlow(readPending())

    override fun settings(): Flow<AppLimitSettings> = settings.asStateFlow()

    override fun currentSettings(): AppLimitSettings = settings.value

    override suspend fun setEnabled(enabled: Boolean) = update { it.copy(enabled = enabled) }

    override suspend fun saveLimit(limit: AppLimit) = update { current ->
        val clamped = limit.copy(
            dailyLimitMinutes = limit.dailyLimitMinutes.coerceIn(AppLimitSettings.LIMIT_RANGE),
            weekendLimitMinutes = limit.weekendLimitMinutes?.coerceIn(AppLimitSettings.LIMIT_RANGE)
        )
        val others = current.limits.filterNot { it.packageName == limit.packageName }
        current.copy(limits = (others + clamped).sortedBy { it.label.lowercase() })
    }

    override suspend fun removeLimit(packageName: String) = update { current ->
        current.copy(limits = current.limits.filterNot { it.packageName == packageName })
    }

    override suspend fun setUnlockMinutes(minutes: Int) = update { it.copy(unlockMinutes = minutes.coerceIn(1, 120)) }

    override suspend fun setFocusMinutes(minutes: Int) = update { it.copy(focusMinutes = minutes.coerceIn(1, 90)) }

    override suspend fun setBreatheSeconds(seconds: Int) =
        update { it.copy(breatheSeconds = seconds.coerceIn(AppLimitSettings.BREATHE_RANGE)) }

    override suspend fun setShrinkUnlocks(shrink: Boolean) = update { it.copy(shrinkUnlocks = shrink) }

    override suspend fun setShowCountdown(show: Boolean) = update { it.copy(showCountdown = show) }

    override suspend fun setQuietHours(quietHours: QuietHours) = update {
        val day = 0 until 24 * 60
        it.copy(quietHours = quietHours.copy(startMinute = quietHours.startMinute.coerceIn(day), endMinute = quietHours.endMinute.coerceIn(day)))
    }

    override fun bonusMinutes(packageName: String, day: LocalDate): Int =
        dayRecord(KEY_BONUSES, day).optInt(packageName, 0)

    override fun unlockCount(packageName: String, day: LocalDate): Int =
        dayRecord(KEY_UNLOCK_COUNTS, day).optInt(packageName, 0)

    override suspend fun grantUnlock(packageName: String, minutes: Int, day: LocalDate) = addBonus(packageName, minutes, day)

    @Synchronized
    private fun addBonus(packageName: String, minutes: Int, day: LocalDate) {
        val bonuses = dayRecord(KEY_BONUSES, day)
        bonuses.put(packageName, bonuses.optInt(packageName, 0) + minutes)
        val counts = dayRecord(KEY_UNLOCK_COUNTS, day)
        counts.put(packageName, counts.optInt(packageName, 0) + 1)
        // Only the one day is kept, so these never grow past the number of limited apps
        prefs.edit {
            putLong(KEY_BONUS_DAY, day.toEpochDay())
            putString(KEY_BONUSES, bonuses.toString())
            putString(KEY_UNLOCK_COUNTS, counts.toString())
        }
    }

    override fun pendingFocusUnlock(): Flow<PendingFocusUnlock?> = pending.asStateFlow()

    override suspend fun setPendingFocusUnlock(pending: PendingFocusUnlock?) {
        prefs.edit {
            if (pending == null) {
                remove(KEY_PENDING_PACKAGE); remove(KEY_PENDING_SINCE); remove(KEY_PENDING_MINUTES)
            } else {
                putString(KEY_PENDING_PACKAGE, pending.packageName)
                putLong(KEY_PENDING_SINCE, pending.sinceMillis)
                putInt(KEY_PENDING_MINUTES, pending.requiredMinutes)
            }
        }
        this.pending.value = pending
    }

    /** One of today's per-app records under [key]; stale ones from an earlier day read as empty */
    private fun dayRecord(key: String, day: LocalDate): JSONObject {
        if (prefs.getLong(KEY_BONUS_DAY, Long.MIN_VALUE) != day.toEpochDay()) return JSONObject()
        return runCatching { JSONObject(prefs.getString(key, null) ?: "{}") }.getOrElse { JSONObject() }
    }

    @Synchronized
    private fun update(change: (AppLimitSettings) -> AppLimitSettings) {
        val next = change(settings.value)
        prefs.edit {
            putBoolean(KEY_ENABLED, next.enabled)
            putInt(KEY_UNLOCK_MINUTES, next.unlockMinutes)
            putInt(KEY_FOCUS_MINUTES, next.focusMinutes)
            putInt(KEY_BREATHE_SECONDS, next.breatheSeconds)
            putBoolean(KEY_SHRINK_UNLOCKS, next.shrinkUnlocks)
            putBoolean(KEY_SHOW_COUNTDOWN, next.showCountdown)
            putBoolean(KEY_QUIET_ENABLED, next.quietHours.enabled)
            putInt(KEY_QUIET_START, next.quietHours.startMinute)
            putInt(KEY_QUIET_END, next.quietHours.endMinute)
            putString(KEY_LIMITS, encode(next.limits))
        }
        settings.value = next
    }

    private fun readSettings(): AppLimitSettings {
        val defaults = AppLimitSettings()
        return AppLimitSettings(
            enabled = prefs.getBoolean(KEY_ENABLED, defaults.enabled),
            limits = decode(prefs.getString(KEY_LIMITS, null)),
            unlockMinutes = prefs.getInt(KEY_UNLOCK_MINUTES, defaults.unlockMinutes),
            focusMinutes = prefs.getInt(KEY_FOCUS_MINUTES, defaults.focusMinutes),
            // Breathers used to be a fixed minute, so there's nothing stored to carry over
            breatheSeconds = prefs.getInt(KEY_BREATHE_SECONDS, defaults.breatheSeconds)
                .coerceIn(AppLimitSettings.BREATHE_RANGE),
            shrinkUnlocks = prefs.getBoolean(KEY_SHRINK_UNLOCKS, defaults.shrinkUnlocks),
            showCountdown = prefs.getBoolean(KEY_SHOW_COUNTDOWN, defaults.showCountdown),
            quietHours = QuietHours(
                enabled = prefs.getBoolean(KEY_QUIET_ENABLED, defaults.quietHours.enabled),
                startMinute = prefs.getInt(KEY_QUIET_START, defaults.quietHours.startMinute),
                endMinute = prefs.getInt(KEY_QUIET_END, defaults.quietHours.endMinute)
            )
        )
    }

    private fun readPending(): PendingFocusUnlock? {
        val pkg = prefs.getString(KEY_PENDING_PACKAGE, null) ?: return null
        return PendingFocusUnlock(pkg, prefs.getLong(KEY_PENDING_SINCE, 0L), prefs.getInt(KEY_PENDING_MINUTES, 0))
    }

    private fun encode(limits: List<AppLimit>): String = JSONArray().apply {
        limits.forEach { limit ->
            put(
                JSONObject()
                    .put("package", limit.packageName)
                    .put("label", limit.label)
                    .put("minutes", limit.dailyLimitMinutes)
                    .put("challenge", limit.challenge.name)
                    .put("weekendMinutes", limit.weekendLimitMinutes ?: JSONObject.NULL)
            )
        }
    }.toString()

    // A damaged or unknown entry is skipped rather than losing the whole list
    private fun decode(json: String?): List<AppLimit> {
        if (json == null) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val item = array.getJSONObject(i)
                AppLimit(
                    packageName = item.getString("package"),
                    label = item.optString("label", item.getString("package")),
                    dailyLimitMinutes = item.getInt("minutes"),
                    challenge = UnlockChallenge.entries.find { it.name == item.optString("challenge") } ?: UnlockChallenge.FOCUS,
                    weekendLimitMinutes = if (item.isNull("weekendMinutes")) null else item.getInt("weekendMinutes")
                )
            }.getOrNull()
        }
    }

    companion object {
        const val PREFS_NAME = "app_limits"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_LIMITS = "limits"
        private const val KEY_UNLOCK_MINUTES = "unlock_minutes"
        private const val KEY_FOCUS_MINUTES = "focus_minutes"
        private const val KEY_BREATHE_SECONDS = "breathe_seconds"
        private const val KEY_BONUS_DAY = "bonus_day"
        private const val KEY_BONUSES = "bonuses"
        private const val KEY_UNLOCK_COUNTS = "unlock_counts"
        private const val KEY_SHRINK_UNLOCKS = "shrink_unlocks"
        private const val KEY_SHOW_COUNTDOWN = "show_countdown"
        private const val KEY_QUIET_ENABLED = "quiet_enabled"
        private const val KEY_QUIET_START = "quiet_start"
        private const val KEY_QUIET_END = "quiet_end"
        private const val KEY_PENDING_PACKAGE = "pending_package"
        private const val KEY_PENDING_SINCE = "pending_since"
        private const val KEY_PENDING_MINUTES = "pending_minutes"
    }
}
