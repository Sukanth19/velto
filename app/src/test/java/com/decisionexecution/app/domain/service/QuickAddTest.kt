package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.model.Recurrence
import com.decisionexecution.app.domain.model.TaskCategory
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalDateTime

class QuickAddTest : StringSpec({
    // A Thursday afternoon
    val now = LocalDateTime.of(2026, 12, 10, 14, 20)
    val today = now.toLocalDate()
    fun parse(text: String) = parseQuickTask(text, now)

    "a day and a time become the due date and an alarm" {
        val task = parse("call mom tomorrow 6pm")
        task.title shouldBe "Call mom"
        task.dueDate shouldBe today.plusDays(1)
        task.alarmMinute shouldBe 18 * 60
    }

    "times in different shapes" {
        parse("standup at 9:30am").alarmMinute shouldBe 9 * 60 + 30
        parse("gym 18:15").alarmMinute shouldBe 18 * 60 + 15
        parse("lunch with sam at noon").alarmMinute shouldBe 12 * 60
        parse("pick up kids at 3").alarmMinute shouldBe 15 * 60
        parse("dentist at 10").alarmMinute shouldBe 10 * 60
        parse("12am backup").alarmMinute shouldBe 0
    }

    "a time with no day is today if it's still to come, else tomorrow" {
        parse("water plants 5pm").dueDate shouldBe today
        parse("water plants 9am").dueDate shouldBe today.plusDays(1)
    }

    "parts of the day" {
        parse("read tonight").let { it.dueDate shouldBe today; it.alarmMinute shouldBe 20 * 60 }
        parse("run tomorrow morning").let { it.dueDate shouldBe today.plusDays(1); it.alarmMinute shouldBe 9 * 60; it.title shouldBe "Run" }
        parse("email boss this evening").alarmMinute shouldBe 18 * 60
    }

    "weekdays, with short names only after a lead-in" {
        parse("essay due friday").let { it.dueDate shouldBe LocalDate.of(2026, 12, 11); it.title shouldBe "Essay" }
        parse("team lunch next monday").dueDate shouldBe LocalDate.of(2026, 12, 14)
        parse("call bank on thu").dueDate shouldBe today
        parse("Study for SAT").let { it.title shouldBe "Study for SAT"; it.dueDate shouldBe null }
    }

    "dates by month, rolling over to next year once passed" {
        parse("rent on dec 28").dueDate shouldBe LocalDate.of(2026, 12, 28)
        parse("passport 3rd march").dueDate shouldBe LocalDate.of(2027, 3, 3)
        parse("pay card by the 15th").dueDate shouldBe LocalDate.of(2026, 12, 15)
        parse("pay card by the 5th").dueDate shouldBe LocalDate.of(2027, 1, 5)
        parse("in 3 days review").dueDate shouldBe today.plusDays(3)
        parse("plan trip next week").dueDate shouldBe today.plusWeeks(1)
    }

    "repeats, starting today unless a day is given" {
        parse("stretch every day").let { it.recurrence shouldBe Recurrence.DAILY; it.dueDate shouldBe today; it.title shouldBe "Stretch" }
        parse("timesheet every friday 4pm").let {
            it.recurrence shouldBe Recurrence.WEEKLY
            it.dueDate shouldBe LocalDate.of(2026, 12, 11)
            it.alarmMinute shouldBe 16 * 60
        }
        parse("pay rent monthly").recurrence shouldBe Recurrence.MONTHLY
        parse("check inbox weekdays").recurrence shouldBe Recurrence.WEEKDAYS
    }

    "priority, category and length" {
        val task = parse("fix login bug urgent #work 45 min")
        task.title shouldBe "Fix login bug"
        task.urgency shouldBe 5
        task.category shouldBe TaskCategory.WORK
        task.estimateMinutes shouldBe 45
        parse("taxes important").importance shouldBe 5
        parse("reply to landlord !").urgency shouldBe 4
        parse("deploy hotfix !!").urgency shouldBe 5
        parse("read chapter for 2h #school").let { it.estimateMinutes shouldBe 120; it.category shouldBe TaskCategory.SCHOOL; it.title shouldBe "Read chapter" }
    }

    "a plain title is left alone" {
        val task = parse("buy milk")
        task.title shouldBe "Buy milk"
        task.hasDetails shouldBe false
        parse("Read 1984").let { it.title shouldBe "Read 1984"; it.hasDetails shouldBe false }
        parse("Wow!").title shouldBe "Wow!"
    }

    "a saved place by name, never a place that isn't saved" {
        val places = listOf("Home", "Gym", "Work")
        parseQuickTask("take out trash when I get home", now, places).let { it.placeName shouldBe "Home"; it.title shouldBe "Take out trash" }
        parseQuickTask("stretch at the gym", now, places).placeName shouldBe "Gym"
        parseQuickTask("print slides when I'm at work", now, places).placeName shouldBe "Work"
        parseQuickTask("buy bread at the bakery", now, places).let { it.placeName shouldBe null; it.title shouldBe "Buy bread at the bakery" }
    }
})
