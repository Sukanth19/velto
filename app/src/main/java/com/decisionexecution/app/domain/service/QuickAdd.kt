package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.model.Recurrence
import com.decisionexecution.app.domain.model.TaskCategory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.temporal.TemporalAdjusters

/**
 * What a line like "call mom tomorrow 6pm #personal" says beyond the title. Everything is
 * optional; [title] is what's left once the recognised words are taken out.
 */
data class QuickTask(
    val title: String,
    val dueDate: LocalDate? = null,
    /** A time was given, so the task gets an alarm then */
    val alarmMinute: Int? = null,
    val recurrence: Recurrence? = null,
    val category: TaskCategory? = null,
    val urgency: Int? = null,
    val importance: Int? = null,
    val estimateMinutes: Int? = null,
    /** One of the user's saved places, named as where to be reminded */
    val placeName: String? = null
) {
    /** Whether anything beyond the title was understood */
    val hasDetails: Boolean
        get() = dueDate != null || alarmMinute != null || recurrence != null || category != null ||
            urgency != null || importance != null || estimateMinutes != null || placeName != null
}

/**
 * Reads dates, times, repeats, priority, category and length out of a typed task, on the phone,
 * in plain English. It's deliberately cautious: short weekday names ("sat", "mon") only count
 * after "on", "by", "next" or "this", so "Study for SAT" stays as it is.
 */
fun parseQuickTask(text: String, now: LocalDateTime = LocalDateTime.now(), placeNames: List<String> = emptyList()): QuickTask {
    val today = now.toLocalDate()
    var rest = " $text "
    var date: LocalDate? = null
    var minute: Int? = null
    var recurrence: Recurrence? = null
    var category: TaskCategory? = null
    var urgency: Int? = null
    var importance: Int? = null
    var estimate: Int? = null
    var placeName: String? = null

    /** Finds [pattern], hands its groups to [use], and takes it out of the title if [use] says it counts */
    fun take(pattern: String, use: (List<String>) -> Boolean) {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
        val match = regex.find(rest) ?: return
        if (use(match.groupValues.map { it.lowercase() })) rest = rest.removeRange(match.range).let { " $it " }
    }

    // A saved place, only by its exact name: "when I get home", "at the gym", "when I'm at work"
    if (placeNames.isNotEmpty()) {
        val names = placeNames.sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) }
        take("""\b(?:when\s+(?:i\s+get|i'm|i\s+am|i\s+arrive)\s+(?:to\s+|at\s+)?|at\s+)(?:the\s+)?($names)\b""") { g ->
            placeName = placeNames.first { it.equals(g[1], ignoreCase = true) }; true
        }
    }

    // Category, as a hashtag
    take("""(?<=\s)#(work|school|personal)\b""") { g ->
        category = TaskCategory.valueOf(g[1].uppercase()); true
    }

    // Priority
    take("""\b(urgent|asap)\b""") { urgency = 5; true }
    take("""\b(important)\b""") { importance = 5; true }
    take("""(?<=\s)!!(?=\s)""") { urgency = 5; importance = maxOf(importance ?: 0, 4); true }
    take("""(?<=\s)!(?=\s)""") { urgency = maxOf(urgency ?: 0, 4); true }

    // Repeats, which may also say which day
    take("""\bevery\s*(day|weekday|week|month|$WEEKDAYS)\b""") { g ->
        when (val word = g[1]) {
            "day" -> recurrence = Recurrence.DAILY
            "weekday" -> recurrence = Recurrence.WEEKDAYS
            "week" -> recurrence = Recurrence.WEEKLY
            "month" -> recurrence = Recurrence.MONTHLY
            else -> {
                recurrence = Recurrence.WEEKLY
                date = today.with(TemporalAdjusters.nextOrSame(weekday(word)!!))
            }
        }
        true
    }
    take("""\b(daily|weekdays|weekly|monthly)\b""") { g ->
        recurrence = when (g[1]) {
            "daily" -> Recurrence.DAILY
            "weekdays" -> Recurrence.WEEKDAYS
            "weekly" -> Recurrence.WEEKLY
            else -> Recurrence.MONTHLY
        }
        true
    }

    // How long it'll take
    take("""\b(?:for\s+)?(\d{1,3})\s*(m|min|mins|minutes|h|hr|hrs|hour|hours)\b""") { g ->
        val amount = g[1].toInt()
        val minutes = if (g[2].startsWith("h")) amount * 60 else amount
        if (minutes !in 5..600) return@take false
        estimate = ESTIMATE_CHOICES.minBy { kotlin.math.abs(it - minutes) }
        true
    }

    // Times of day
    take("""\b(?:at\s+)?(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b""") { g ->
        clock(g[1].toInt(), g[2].toIntOrNull() ?: 0, g[3])?.let { minute = it; true } ?: false
    }
    if (minute == null) take("""\b(?:at\s+)?(\d{1,2}):(\d{2})\b""") { g ->
        clock(g[1].toInt(), g[2].toInt(), null)?.let { minute = it; true } ?: false
    }
    if (minute == null) take("""\bat\s+(\d{1,2})\b""") { g ->
        // "at 6" with no am or pm: the next time it comes round that's a waking hour
        val hour = g[1].toInt()
        if (hour !in 1..12) return@take false
        minute = (if (hour in 1..7) hour + 12 else hour % 12 + if (hour == 12) 12 else 0) * 60
        true
    }
    if (minute == null) take("""\b(?:at\s+)?(noon|midday|midnight)\b""") { g ->
        minute = if (g[1] == "midnight") 0 else 12 * 60; true
    }

    // Days
    take("""\b(?:by\s+|due\s+|on\s+)?(day after tomorrow)\b""") { date = today.plusDays(2); true }
    take("""\b(?:by\s+|due\s+)?(tomorrow|tmrw|tmr)(?:\s+(morning|afternoon|evening|night))?\b""") { g ->
        date = today.plusDays(1)
        partOfDay(g[2])?.let { if (minute == null) minute = it }
        true
    }
    take("""\b(?:by\s+|due\s+)?(today|tonight)(?:\s+(morning|afternoon|evening|night))?\b""") { g ->
        date = today
        (partOfDay(g[2]) ?: if (g[1] == "tonight") partOfDay("night") else null)?.let { if (minute == null) minute = it }
        true
    }
    take("""\bthis\s+(morning|afternoon|evening)\b""") { g ->
        date = today
        if (minute == null) minute = partOfDay(g[1])
        true
    }
    take("""\b(?:by\s+|due\s+)?next\s+week\b""") { date = today.plusWeeks(1); true }
    take("""\bin\s+(\d{1,3})\s+(day|days|week|weeks)\b""") { g ->
        val n = g[1].toLong()
        date = if (g[2].startsWith("week")) today.plusWeeks(n) else today.plusDays(n)
        true
    }
    if (date == null) take("""\b(next|this|on|by|due)?\s*($WEEKDAYS)\b""") { g ->
        val day = weekday(g[2]) ?: return@take false
        val prefix = g[1]
        // Short names are ordinary words too often ("SAT", "wed"), so they need a lead-in
        if (prefix.isEmpty() && g[2] !in FULL_WEEKDAYS) return@take false
        date = if (prefix == "next") today.with(TemporalAdjusters.next(day)) else today.with(TemporalAdjusters.nextOrSame(day))
        true
    }
    if (date == null) take("""\b(?:on\s+|by\s+|due\s+)?($MONTHS)\s+(\d{1,2})(?:st|nd|rd|th)?\b""") { g ->
        dayOfMonth(today, month(g[1]), g[2].toInt())?.let { date = it; true } ?: false
    }
    if (date == null) take("""\b(?:on\s+|by\s+|due\s+)?(\d{1,2})(?:st|nd|rd|th)?\s+($MONTHS)\b""") { g ->
        dayOfMonth(today, month(g[2]), g[1].toInt())?.let { date = it; true } ?: false
    }
    if (date == null) take("""\b(?:on|by)\s+the\s+(\d{1,2})(?:st|nd|rd|th)\b""") { g ->
        val d = g[1].toInt()
        val thisMonth = runCatching { today.withDayOfMonth(d) }.getOrNull()
        date = if (thisMonth != null && !thisMonth.isBefore(today)) thisMonth else runCatching { today.plusMonths(1).withDayOfMonth(d) }.getOrNull()
        date != null
    }

    // A time with no day: today if it's still to come, otherwise tomorrow
    val alarm = minute
    if (alarm != null && date == null) date = alarmDateFor(now, alarm)
    // A repeat with no day starts today
    if (recurrence != null && date == null) date = today

    return QuickTask(
        title = tidy(rest),
        dueDate = date,
        alarmMinute = minute,
        recurrence = recurrence,
        category = category,
        urgency = urgency,
        importance = importance,
        estimateMinutes = estimate,
        placeName = placeName
    )
}

/** What's left: single spaces, no dangling joining words or punctuation, a capital letter first */
private fun tidy(text: String): String {
    var t = text.replace(Regex("""\s+"""), " ").trim()
    val dangling = Regex("""(?i)^(?:at|on|by|due|for|in|every|,|-)\s+|\s+(?:at|on|by|due|for|in|every|,|-)$""")
    while (true) {
        val next = t.replace(dangling, "").trim().trimEnd(',', '-', ';').trim()
        if (next == t) break
        t = next
    }
    return t.replaceFirstChar { it.uppercase() }
}

/** Minute of the day from a clock reading; null for one that isn't a real time */
private fun clock(hour: Int, minute: Int, half: String?): Int? {
    if (minute !in 0..59) return null
    val h = when (half) {
        "am" -> if (hour in 1..12) hour % 12 else return null
        "pm" -> if (hour in 1..12) hour % 12 + 12 else return null
        else -> if (hour in 0..23) hour else return null
    }
    return h * 60 + minute
}

private fun partOfDay(word: String?): Int? = when (word) {
    "morning" -> 9 * 60
    "afternoon" -> 14 * 60
    "evening" -> 18 * 60
    "night" -> 20 * 60
    else -> null
}

private fun dayOfMonth(today: LocalDate, month: Month, day: Int): LocalDate? {
    val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
    return if (thisYear.isBefore(today)) runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull() else thisYear
}

private const val WEEKDAYS =
    "monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tues|tue|wed|thurs|thur|thu|fri|sat|sun"
private val FULL_WEEKDAYS = setOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
private const val MONTHS =
    "january|february|march|april|may|june|july|august|september|october|november|december|jan|feb|mar|apr|jun|jul|aug|sept|sep|oct|nov|dec"

private fun weekday(word: String): DayOfWeek? = when (word.take(3)) {
    "mon" -> DayOfWeek.MONDAY
    "tue" -> DayOfWeek.TUESDAY
    "wed" -> DayOfWeek.WEDNESDAY
    "thu" -> DayOfWeek.THURSDAY
    "fri" -> DayOfWeek.FRIDAY
    "sat" -> DayOfWeek.SATURDAY
    "sun" -> DayOfWeek.SUNDAY
    else -> null
}

private fun month(word: String): Month = Month.entries.first { it.name.lowercase().startsWith(word.take(3)) }
