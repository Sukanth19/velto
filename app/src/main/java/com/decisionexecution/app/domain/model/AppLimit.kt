package com.decisionexecution.app.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** What it takes to win back some time on an app that's hit its limit */
enum class UnlockChallenge(val label: String) {
    /** Finish a short focus session in Velto; any focus time put in counts */
    FOCUS("Focus first"),

    /** Sit through a breathing pause that can't be skipped */
    BREATHE("Breathe first")
}

/**
 * A daily budget for one app.
 *
 * @property packageName The app's package, which is how usage stats name it
 * @property label What the user calls it, kept so the list reads well even if the app is gone
 * @property dailyLimitMinutes The limit Monday to Friday, and every day unless [weekendLimitMinutes] is set
 * @property weekendLimitMinutes A different limit for Saturday and Sunday; null for the same every day
 */
data class AppLimit(
    val packageName: String,
    val label: String,
    val dailyLimitMinutes: Int,
    val challenge: UnlockChallenge = UnlockChallenge.FOCUS,
    val weekendLimitMinutes: Int? = null
) {
    /** The limit that applies on [day] */
    fun limitOn(day: LocalDate): Int =
        if (weekendLimitMinutes != null && day.dayOfWeek in WEEKEND) weekendLimitMinutes else dailyLimitMinutes

    private companion object {
        val WEEKEND = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    }
}

/**
 * A stretch of every day, overnight usually, when limited apps stay locked whatever time is left
 * and can't be unlocked.
 */
data class QuietHours(
    val enabled: Boolean = false,
    val startMinute: Int = 23 * 60,
    val endMinute: Int = 7 * 60
) {
    /** Whether [time] falls inside, for a stretch within one day or one running past midnight */
    fun isQuiet(time: LocalTime): Boolean {
        if (!enabled || startMinute == endMinute) return false
        val minute = time.hour * 60 + time.minute
        return if (startMinute < endMinute) minute in startMinute until endMinute
        else minute >= startMinute || minute < endMinute
    }
}

/**
 * @property enabled Master switch; the limits are kept while it's off
 * @property unlockMinutes How much extra time one unlock buys
 * @property focusMinutes How long the focus challenge is
 * @property breatheSeconds How long the breathing challenge is
 * @property shrinkUnlocks Each unlock of the same app on the same day is worth half the one before
 * @property showCountdown A timer floats over an app for its last few minutes
 * @property quietHours When limited apps are locked outright
 */
data class AppLimitSettings(
    val enabled: Boolean = false,
    val limits: List<AppLimit> = emptyList(),
    val unlockMinutes: Int = 10,
    val focusMinutes: Int = 5,
    val breatheSeconds: Int = 20,
    val shrinkUnlocks: Boolean = true,
    val showCountdown: Boolean = true,
    val quietHours: QuietHours = QuietHours()
) {
    fun limitFor(packageName: String): AppLimit? = limits.find { it.packageName == packageName }

    /** Whether there's anything to watch for */
    val active: Boolean get() = enabled && limits.isNotEmpty()

    companion object {
        val UNLOCK_CHOICES = listOf(5, 10, 15, 30)
        val FOCUS_CHOICES = listOf(5, 10, 15, 25)
        val LIMIT_RANGE = 5..240
        const val LIMIT_STEP = 5
        /** When the heads-up and the countdown over the app start */
        const val WARN_MINUTES = 5
        val BREATHE_CHOICES = listOf(15, 20, 30)
        val BREATHE_RANGE = 10..60
    }
}

/**
 * A focus challenge in progress: once [requiredMinutes] of focus are recorded after [sinceMillis],
 * [packageName] gets its unlock.
 */
data class PendingFocusUnlock(
    val packageName: String,
    val sinceMillis: Long,
    val requiredMinutes: Int
)
