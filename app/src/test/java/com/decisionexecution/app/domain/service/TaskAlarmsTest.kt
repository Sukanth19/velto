package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.domain.model.TaskEffort
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset

private val zone = ZoneOffset.UTC
private fun millis(at: LocalDateTime) = at.toInstant(zone).toEpochMilli()
private fun task(id: String, due: LocalDate?, minute: Int?) =
    Task(id, id, null, TaskCategory.WORK, 3, 3, TaskEffort.LOW, null, 0L, dueDate = due, alarmMinute = minute)

class TaskAlarmsTest : StringSpec({
    val day = LocalDate.of(2026, 12, 10)
    val noon = millis(day.atTime(12, 0))

    "an alarm rings at its minute on the due date" {
        alarmMillis(task("a", day, 18 * 60 + 30), zone) shouldBe millis(day.atTime(18, 30))
    }

    "no time or no date means no alarm" {
        alarmMillis(task("a", day, null), zone) shouldBe null
        alarmMillis(task("a", null, 600), zone) shouldBe null
    }

    "only alarms still to come are planned" {
        val tasks = listOf(task("later", day, 18 * 60), task("earlier", day, 9 * 60), task("tomorrow", day.plusDays(1), 9 * 60), task("none", day, null))
        planAlarms(tasks, emptyMap(), noon, zone) shouldBe mapOf(
            "later" to millis(day.atTime(18, 0)),
            "tomorrow" to millis(day.plusDays(1).atTime(9, 0))
        )
    }

    "a snooze brings an alarm back, and a sooner one wins over the task's own time" {
        val snoozeAt = noon + 10 * 60_000L
        val tasks = listOf(task("rang", day, 11 * 60 + 55), task("later", day, 18 * 60))
        planAlarms(tasks, mapOf("rang" to snoozeAt, "later" to snoozeAt), noon, zone) shouldBe mapOf(
            "rang" to snoozeAt,
            "later" to snoozeAt
        )
    }

    "a snooze that already rang, or for a task that's gone, plans nothing" {
        planAlarms(listOf(task("rang", day, 11 * 60)), mapOf("rang" to noon - 1, "gone" to noon + 60_000), noon, zone) shouldBe emptyMap()
    }

    "an undated alarm goes on today if its time is still to come, otherwise tomorrow" {
        alarmDateFor(day.atTime(8, 0), 9 * 60) shouldBe day
        alarmDateFor(day.atTime(9, 0), 9 * 60) shouldBe day.plusDays(1)
        alarmDateFor(day.atTime(22, 0), 9 * 60) shouldBe day.plusDays(1)
    }

    "the picker starts at the next hour today, and 9 AM on another day" {
        defaultAlarmMinute(day.atTime(14, 20), null) shouldBe 15 * 60
        defaultAlarmMinute(day.atTime(14, 20), day) shouldBe 15 * 60
        defaultAlarmMinute(day.atTime(14, 20), day.plusDays(3)) shouldBe 9 * 60
        defaultAlarmMinute(day.atTime(23, 10), null) shouldBe 9 * 60
    }
})
