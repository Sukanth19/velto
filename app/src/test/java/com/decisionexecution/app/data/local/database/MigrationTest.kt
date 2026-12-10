package com.decisionexecution.app.data.local.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import io.kotest.matchers.shouldBe
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Migrates real databases built from the exported schemas in app/schemas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    @Test
    fun `migrating 1 to 2 keeps tasks and completions and adds focus sessions`() {
        helper.createDatabase(DB_NAME, 1).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL)"
            )
            db.execSQL(
                "INSERT INTO task_completions (id, taskId, taskTitle, completedAt, focusDuration) " +
                    "VALUES ('c-1', 't-0', 'Done', 2, NULL)"
            )
        }

        // Validates the migrated schema against 2.json
        val db = helper.runMigrationsAndValidate(DB_NAME, 2, true, MIGRATION_1_2)

        db.query("SELECT title FROM tasks").use { it.moveToFirst(); it.getString(0) shouldBe "Keep me" }
        db.query("SELECT COUNT(*) FROM task_completions").use { it.moveToFirst(); it.getInt(0) shouldBe 1 }
        db.execSQL("INSERT INTO focus_sessions (id, taskId, completedAt, durationMinutes) VALUES ('f-1', 't-1', 3, 25)")
        db.query("SELECT durationMinutes FROM focus_sessions").use { it.moveToFirst(); it.getInt(0) shouldBe 25 }
    }

    @Test
    fun `migrating 2 to 3 keeps existing data and adds habits, inbox and mood journal`() {
        helper.createDatabase(DB_NAME, 2).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL)"
            )
            db.execSQL("INSERT INTO focus_sessions (id, taskId, completedAt, durationMinutes) VALUES ('f-1', 't-1', 3, 25)")
        }

        // Validates the migrated schema against 3.json
        val db = helper.runMigrationsAndValidate(DB_NAME, 3, true, MIGRATION_2_3)

        db.query("SELECT title FROM tasks").use { it.moveToFirst(); it.getString(0) shouldBe "Keep me" }
        db.query("SELECT durationMinutes FROM focus_sessions").use { it.moveToFirst(); it.getInt(0) shouldBe 25 }
        db.execSQL("INSERT INTO habits (id, name, icon, createdAt) VALUES ('h-1', 'Read', 'READ', 1)")
        db.execSQL("INSERT INTO habit_check_ins (habitId, day) VALUES ('h-1', 20000)")
        db.execSQL("INSERT INTO inbox_items (id, text, createdAt, isArchived) VALUES ('i-1', 'Idea', 1, 0)")
        db.execSQL("INSERT INTO mood_entries (day, mood, energy, note, loggedAt) VALUES (20000, 4, 3, NULL, 1)")
        db.query("SELECT COUNT(*) FROM habit_check_ins").use { it.moveToFirst(); it.getInt(0) shouldBe 1 }
    }

    @Test
    fun `migrating 3 to 4 adds due dates, repeats and steps without touching tasks`() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL)"
            )
        }

        // Validates the migrated schema against 4.json
        val db = helper.runMigrationsAndValidate(DB_NAME, 4, true, MIGRATION_3_4)

        db.query("SELECT title, dueDate, recurrence FROM tasks").use {
            it.moveToFirst()
            it.getString(0) shouldBe "Keep me"
            it.isNull(1) shouldBe true
            it.isNull(2) shouldBe true
        }
        db.execSQL("UPDATE tasks SET dueDate = 20000, recurrence = 'WEEKLY'")
        db.execSQL("INSERT INTO subtasks (id, taskId, title, isDone, position) VALUES ('s-1', 't-1', 'Outline', 0, 0)")
        db.query("SELECT COUNT(*) FROM subtasks").use { it.moveToFirst(); it.getInt(0) shouldBe 1 }
    }

    @Test
    fun `migrating 4 to 5 adds estimates, dodges and snoozes with safe defaults`() {
        helper.createDatabase(DB_NAME, 4).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt, dueDate, recurrence) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL, NULL, NULL)"
            )
            db.execSQL("INSERT INTO task_completions (id, taskId, taskTitle, completedAt, focusDuration) VALUES ('c-1', 't-1', '', 5, NULL)")
        }

        // Validates the migrated schema against 5.json
        val db = helper.runMigrationsAndValidate(DB_NAME, 5, true, MIGRATION_4_5)

        db.query("SELECT title, estimateMinutes, dodges, snoozedUntil FROM tasks").use {
            it.moveToFirst()
            it.getString(0) shouldBe "Keep me"
            it.isNull(1) shouldBe true
            it.getInt(2) shouldBe 0
            it.isNull(3) shouldBe true
        }
        db.query("SELECT estimateMinutes, actualMinutes FROM task_completions").use {
            it.moveToFirst()
            it.isNull(0) shouldBe true
            it.isNull(1) shouldBe true
        }
    }

    @Test
    fun `migrating 5 to 6 adds alarms, off for every existing task`() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt, dueDate, recurrence, estimateMinutes, dodges, snoozedUntil) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL, 20000, 'WEEKLY', 25, 2, NULL)"
            )
        }

        // Validates the migrated schema against 6.json
        val db = helper.runMigrationsAndValidate(DB_NAME, 6, true, MIGRATION_5_6)

        db.query("SELECT title, dueDate, dodges, alarmMinute FROM tasks").use {
            it.moveToFirst()
            it.getString(0) shouldBe "Keep me"
            it.getLong(1) shouldBe 20000
            it.getInt(2) shouldBe 2
            it.isNull(3) shouldBe true
        }
    }

    @Test
    fun `migrating 6 to 7 adds places to remind at, none for existing tasks`() {
        helper.createDatabase(DB_NAME, 6).use { db ->
            db.execSQL(
                "INSERT INTO tasks (id, title, description, category, urgency, importance, effort, energyTag, createdAt, isCompleted, completedAt, dueDate, recurrence, estimateMinutes, dodges, snoozedUntil, alarmMinute) " +
                    "VALUES ('t-1', 'Keep me', NULL, 'WORK', 3, 4, 'LOW', NULL, 1, 0, NULL, 20000, NULL, NULL, 0, NULL, 540)"
            )
        }
        val db = helper.runMigrationsAndValidate(DB_NAME, 7, true, MIGRATION_6_7)
        db.query("SELECT alarmMinute, placeId FROM tasks").use {
            it.moveToFirst()
            it.getInt(0) shouldBe 540
            it.isNull(1) shouldBe true
        }
    }

    private companion object {
        const val DB_NAME = "migration-test"
    }
}
