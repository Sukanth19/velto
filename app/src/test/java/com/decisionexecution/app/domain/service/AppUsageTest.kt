package com.decisionexecution.app.domain.service

import com.decisionexecution.app.domain.service.AppEvent.Kind.CLOSED
import com.decisionexecution.app.domain.service.AppEvent.Kind.OPENED
import com.decisionexecution.app.domain.service.AppEvent.Kind.SCREEN_OFF
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.nulls.shouldBeNull

private const val MIN = 60_000L

private fun opened(pkg: String, minute: Long) = AppEvent(pkg, minute * MIN, OPENED)
private fun closed(pkg: String, minute: Long) = AppEvent(pkg, minute * MIN, CLOSED)
private fun screenOff(minute: Long) = AppEvent("android", minute * MIN, SCREEN_OFF)

class AppUsageTest : StringSpec({

    "time between opening and closing an app counts" {
        val events = listOf(opened("insta", 10), closed("insta", 25), opened("insta", 40), closed("insta", 45))
        foregroundMillis(events, from = 0, now = 60 * MIN) shouldBe mapOf("insta" to 20 * MIN)
    }

    "opening another app ends the first one's stretch even without a close" {
        val events = listOf(opened("insta", 0), opened("yt", 10), closed("insta", 11), closed("yt", 30))
        foregroundMillis(events, from = 0, now = 60 * MIN) shouldBe mapOf("insta" to 10 * MIN, "yt" to 20 * MIN)
    }

    "switching activities inside one app is one stretch" {
        val events = listOf(opened("insta", 0), opened("insta", 5), closed("insta", 15))
        foregroundMillis(events, from = 0, now = 60 * MIN) shouldBe mapOf("insta" to 15 * MIN)
    }

    "a late close from an activity already replaced doesn't end the new app" {
        val events = listOf(opened("insta", 0), opened("yt", 10), closed("insta", 10), closed("yt", 20))
        foregroundMillis(events, from = 0, now = 60 * MIN)["yt"] shouldBe 10 * MIN
    }

    "a late stop from the previous activity doesn't end the stretch (feed to reels)" {
        // What Android really logs: feed pauses, reels opens, then feed stops a moment later
        val events = listOf(
            AppEvent("insta", 0, OPENED, "Feed"),
            AppEvent("insta", 5 * MIN, CLOSED, "Feed"),
            AppEvent("insta", 5 * MIN, OPENED, "Reels"),
            AppEvent("insta", 5 * MIN + 500, CLOSED, "Feed"),
            AppEvent("insta", 180 * MIN, CLOSED, "Reels")
        )
        foregroundMillis(events, from = 0, now = 200 * MIN) shouldBe mapOf("insta" to 180 * MIN)
        val tracker = ForegroundTracker()
        tracker.feed(events.take(4))
        tracker.current shouldBe "insta"
    }

    "the screen going off stops the clock" {
        val events = listOf(opened("insta", 0), screenOff(12))
        foregroundMillis(events, from = 0, now = 60 * MIN) shouldBe mapOf("insta" to 12 * MIN)
    }

    "an app still open counts up to now" {
        foregroundMillis(listOf(opened("insta", 50)), from = 0, now = 58 * MIN) shouldBe mapOf("insta" to 8 * MIN)
    }

    "use from before the start of the day is clipped off" {
        // Opened at 23:50, closed at 00:20: only the 20 minutes after midnight count today
        val events = listOf(opened("insta", -10), closed("insta", 20))
        foregroundMillis(events, from = 0, now = 60 * MIN) shouldBe mapOf("insta" to 20 * MIN)
    }

    "events after now are ignored" {
        foregroundMillis(listOf(opened("insta", 0), closed("insta", 90)), from = 0, now = 30 * MIN) shouldBe mapOf("insta" to 30 * MIN)
    }

    "the tracker knows what's in front and since when" {
        val tracker = ForegroundTracker()
        tracker.feed(listOf(opened("insta", 1), opened("yt", 3)))
        tracker.current shouldBe "yt"
        tracker.since shouldBe 3 * MIN
        tracker.feed(listOf(closed("yt", 4)))
        tracker.current.shouldBeNull()
    }

    "unlocks add to the allowance" {
        allowanceMillis(30, 0) shouldBe 30 * MIN
        allowanceMillis(30, 20) shouldBe 50 * MIN
    }

    "minutes left round down and never go negative" {
        usageMinutesLeft(usedMillis = 25 * MIN + 30_000, allowanceMillis = 30 * MIN) shouldBe 4
        usageMinutesLeft(usedMillis = 40 * MIN, allowanceMillis = 30 * MIN) shouldBe 0
    }

    "usage reads naturally" {
        formatUsage(45) shouldBe "45 min"
        formatUsage(60) shouldBe "1 h"
        formatUsage(80) shouldBe "1 h 20 min"
    }

    "each unlock of the day is worth half the last, never under two minutes" {
        (0..4).map { nextUnlockMinutes(10, it, shrink = true) } shouldBe listOf(10, 5, 2, 2, 2)
        (0..3).map { nextUnlockMinutes(30, it, shrink = true) } shouldBe listOf(30, 15, 7, 3)
        nextUnlockMinutes(1, 3, shrink = true) shouldBe 1
        nextUnlockMinutes(10, 500, shrink = true) shouldBe 2
    }

    "with shrinking off every unlock is the full amount" {
        nextUnlockMinutes(10, 5, shrink = false) shouldBe 10
    }

    "the countdown reads minutes and seconds, rounding up until it locks" {
        formatCountdown(5 * MIN) shouldBe "5:00"
        formatCountdown(4 * MIN + 5_000) shouldBe "4:05"
        formatCountdown(59_001) shouldBe "1:00"
        formatCountdown(1) shouldBe "0:01"
        formatCountdown(0) shouldBe "0:00"
        formatCountdown(-500) shouldBe "0:00"
    }

    "usage is split by day, with a stretch over midnight counted on both sides" {
        val events = listOf(opened("insta", 50), closed("insta", 70), opened("yt", 130), closed("yt", 140))
        val days = dailyForegroundMillis(events, listOf(0L, 60 * MIN, 120 * MIN), now = 150 * MIN)
        days shouldBe listOf(
            mapOf("insta" to 10 * MIN),
            mapOf("insta" to 10 * MIN),
            mapOf("yt" to 10 * MIN)
        )
    }

    "this week is compared with last, counting only limited apps" {
        val lastWeek = List(7) { mapOf("insta" to 60, "maps" to 30) }
        val thisWeek = List(7) { mapOf("insta" to 40) }
        val compare = weekCompare(lastWeek + thisWeek, setOf("insta"))
        compare.thisWeekMinutes shouldBe 280
        compare.lastWeekMinutes shouldBe 420
        compare.savedMinutes shouldBe 140
    }

    "with no history from last week there's nothing to compare" {
        weekCompare(List(7) { mapOf("insta" to 10) }, setOf("insta")).savedMinutes.shouldBeNull()
    }
})
