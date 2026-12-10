package com.decisionexecution.app.domain.model

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import java.time.LocalDate
import java.time.LocalTime

class AppLimitTest : StringSpec({
    val friday = LocalDate.of(2026, 12, 11)

    "a weekend limit applies on Saturday and Sunday only" {
        val limit = AppLimit("com.yt", "YouTube", 30, weekendLimitMinutes = 60)
        limit.limitOn(friday) shouldBe 30
        limit.limitOn(friday.plusDays(1)) shouldBe 60
        limit.limitOn(friday.plusDays(2)) shouldBe 60
        limit.limitOn(friday.plusDays(3)) shouldBe 30
    }

    "without a weekend limit every day is the same" {
        AppLimit("com.yt", "YouTube", 30).limitOn(friday.plusDays(1)) shouldBe 30
    }

    "quiet hours running past midnight cover late night and early morning" {
        val quiet = QuietHours(enabled = true, startMinute = 23 * 60, endMinute = 7 * 60)
        quiet.isQuiet(LocalTime.of(23, 0)) shouldBe true
        quiet.isQuiet(LocalTime.of(2, 30)) shouldBe true
        quiet.isQuiet(LocalTime.of(6, 59)) shouldBe true
        quiet.isQuiet(LocalTime.of(7, 0)) shouldBe false
        quiet.isQuiet(LocalTime.of(22, 59)) shouldBe false
    }

    "quiet hours within one day, or turned off, or empty" {
        val afternoon = QuietHours(enabled = true, startMinute = 13 * 60, endMinute = 14 * 60)
        afternoon.isQuiet(LocalTime.of(13, 30)) shouldBe true
        afternoon.isQuiet(LocalTime.of(14, 0)) shouldBe false
        afternoon.copy(enabled = false).isQuiet(LocalTime.of(13, 30)) shouldBe false
        QuietHours(enabled = true, startMinute = 600, endMinute = 600).isQuiet(LocalTime.of(10, 0)) shouldBe false
    }
})
