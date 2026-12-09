package de.todonc.data.local

import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class EntityMappersTest {
    @Test
    fun taskAndListMappingsPreserveSyncAndTimingFields() {
        val task = Task(
            uid = "task-1", listId = "list-1", title = "Mapper", notes = "notes",
            due = Due.AtTime(LocalDateTime.parse("2026-12-10T09:30:00"), "Europe/Berlin"),
            reminder = Reminder.Relative(Duration.ofMinutes(-45), relatedToStart = true),
            rrule = "FREQ=DAILY", priority = 2, status = TaskStatus.IN_PROCESS,
            completedAt = Instant.parse("2026-12-07T10:00:00Z"), sequence = 4,
            sortOrder = 8, etag = "\"tag\"", dirtyMask = setOf(DirtyField.NOTES),
            baseJson = "base", rawIcs = "ics", href = "/calendar/task-1.ics",
            attachments = listOf(Attachment("https://cloud.example/file", "datei.pdf", "application/pdf", 12)),
        )
        assertEquals(task, task.toEntity().toDomain())

        val allDay = task.copy(due = Due.AllDay(LocalDate.parse("2026-12-11")), reminder = Reminder.Absolute(Instant.EPOCH))
        assertEquals(allDay, allDay.toEntity().toDomain())

        val list = TaskList(
            "list-1", "/calendar/", "List", "#112233", 3, "parent", "/principals/a/", "A",
            readOnly = true, shared = true, ctag = "ctag", syncToken = "token", lastSyncAt = Instant.EPOCH, isMyDay = true,
        )
        assertEquals(list, list.toEntity().toDomain())
    }
}
