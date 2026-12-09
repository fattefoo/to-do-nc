package de.todonc.data.reminder

import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderPlannerTest {
    private val zone = ZoneId.of("Europe/Berlin")

    @Test
    fun absoluteReminderUsesItsInstant() {
        val instant = Instant.now().plusSeconds(3600)
        assertEquals(instant, ReminderPlanner.triggerAt(task(reminder = Reminder.Absolute(instant))))
    }

    @Test
    fun relativeReminderCanBeBeforeOrAfterDue() {
        val due = Due.AtTime(LocalDateTime.of(2030, 3, 5, 12, 0), "Europe/Berlin")
        val task = task(due = due, reminder = Reminder.Relative(Duration.ofMinutes(-15)))
        assertEquals(Instant.parse("2030-03-05T10:45:00Z"), ReminderPlanner.triggerAt(task, zone))
        assertEquals(Instant.parse("2030-03-05T11:15:00Z"), ReminderPlanner.triggerAt(task.copy(reminder = Reminder.Relative(Duration.ofMinutes(15))), zone))
    }

    @Test
    fun allDayUsesNineLocalTimeAndAtTimeUsesItsZone() {
        val allDay = task(due = Due.AllDay(LocalDate.of(2030, 3, 5)), reminder = Reminder.Relative(Duration.ZERO))
        assertEquals(Instant.parse("2030-03-05T08:00:00Z"), ReminderPlanner.triggerAt(allDay, zone))
        val zoned = task(due = Due.AtTime(LocalDateTime.of(2030, 3, 5, 9, 0), "America/Los_Angeles"), reminder = Reminder.Relative(Duration.ZERO))
        assertEquals(Instant.parse("2030-03-05T17:00:00Z"), ReminderPlanner.triggerAt(zoned, zone))
    }

    @Test
    fun completedCancelledMissingAndExpiredRemindersAreNotScheduled() {
        val future = Instant.now().plusSeconds(3600)
        val active = task(reminder = Reminder.Absolute(future))
        assertNull(ReminderPlanner.triggerAt(active.copy(status = TaskStatus.COMPLETED)))
        assertNull(ReminderPlanner.triggerAt(active.copy(status = TaskStatus.CANCELLED)))
        assertNull(ReminderPlanner.triggerAt(active.copy(reminder = null)))
        assertNull(ReminderPlanner.triggerAt(active.copy(reminder = Reminder.Absolute(Instant.now().minusSeconds(1)))))
        assertNull(ReminderPlanner.triggerAt(task(due = null, reminder = Reminder.Relative(Duration.ZERO))))
    }

    private fun task(due: Due? = null, reminder: Reminder? = null) = Task(
        uid = "test-task", listId = "test-list", title = "Test", due = due, reminder = reminder,
    )
}
