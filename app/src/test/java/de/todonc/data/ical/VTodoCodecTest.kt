package de.todonc.data.ical

import de.todonc.domain.model.Due
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VTodoCodecTest {
    @Test
    fun roundTripsMultipleAttachmentsAndParsesMissingParameters() {
        val attachments = listOf(
            Attachment("https://cloud.example/files/a%20b.pdf", "Plan; „Sommer“, 2026.pdf", "application/pdf", 42_500),
            Attachment("https://cloud.example/files/photo.jpg", "photo.jpg"),
        )
        val task = Task(uid = "with-files", listId = "list", title = "Anhänge", attachments = attachments)

        val rendered = VTodoCodec.render(task)
        val parsed = VTodoCodec.parse(rendered, task.listId).getOrThrow().task

        assertEquals(attachments, parsed.attachments)
        assertTrue(rendered.contains("X-TODONC-NAME=\"Plan; „Sommer“, 2026.pdf\""))
        assertTrue(rendered.contains("FMTTYPE=application/pdf"))
        val missing = VTodoCodec.parse(
            calendar("UID:missing-params\nATTACH:https://cloud.example/dir/file.txt\n"),
            "list",
        ).getOrThrow().task.attachments.single()
        assertEquals("file.txt", missing.name)
        assertEquals(null, missing.mimeType)
        assertEquals(null, missing.size)
        assertTrue(VTodoCodec.parse(calendar("UID:data\nATTACH:data:text/plain,abc\n"), "list").isFailure)
    }

    @Test
    fun parsesNextcloudStyleTodoAndParentRelation() {
        val ics = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:DAVx5/4.5.22-ose ical4j/4.4.0 (at.techbee.jtx)
BEGIN:VTODO
UID:child@example.test
SUMMARY:Ge faltete\, Aufgabe
RELATED-TO;RELTYPE=PARENT:parent@example.test
STATUS:NEEDS-ACTION
PRIORITY:5
END:VTODO
END:VCALENDAR
""".replace("\n", "\r\n")

        val task = VTodoCodec.parse(ics, "list-a").getOrThrow().task

        assertEquals("child@example.test", task.uid)
        assertEquals("list-a", task.listId)
        assertEquals("Ge faltete, Aufgabe", task.title)
        assertEquals("parent@example.test", task.parentTaskId)
        assertEquals(5, task.priority)
        assertEquals(ics, task.rawIcs)
    }

    @Test
    fun roundTripsTaskFieldsAndCommonDueAndReminderForms() {
        val dueValues = listOf(
            Due.AllDay(LocalDate.parse("2026-12-20")),
            Due.AtTime(LocalDateTime.parse("2026-12-20T09:30:00"), "Europe/Berlin"),
            Due.AtTime(LocalDateTime.parse("2026-12-20T09:30:00"), "UTC"),
            Due.AtTime(LocalDateTime.parse("2026-12-20T09:30:00")),
        )
        val reminders = listOf(
            Reminder.Absolute(Instant.parse("2026-12-19T15:00:00Z")),
            Reminder.Relative(Duration.ofMinutes(-15)),
            Reminder.Relative(Duration.ofMinutes(30), relatedToStart = true),
        )

        dueValues.forEachIndexed { index, due ->
            reminders.forEachIndexed { reminderIndex, reminder ->
                val task = Task(
                    uid = "task-$index-$reminderIndex@example.test",
                    listId = "list-1",
                    title = "Titel; mit, Sonderzeichen \\",
                    notes = "erste Zeile; Komma, \nBackslash \\ " + "x".repeat(300),
                    due = due,
                    reminder = reminder,
                    rrule = "FREQ=WEEKLY;BYDAY=MO,WE",
                    priority = listOf(0, 1, 5, 9)[(index + reminderIndex) % 4],
                    status = TaskStatus.NEEDS_ACTION,
                    percentComplete = 20,
                    sequence = 4,
                    parentTaskId = "parent@example.test",
                    assigneeEmail = "person@example.test",
                    assigneeName = "Eine Person",
                    sortOrder = 7,
                )

                val rendered = VTodoCodec.render(task, Instant.parse("2026-12-07T12:34:56Z"))
                val parsed = VTodoCodec.parse(rendered, task.listId).getOrThrow().task

                assertEquals(task.uid, parsed.uid)
                assertEquals(task.title, parsed.title)
                assertEquals(task.notes, parsed.notes)
                assertEquals(due, parsed.due)
                assertEquals(reminder, parsed.reminder)
                assertEquals(task.rrule, parsed.rrule)
                assertEquals(task.priority, parsed.priority)
                assertEquals(task.percentComplete, parsed.percentComplete)
                assertEquals(task.sequence, parsed.sequence)
                assertEquals(task.parentTaskId, parsed.parentTaskId)
                assertEquals(task.assigneeEmail, parsed.assigneeEmail)
                assertEquals(task.assigneeName, parsed.assigneeName)
                assertEquals(task.sortOrder, parsed.sortOrder)
                assertEquals(Instant.parse("2026-12-07T12:34:56Z"), parsed.updatedAt)
                assertTrue("Output muss CRLF verwenden", rendered.contains("\r\n"))
                assertFalse("Ausgabe darf keine doppelten Kalender enthalten", rendered.indexOf("BEGIN:VCALENDAR") != rendered.lastIndexOf("BEGIN:VCALENDAR"))
                assertTrue("Lange Zeilen müssen gefaltet sein", rendered.contains("\r\n "))
            }
        }
    }

    @Test
    fun preservesUnknownPropertiesCategoriesAndAdditionalAlarmsWhenRendering() {
        val raw = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:Existing Client
BEGIN:VTODO
UID:preserve@example.test
SUMMARY:Original
X-CUSTOM:keep-this
CATEGORIES:one,two
RELATED-TO;RELTYPE=CHILD:child@example.test
ATTENDEE;CN="Second Person":mailto:second@example.test
BEGIN:VALARM
ACTION:DISPLAY
DESCRIPTION:first
TRIGGER:-PT15M
END:VALARM
BEGIN:VALARM
ACTION:AUDIO
ATTACH;VALUE=URI:noise.wav
TRIGGER:-PT5M
END:VALARM
END:VTODO
END:VCALENDAR
""".replace("\n", "\r\n")
        val task = VTodoCodec.parse(raw, "list-1").getOrThrow().task.copy(title = "Updated")

        val rendered = VTodoCodec.render(task, Instant.parse("2026-12-07T12:00:00Z"))

        assertTrue(rendered.contains("PRODID:Existing Client"))
        assertTrue(rendered.contains("X-CUSTOM:keep-this"))
        assertTrue(rendered.contains("CATEGORIES:one,two"))
        assertTrue(rendered.contains("ATTACH;VALUE=URI:noise.wav"))
        assertTrue(rendered.contains("RELATED-TO;RELTYPE=CHILD:child@example.test"))
        assertTrue(rendered.contains("mailto:second@example.test"))
        assertEquals(2, Regex("BEGIN:VALARM").findAll(rendered).count())
        assertEquals("Updated", VTodoCodec.parse(rendered, "list-1").getOrThrow().task.title)
    }

    @Test
    fun roundTripsCompletionStatusAndTimestamps() {
        val task = Task(
            uid = "completed@example.test",
            listId = "list-1",
            title = "Finished",
            status = TaskStatus.COMPLETED,
            percentComplete = 100,
            completedAt = Instant.parse("2026-12-06T08:15:00Z"),
            createdAt = Instant.parse("2026-12-01T10:20:30Z"),
            updatedAt = Instant.parse("2026-12-07T10:20:30Z"),
        )

        val parsed = VTodoCodec.parse(
            VTodoCodec.render(task, Instant.parse("2026-12-07T12:00:00Z")),
            task.listId,
        ).getOrThrow().task

        assertEquals(TaskStatus.COMPLETED, parsed.status)
        assertEquals(100, parsed.percentComplete)
        assertEquals(task.completedAt, parsed.completedAt)
        assertEquals(task.createdAt, parsed.createdAt)
        assertEquals(Instant.parse("2026-12-07T12:00:00Z"), parsed.updatedAt)
    }

    @Test
    fun usesTaskRawIcsAsAStartingPointAndAddsFreshProdidWhenAbsent() {
        val task = Task(uid = "new@example.test", listId = "list-1", title = "New task")

        val rendered = VTodoCodec.render(task, Instant.parse("2026-12-07T12:00:00Z"))

        assertTrue(rendered.contains("PRODID:-//ToDoNC//ToDoNC Todo//DE"))
        assertEquals(task.title, VTodoCodec.parse(rendered, "list-1").getOrThrow().task.title)
    }

    @Test
    fun rejectsInvalidOrAmbiguousCalendarContent() {
        assertTrue(VTodoCodec.parse("", "list").isFailure)
        assertTrue(VTodoCodec.parse("BEGIN:VCALENDAR\nEND:VCALENDAR", "list").isFailure)
        assertTrue(VTodoCodec.parse(calendar("UID:one\n") + calendar("UID:two\n"), "list").isFailure)
        val twoTodos = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:Test
BEGIN:VTODO
UID:one
END:VTODO
BEGIN:VTODO
UID:two
END:VTODO
END:VCALENDAR
"""
        assertTrue(VTodoCodec.parse(twoTodos, "list").isFailure)
        assertTrue(VTodoCodec.parse(calendar("SUMMARY:No UID\n"), "list").isFailure)
    }

    private fun calendar(todoProperties: String) = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:Test
BEGIN:VTODO
$todoProperties""" + "END:VTODO\nEND:VCALENDAR\n"
}
