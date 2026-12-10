package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.model.Task
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** When [task]'s alarm rings, in epoch millis, or null with no alarm or no date to ring on */
fun alarmMillis(task: Task, zone: ZoneId): Long? {
    val minute = task.alarmMinute ?: return null
    val day = task.dueDate ?: return null
    return day.atTime(LocalTime.of(minute / 60, minute % 60)).atZone(zone).toInstant().toEpochMilli()
}

/**
 * Which alarms should be waiting right now: task id to when it rings. Only the alarms still to
 * come count; one whose time has passed already rang, or was missed while the phone was off.
 * A snooze still to come wins over the task's own time if it's sooner; once it rings, the task's
 * own time is next.
 */
fun planAlarms(tasks: List<Task>, snoozes: Map<String, Long>, now: Long, zone: ZoneId): Map<String, Long> =
    tasks.mapNotNull { task ->
        val own = alarmMillis(task, zone)?.takeIf { it > now }
        val snooze = snoozes[task.id]?.takeIf { it > now }
        listOfNotNull(own, snooze).minOrNull()?.let { task.id to it }
    }.toMap()

/**
 * The day an alarm goes on when a task has no due date: today if [minuteOfDay] is still to come,
 * otherwise tomorrow.
 */
fun alarmDateFor(now: LocalDateTime, minuteOfDay: Int): LocalDate {
    val today = now.toLocalDate()
    return if (now.toLocalTime() < LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)) today else today.plusDays(1)
}

/**
 * Where the time picker starts when the alarm is turned on: the next whole hour for a task due
 * today (or with no date), and 9 AM for one due another day.
 */
fun defaultAlarmMinute(now: LocalDateTime, due: LocalDate?): Int {
    val today = now.toLocalDate()
    if (due != null && due != today) return DEFAULT_ALARM_MINUTE
    val nextHour = now.hour + 1
    return if (nextHour < 24) nextHour * 60 else DEFAULT_ALARM_MINUTE
}

/** 9 AM */
const val DEFAULT_ALARM_MINUTE = 9 * 60

/** How long Snooze puts an alarm off */
const val ALARM_SNOOZE_MINUTES = 10
