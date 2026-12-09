package de.todonc.data.repo

import de.todonc.data.reminder.TaskReminderScheduler
import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.sync.InMemorySyncStore
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class TaskRepositoryRecurrenceTest {
    private val store = InMemorySyncStore()
    private val reminders = RecordingReminderScheduler()
    private val repository = TaskRepository(
        taskListDao = unusedDao(TaskListDao::class.java),
        taskDao = unusedDao(TaskDao::class.java),
        store = store,
        reminderScheduler = reminders,
    )
    private val list = TaskList("list", "/list/", "List", "#3366FF", 0)

    @Test
    fun completionReopensSameTaskAndEnqueuesTheNextOccurrence() {
        runBlockingTest {
            store.upsertLists(listOf(list))
            val original = Task(
                uid = "recurring",
                listId = list.listId,
                title = "Repeat",
                due = Due.AllDay(LocalDate.parse("2026-01-01")),
                rrule = "FREQ=DAILY",
                sequence = 7,
            )
            store.upsertTask(original)

            repository.updateTask(
                original.copy(
                    status = TaskStatus.COMPLETED,
                    percentComplete = 100,
                    completedAt = Instant.parse("2026-01-01T12:00:00Z"),
                ),
                setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT),
            )

            val saved = store.getTask(original.uid)!!
            assertEquals(original.uid, saved.uid)
            assertEquals(TaskStatus.NEEDS_ACTION, saved.status)
            assertEquals(0, saved.percentComplete)
            assertEquals(null, saved.completedAt)
            assertEquals(Due.AllDay(LocalDate.parse("2026-01-02")), saved.due)
            assertEquals(original.rrule, saved.rrule)
            assertEquals(original.sequence, saved.sequence)
            assertTrue(saved.dirtyMask.containsAll(setOf(
                DirtyField.STATUS,
                DirtyField.PERCENT_COMPLETE,
                DirtyField.COMPLETED_AT,
                DirtyField.DUE,
                DirtyField.REMINDER,
            )))
            assertEquals(saved, reminders.scheduled.single())
            assertEquals(1, store.getPendingOps().size)
        }
    }

    @Test
    fun nonRecurringCompletionStaysCompleted() {
        runBlockingTest {
            store.upsertLists(listOf(list))
            val original = Task("once", list.listId, "One time", due = Due.AllDay(LocalDate.parse("2026-01-01")))
            store.upsertTask(original)
            val completed = original.copy(status = TaskStatus.COMPLETED, percentComplete = 100, completedAt = Instant.EPOCH)

            repository.updateTask(completed, setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT))

            val saved = store.getTask(original.uid)!!
            assertEquals(TaskStatus.COMPLETED, saved.status)
            assertEquals(100, saved.percentComplete)
            assertFalse(saved.dirtyMask.contains(DirtyField.DUE))
        }
    }

    @Test
    fun countExhaustionLeavesTheLastOccurrenceCompleted() {
        runBlockingTest {
            store.upsertLists(listOf(list))
            val original = Task(
                uid = "limited",
                listId = list.listId,
                title = "Twice",
                due = Due.AllDay(LocalDate.parse("2026-01-01")),
                rrule = "FREQ=DAILY;COUNT=2",
            )
            store.upsertTask(original)

            repository.updateTask(
                original.copy(status = TaskStatus.COMPLETED, percentComplete = 100, completedAt = Instant.parse("2026-01-01T12:00:00Z")),
                setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT),
            )
            val next = store.getTask(original.uid)!!
            assertEquals(TaskStatus.NEEDS_ACTION, next.status)
            assertEquals(Due.AllDay(LocalDate.parse("2026-01-02")), next.due)

            repository.updateTask(
                next.copy(status = TaskStatus.COMPLETED, percentComplete = 100, completedAt = Instant.parse("2026-01-02T12:00:00Z")),
                setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT),
            )

            val final = store.getTask(original.uid)!!
            assertEquals(TaskStatus.COMPLETED, final.status)
            assertEquals(100, final.percentComplete)
            assertEquals(Due.AllDay(LocalDate.parse("2026-01-02")), final.due)
        }
    }

    private fun runBlockingTest(block: suspend () -> Unit) = kotlinx.coroutines.runBlocking { block() }

    @Suppress("UNCHECKED_CAST")
    private fun <T> unusedDao(daoType: Class<T>): T {
        return java.lang.reflect.Proxy.newProxyInstance(
            daoType.classLoader,
            arrayOf(daoType),
        ) { _, _, _ -> null } as T
    }

    private class RecordingReminderScheduler : TaskReminderScheduler {
        val scheduled = mutableListOf<Task>()
        override fun schedule(task: Task) { scheduled += task }
        override fun cancel(taskUid: String) = Unit
    }
}
