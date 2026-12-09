package de.todonc.domain.validation

import de.todonc.domain.model.Task
import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.TaskStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskValidatorTest {
    private fun task(
        title: String = "Buy milk",
        notes: String? = null,
        due: Due? = null,
        reminder: Reminder? = null,
        priority: Int = 0,
        percentComplete: Int = 0,
        status: TaskStatus = TaskStatus.NEEDS_ACTION,
        completedAt: Instant? = null,
    ) = Task(
        uid = "task-1",
        listId = "list-1",
        title = title,
        notes = notes,
        due = due,
        reminder = reminder,
        priority = priority,
        percentComplete = percentComplete,
        status = status,
        completedAt = completedAt,
    )

    @Test
    fun acceptsValidTask() {
        assertTrue(TaskValidator.validate(task()).isEmpty())
    }

    @Test
    fun requiresNonBlankTitleAndEnforcesTitleLimit() {
        assertEquals(
            setOf(ValidationError.EmptyTitle),
            TaskValidator.validate(task(title = " \n ")).toSet(),
        )
        assertEquals(
            setOf(ValidationError.TitleTooLong),
            TaskValidator.validate(task(title = "x".repeat(TaskValidator.MAX_TITLE_LENGTH + 1))).toSet(),
        )
    }

    @Test
    fun limitsNotesByUtf8ByteLength() {
        val tooLong = "é".repeat(TaskValidator.MAX_NOTES_BYTES / 2 + 1)
        assertEquals(
            listOf(ValidationError.NotesTooLong),
            TaskValidator.validate(task(notes = tooLong)),
        )
    }

    @Test
    fun relativeReminderRequiresDueDateButAbsoluteReminderDoesNot() {
        assertEquals(
            setOf(ValidationError.ReminderWithoutDue),
            TaskValidator.validate(task(reminder = Reminder.Relative(Duration.ofMinutes(-15)))).toSet(),
        )
        assertTrue(
            TaskValidator.validate(task(reminder = Reminder.Absolute(Instant.parse("2026-12-10T10:00:00Z")))).isEmpty(),
        )
    }

    @Test
    fun statusAndCompletionTimestampMustMatch() {
        assertEquals(
            setOf(ValidationError.CompletionTimestampMismatch),
            TaskValidator.validate(task(status = TaskStatus.COMPLETED)).toSet(),
        )
        assertEquals(
            setOf(ValidationError.CompletionTimestampMismatch),
            TaskValidator.validate(task(completedAt = Instant.parse("2026-12-07T10:00:00Z"))).toSet(),
        )
        assertTrue(
            TaskValidator.validate(
                task(status = TaskStatus.COMPLETED, completedAt = Instant.parse("2026-12-07T10:00:00Z")),
            ).isEmpty(),
        )
    }

    @Test
    fun validatesRawPriorityAndPercentCompleteRanges() {
        assertEquals(setOf(ValidationError.InvalidPriority), TaskValidator.validate(task(priority = 10)).toSet())
        assertEquals(setOf(ValidationError.InvalidPriority), TaskValidator.validate(task(priority = -1)).toSet())
        assertEquals(
            setOf(ValidationError.InvalidPercentComplete),
            TaskValidator.validate(task(percentComplete = 101)).toSet(),
        )
        assertEquals(
            setOf(ValidationError.InvalidPercentComplete),
            TaskValidator.validate(task(percentComplete = -1)).toSet(),
        )
    }

    @Test
    fun allDayDueAndRelativeReminderWithDueAreValid() {
        assertTrue(
            TaskValidator.validate(
                task(
                    due = Due.AllDay(LocalDate.parse("2026-12-10")),
                    reminder = Reminder.Relative(Duration.ofHours(-1), relatedToStart = true),
                ),
            ).isEmpty(),
        )
    }
}
