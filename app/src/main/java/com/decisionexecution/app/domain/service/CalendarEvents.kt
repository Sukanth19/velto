package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.model.CalendarEvent
import com.decisionexecution.app.domain.model.CalendarReminder
import com.decisionexecution.app.domain.model.Task
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The event for a task on its due date: at its alarm time if it has one, otherwise all day. Null
 * if it has no due date to put on a calendar.
 */
fun calendarEventFor(task: Task, reminder: CalendarReminder): CalendarEvent? {
    val due = task.dueDate ?: return null
    return CalendarEvent(
        title = task.title,
        description = task.description?.takeIf { it.isNotBlank() },
        date = due,
        reminderMinutesBefore = reminder.minutesBeforeStart(task.alarmMinute),
        startMinute = task.alarmMinute
    )
}

/** When a timed event starts and ends, in the phone's time zone; it's given half an hour */
fun timedEventMillis(date: LocalDate, startMinute: Int, zone: ZoneId): Pair<Long, Long> {
    val start = date.atTime(LocalTime.of(startMinute / 60, startMinute % 60)).atZone(zone)
    return start.toInstant().toEpochMilli() to start.plusMinutes(TIMED_EVENT_MINUTES).toInstant().toEpochMilli()
}

const val TIMED_EVENT_MINUTES = 30L

/**
 * Calendars store all-day events from midnight UTC at the start of the day to midnight UTC at the
 * start of the next, whatever the phone's time zone, so the event lands on the right date everywhere.
 */
fun allDayStartMillis(date: LocalDate): Long = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

fun allDayEndMillis(date: LocalDate): Long = allDayStartMillis(date.plusDays(1))
