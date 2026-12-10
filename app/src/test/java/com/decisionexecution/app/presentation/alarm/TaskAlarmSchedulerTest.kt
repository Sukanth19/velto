package com.decisionexecution.app.presentation.alarm

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.decisionexecution.app.domain.model.Task
import com.decisionexecution.app.domain.model.TaskCategory
import com.decisionexecution.app.domain.model.TaskEffort
import com.decisionexecution.app.domain.repository.TaskRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TaskAlarmSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val tasks = MutableStateFlow<List<Task>>(emptyList())
    private val repository = mockk<TaskRepository> { every { getAllTasks() } returns tasks }
    private val day = LocalDate.now().plusDays(2)

    @Before
    fun setUp() {
        context.getSharedPreferences("task_alarms", Context.MODE_PRIVATE).edit().clear().commit()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
    }

    private fun task(id: String, minute: Int?, due: LocalDate? = day) =
        Task(id, id, null, TaskCategory.WORK, 3, 3, TaskEffort.LOW, null, 0L, dueDate = due, alarmMinute = minute)

    private fun at(minute: Int, date: LocalDate = day) =
        date.atTime(minute / 60, minute % 60).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun `books a clock alarm for each task with one, and follows the list as it changes`() = runTest(UnconfinedTestDispatcher()) {
        val scheduler = TaskAlarmScheduler(context, repository)
        scheduler.start(backgroundScope)
        tasks.value = listOf(task("essay", 9 * 60), task("no-alarm", null), task("past", 9 * 60, LocalDate.now().minusDays(1)))
        advanceUntilIdle()

        val booked = alarms.scheduledAlarms.single()
        assertEquals(at(9 * 60), booked.triggerAtMs)
        // A clock alarm, so it shows in the status bar and rings on time
        assertNotNull(booked.alarmClockInfo)

        // Moving the time moves the alarm
        tasks.value = listOf(task("essay", 18 * 60))
        advanceUntilIdle()
        assertEquals(listOf(at(18 * 60)), alarms.scheduledAlarms.map { it.triggerAtMs })

        // Done or deleted, it leaves the list and the alarm goes
        tasks.value = emptyList()
        advanceUntilIdle()
        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun `after a reboot everything is booked again`() = runTest {
        tasks.value = listOf(task("a", 8 * 60), task("b", 20 * 60))
        TaskAlarmScheduler(context, repository).resync()
        assertEquals(2, alarms.scheduledAlarms.size)

        // A reboot wipes Android's alarms but not what was written down
        ShadowAlarmManager.reset()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        TaskAlarmScheduler(context, repository).resync()
        assertEquals(setOf(at(8 * 60), at(20 * 60)), alarms.scheduledAlarms.map { it.triggerAtMs }.toSet())
    }

    @Test
    fun `snoozing books it again ten minutes on, sooner than its own time`() = runTest {
        tasks.value = listOf(task("a", 8 * 60))
        val scheduler = TaskAlarmScheduler(context, repository)
        val now = System.currentTimeMillis()
        scheduler.snooze("a", now)

        assertEquals(listOf(now + 10 * 60_000L), alarms.scheduledAlarms.map { it.triggerAtMs })

        // Dismissed instead, it's back to the task's own time
        scheduler.clearSnooze("a")
        scheduler.resync()
        assertEquals(listOf(at(8 * 60)), alarms.scheduledAlarms.map { it.triggerAtMs })
    }

    @Test
    fun `without exact alarm access it still books one, just not as a clock alarm`() = runTest {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        tasks.value = listOf(task("a", 8 * 60))
        TaskAlarmScheduler(context, repository).resync()

        val booked = alarms.scheduledAlarms.single()
        assertEquals(at(8 * 60), booked.triggerAtMs)
        assertEquals(null, booked.alarmClockInfo)
    }
}
