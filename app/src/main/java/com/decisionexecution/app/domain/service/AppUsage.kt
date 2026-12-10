package com.decisionexecution.app.domain.service

/**
 * One entry from Android's usage event log, reduced to what limits need. Kept free of Android
 * types so the counting can be tested on the JVM.
 */
data class AppEvent(val packageName: String, val timeMillis: Long, val kind: Kind, val activity: String = "") {
    enum class Kind {
        /** An activity of the app came to the front */
        OPENED,

        /** An activity of the app left the front (paused or stopped) */
        CLOSED,

        /** The screen went off; whatever was open stops counting */
        SCREEN_OFF
    }
}

/**
 * Follows which app is in front, one event at a time. Only one app is in front at once: a new app
 * opening ends the previous one's stretch even if its close event comes later or never.
 */
class ForegroundTracker {
    /** The app in front right now, or null (screen off, or nothing known yet) */
    var current: String? = null
        private set

    /** When [current] came to the front */
    var since: Long = 0L
        private set

    /** The activity of [current] that was last opened, so a late close from an earlier one is ignored */
    private var currentActivity: String = ""

    /**
     * Applies events in time order.
     *
     * @param onStretch called with each finished stretch an app spent in front
     */
    fun feed(events: List<AppEvent>, onStretch: (packageName: String, from: Long, to: Long) -> Unit = { _, _, _ -> }) {
        for (event in events.sortedBy { it.timeMillis }) {
            when (event.kind) {
                AppEvent.Kind.OPENED -> {
                    // Moving between two activities of the same app is one continuous stretch
                    if (current != event.packageName) {
                        close(event.timeMillis, onStretch)
                        current = event.packageName
                        since = event.timeMillis
                    }
                    currentActivity = event.activity
                }
                // Android logs the old activity stopping after the new one has opened (feed to reels,
                // say), so only a close of the activity actually in front ends the stretch
                AppEvent.Kind.CLOSED -> if (current == event.packageName && closesCurrent(event)) close(event.timeMillis, onStretch)
                AppEvent.Kind.SCREEN_OFF -> close(event.timeMillis, onStretch)
            }
        }
    }

    private fun closesCurrent(event: AppEvent): Boolean =
        event.activity.isEmpty() || currentActivity.isEmpty() || event.activity == currentActivity

    private fun close(at: Long, onStretch: (String, Long, Long) -> Unit) {
        current?.let { onStretch(it, since, at) }
        current = null
    }
}

/**
 * Time each app spent in front between [from] and [now], in milliseconds. Events from before
 * [from] are welcome (an app opened just before midnight still counts from midnight on) and are
 * clipped; an app still in front at [now] counts up to [now].
 */
fun foregroundMillis(events: List<AppEvent>, from: Long, now: Long): Map<String, Long> {
    val totals = mutableMapOf<String, Long>()
    fun add(pkg: String, start: Long, end: Long) {
        val clipped = minOf(end, now) - maxOf(start, from)
        if (clipped > 0) totals[pkg] = (totals[pkg] ?: 0L) + clipped
    }
    val tracker = ForegroundTracker()
    tracker.feed(events.filter { it.timeMillis <= now }, ::add)
    tracker.current?.let { add(it, tracker.since, now) }
    return totals
}

/**
 * Time each app spent in front on each of several days, oldest first: [dayStarts] are the
 * midnights, and the last day runs up to [now]. One pass over the events, clipped day by day.
 */
fun dailyForegroundMillis(events: List<AppEvent>, dayStarts: List<Long>, now: Long): List<Map<String, Long>> =
    dayStarts.mapIndexed { i, start ->
        val end = dayStarts.getOrNull(i + 1) ?: now
        foregroundMillis(events, start, minOf(end, now))
    }

/**
 * This week against last, for the limited apps: total minutes over the last seven days and the
 * seven before. [days] is fourteen days of per-app minutes, oldest first.
 */
data class WeekCompare(val thisWeekMinutes: Int, val lastWeekMinutes: Int) {
    /** Minutes less than last week (negative for more); null with nothing from last week to compare */
    val savedMinutes: Int? get() = if (lastWeekMinutes > 0) lastWeekMinutes - thisWeekMinutes else null
}

fun weekCompare(days: List<Map<String, Int>>, packages: Set<String>): WeekCompare {
    fun total(range: List<Map<String, Int>>) = range.sumOf { day -> packages.sumOf { day[it] ?: 0 } }
    val split = (days.size - 7).coerceAtLeast(0)
    return WeekCompare(total(days.drop(split)), total(days.take(split).takeLast(7)))
}

/** Today's allowance for an app: its limit plus whatever unlocks have added */
fun allowanceMillis(dailyLimitMinutes: Int, bonusMinutes: Int): Long =
    (dailyLimitMinutes + bonusMinutes).coerceAtLeast(0) * 60_000L

/**
 * What the next unlock of an app is worth, once [unlocksTaken] have been earned on it today. With
 * [shrink] each one is half the last, down to [MIN_UNLOCK_MINUTES], so unlocking again and again
 * gets less and less worth it: 10 min, then 5, then 2.
 */
fun nextUnlockMinutes(baseMinutes: Int, unlocksTaken: Int, shrink: Boolean): Int {
    if (!shrink || unlocksTaken <= 0) return baseMinutes
    val halved = baseMinutes shr unlocksTaken.coerceAtMost(30)
    return minOf(baseMinutes, maxOf(MIN_UNLOCK_MINUTES, halved))
}

const val MIN_UNLOCK_MINUTES = 2

/** Whole minutes left, rounded down, never negative */
fun usageMinutesLeft(usedMillis: Long, allowanceMillis: Long): Int =
    ((allowanceMillis - usedMillis).coerceAtLeast(0L) / 60_000L).toInt()

/** "4:05" for the countdown over an app, rounding up so it reads 0:01 until the moment it locks */
fun formatCountdown(millisLeft: Long): String {
    val seconds = ((millisLeft.coerceAtLeast(0L) + 999L) / 1_000L)
    return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** "45 min" or "1 h 20 min", for usage and limits */
fun formatUsage(minutes: Int): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}
