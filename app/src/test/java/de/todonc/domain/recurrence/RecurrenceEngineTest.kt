package de.todonc.domain.recurrence

import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.data.ical.VTodoCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceEngineTest {
    private val zone = ZoneId.of("UTC")
    private val completedAt = Instant.parse("2026-01-01T10:00:00Z")

    @Test
    fun dailyWeeklyAndWeekdaysUseStrictNextOccurrence() {
        assertEquals(
            Due.AllDay(LocalDate.parse("2026-01-02")),
            next("FREQ=DAILY", Due.AllDay(LocalDate.parse("2026-01-01"))).due,
        )
        assertEquals(
            Due.AllDay(LocalDate.parse("2026-01-08")),
            next("FREQ=WEEKLY", Due.AllDay(LocalDate.parse("2026-01-01"))).due,
        )
        assertEquals(
            Due.AllDay(LocalDate.parse("2026-01-05")),
            next("FREQ=DAILY;BYDAY=MO,TU,WE,TH,FR", Due.AllDay(LocalDate.parse("2026-01-02"))).due,
        )
    }

    @Test
    fun monthlyAndYearlyRulesAreApplied() {
        assertEquals(
            Due.AllDay(LocalDate.parse("2026-02-15")),
            next("FREQ=MONTHLY;BYMONTHDAY=15", Due.AllDay(LocalDate.parse("2026-01-15"))).due,
        )
        assertEquals(
            Due.AllDay(LocalDate.parse("2027-01-01")),
            next("FREQ=YEARLY", Due.AllDay(LocalDate.parse("2026-01-01"))).due,
        )
    }

    @Test
    fun countIsNotRestartedAfterAdvancingTheTaskDue() {
        val task = task("RRULE:FREQ=DAILY;COUNT=2", Due.AllDay(LocalDate.parse("2026-01-01")))
        val first = RecurrenceEngine.nextOccurrence(task, completedAt, zone)!!
        assertEquals(Due.AllDay(LocalDate.parse("2026-01-02")), first.due)

        val anchored = RecurrenceEngine.withSeriesStart(task, completedAt, zone, VTodoCodec.render(task))
        val secondCompletion = task.copy(due = first.due, rawIcs = anchored.rawIcs)
        assertNull(RecurrenceEngine.nextOccurrence(secondCompletion, completedAt.plus(Duration.ofDays(1)), zone))
    }

    @Test
    fun untilInThePastReturnsNoOccurrence() {
        val task = task(
            "FREQ=DAILY;UNTIL=20251231",
            Due.AllDay(LocalDate.parse("2026-01-01")),
        )
        assertNull(RecurrenceEngine.nextOccurrence(task, completedAt, zone))
    }

    @Test
    fun timedAndMissingDueTasksProduceExpectedDueTypes() {
        val timed = task(
            "FREQ=DAILY",
            Due.AtTime(LocalDateTime.parse("2026-01-01T09:30:00"), "Europe/Berlin"),
        )
        assertEquals(
            Due.AtTime(LocalDateTime.parse("2026-01-02T09:30:00"), "Europe/Berlin"),
            next("FREQ=DAILY", timed.due!!).due,
        )
        assertEquals(
            Due.AllDay(LocalDate.parse("2026-01-02")),
            next("FREQ=DAILY", null).due,
        )
    }

    @Test
    fun absoluteReminderMovesWithDueAndRelativeReminderStaysUnchanged() {
        val absolute = Reminder.Absolute(Instant.parse("2026-01-01T08:00:00Z"))
        val due = Due.AllDay(LocalDate.parse("2026-01-01"))
        assertEquals(
            Reminder.Absolute(Instant.parse("2026-01-02T08:00:00Z")),
            next("FREQ=DAILY", due, absolute).reminder,
        )

        val relative = Reminder.Relative(Duration.ofMinutes(-15), relatedToStart = true)
        assertEquals(relative, next("FREQ=DAILY", due, relative).reminder)
    }

    @Test
    fun bySetPositionFindsTheLastWeekdayOfTheMonth() {
        val result = next(
            "FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=-1",
            Due.AllDay(LocalDate.parse("2026-01-30")),
        )
        assertEquals(Due.AllDay(LocalDate.parse("2026-02-27")), result.due)
        assertTrue(result.due is Due.AllDay)
    }

    private fun next(rule: String, due: Due?, reminder: Reminder? = null) =
        RecurrenceEngine.nextOccurrence(task(rule, due, reminder), completedAt, zone)!!

    private fun task(rule: String, due: Due?, reminder: Reminder? = null) = Task(
        uid = "task",
        listId = "list",
        title = "Recurring",
        due = due,
        reminder = reminder,
        rrule = rule,
    )
}
