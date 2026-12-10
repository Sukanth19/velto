package com.decisionexecution.app.presentation.place

import com.decisionexecution.app.domain.model.Place
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.domain.model.TaskEffort
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe

class PlaceRemindersTest : StringSpec({
    fun task(id: String, place: String?) = Task(id, "Task $id", null, TaskCategory.PERSONAL, 3, 3, TaskEffort.LOW, null, 0L, placeId = place)
    val home = Place("h", "Home", 1.0, 2.0)
    val gym = Place("g", "Gym", 3.0, 4.0)

    "only places with tasks waiting are watched" {
        placesToWatch(listOf(task("1", "h"), task("2", null), task("3", "h")), listOf(home, gym)) shouldBe listOf(home)
        placesToWatch(emptyList(), listOf(home, gym)) shouldBe emptyList()
    }

    "arriving names the place and what's waiting" {
        placeReminderText("Home", listOf("Water plants")) shouldBe ("You're at Home" to "Water plants")
        placeReminderText("Home", listOf("A", "B", "C", "D")) shouldBe ("You're at Home: 4 tasks" to "A, B, C and more")
        placeReminderText("Home", emptyList()) shouldBe null
    }
})
