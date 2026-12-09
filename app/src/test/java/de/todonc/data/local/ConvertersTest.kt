package de.todonc.data.local

import de.todonc.domain.model.Due
import de.todonc.domain.model.Importance
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.TaskStatus
import de.todonc.domain.model.importanceFromPriority
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ConvertersTest {
    private val converters = Converters()

    @Test
    fun dueValuesRoundTripWithoutLosingDateOrZone() {
        val allDay = Due.AllDay(LocalDate.parse("2026-12-10"))
        val timedWithoutZone = Due.AtTime(LocalDateTime.parse("2026-12-10T09:30:45"))
        val timedWithZone = Due.AtTime(LocalDateTime.parse("2026-12-10T09:30:45"), "Europe/Berlin")

        assertEquals(allDay, converters.stringToDue(converters.dueToString(allDay)))
        assertEquals(timedWithoutZone, converters.stringToDue(converters.dueToString(timedWithoutZone)))
        assertEquals(timedWithZone, converters.stringToDue(converters.dueToString(timedWithZone)))
    }

    @Test
    fun reminderValuesRoundTripIncludingNegativeOffsetsAndRelatedToStart() {
        val absolute = Reminder.Absolute(Instant.parse("2026-12-10T08:15:30.123Z"))
        val beforeDue = Reminder.Relative(Duration.ofMinutes(-15), relatedToStart = false)
        val beforeStart = Reminder.Relative(Duration.ofSeconds(-3600), relatedToStart = true)
        val positive = Reminder.Relative(Duration.ofSeconds(30), relatedToStart = false)

        listOf(absolute, beforeDue, beforeStart, positive).forEach { reminder ->
            assertEquals(reminder, converters.stringToReminder(converters.reminderToString(reminder)))
        }
    }

    @Test
    fun statusAndImportanceMappingsPreserveRawPrioritySemantics() {
        assertEquals(TaskStatus.IN_PROCESS, converters.stringToTaskStatus(converters.taskStatusToString(TaskStatus.IN_PROCESS)))
        assertEquals(Importance.NONE, importanceFromPriority(0))
        assertEquals(Importance.HIGH, importanceFromPriority(4))
        assertEquals(Importance.NORMAL, importanceFromPriority(5))
        assertEquals(Importance.LOW, importanceFromPriority(9))
    }
}
