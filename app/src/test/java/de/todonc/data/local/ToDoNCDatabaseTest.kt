package de.todonc.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.local.entity.MyDayEntryEntity
import de.todonc.data.local.entity.TaskEntity
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.DueKind
import de.todonc.domain.model.ReminderKind
import de.todonc.domain.model.TaskStatus
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToDoNCDatabaseTest {
    private lateinit var database: ToDoNCDatabase

    @Before
    fun createDatabase() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun taskAndListCanBeInsertedReadUpdatedAndDeleted() = runBlocking {
        val lists = database.taskListDao()
        val tasks = database.taskDao()
        val list = taskList()
        lists.insert(list)
        assertEquals(list, lists.getById(list.listId))

        val updatedList = list.copy(name = "Updated")
        lists.update(updatedList)
        assertEquals(updatedList, lists.getById(list.listId))

        val task = task()
        tasks.insert(task)
        assertEquals(task, tasks.getById(task.uid))

        val updatedTask = task.copy(title = "Updated task", dirtyMask = setOf(DirtyField.TITLE))
        tasks.update(updatedTask)
        assertEquals(updatedTask, tasks.getById(task.uid))

        tasks.delete(updatedTask)
        assertNull(tasks.getById(task.uid))
        lists.delete(updatedList)
        assertNull(lists.getById(list.listId))
    }

    @Test
    fun deletingListCascadesToTasksAndDeletingTaskCascadesToMyDay() = runBlocking {
        val lists = database.taskListDao()
        val tasks = database.taskDao()
        val list = taskList()
        lists.insert(list)
        val task = task()
        tasks.insert(task)
        database.myDayDao().insert(MyDayEntryEntity(task.uid, LocalDate.parse("2026-12-07")))

        tasks.deleteById(task.uid)
        assertEquals(
            emptyList<MyDayEntryEntity>(),
            database.myDayDao().observeForDate(LocalDate.parse("2026-12-07")).first(),
        )

        val secondTask = task.copy(uid = "task-2")
        tasks.insert(secondTask)
        lists.delete(list)
        assertNull(tasks.getById(secondTask.uid))
    }

    @Test
    fun upsertingListAndParentTaskDoesNotCascadeDeleteExistingTasks() = runBlocking {
        val lists = database.taskListDao()
        val tasks = database.taskDao()
        val list = taskList()
        lists.insert(list)
        val parent = task()
        val child = task().copy(uid = "child-task", parentTaskId = parent.uid)
        tasks.insert(parent)
        tasks.insert(child)

        lists.insert(list.copy(name = "Renamed"))
        tasks.insert(parent.copy(title = "Parent renamed"))

        assertEquals("Renamed", lists.getById(list.listId)?.name)
        assertEquals("Parent renamed", tasks.getById(parent.uid)?.title)
        assertEquals(child, tasks.getById(child.uid))
    }

    @Test
    fun plannedCompletedAndListQueriesFilterTasks() = runBlocking {
        val lists = database.taskListDao()
        val tasks = database.taskDao()
        lists.insert(taskList())
        lists.insert(taskList().copy(listId = "list-2", href = "/calendars/test/list-2/"))
        tasks.insert(task().copy(dueKind = DueKind.ALL_DAY, dueDate = LocalDate.parse("2026-12-10")))
        tasks.insert(
            task().copy(
                uid = "completed-task",
                status = TaskStatus.COMPLETED,
                percentComplete = 100,
                completedAt = java.time.Instant.parse("2026-12-07T10:00:00Z"),
                dueKind = DueKind.ALL_DAY,
                dueDate = LocalDate.parse("2026-12-10"),
            ),
        )
        tasks.insert(task().copy(uid = "other-list-task", listId = "list-2"))
        tasks.insert(
            task().copy(
                uid = "cancelled-task",
                status = TaskStatus.CANCELLED,
                dueKind = DueKind.ALL_DAY,
                dueDate = LocalDate.parse("2026-12-11"),
            ),
        )

        assertEquals(listOf("task-1"), tasks.observePlanned().first().map(TaskEntity::uid))
        assertEquals(listOf("completed-task"), tasks.observeCompleted().first().map(TaskEntity::uid))
        // Die Listenansicht zeigt aktive und erledigte Aufgaben; die UI trennt sie in Abschnitte.
        assertEquals(
            setOf("task-1", "completed-task", "cancelled-task"),
            tasks.observeByList("list-1").first().map(TaskEntity::uid).toSet(),
        )
    }

    private fun taskList() = TaskListEntity(
        listId = "list-1",
        href = "/calendars/test/list-1/",
        name = "Groceries",
        color = "#3366FF",
        order = 0,
        parentListId = null,
        ownerPrincipal = null,
        ownerName = null,
        readOnly = false,
        shared = false,
        ctag = null,
        syncToken = null,
        lastSyncAt = null,
        memberCount = 3,
    )

    private fun task() = TaskEntity(
        uid = "task-1",
        listId = "list-1",
        title = "Buy milk",
        notes = null,
        dueKind = null,
        dueDate = null,
        dueDateTime = null,
        dueZoneId = null,
        reminderKind = null,
        reminderAbsolute = null,
        reminderDurationSeconds = null,
        reminderRelatedToStart = null,
        rrule = null,
        priority = 0,
        status = TaskStatus.NEEDS_ACTION,
        percentComplete = 0,
        completedAt = null,
        createdAt = null,
        updatedAt = null,
        sequence = 0,
        parentTaskId = null,
        assigneeEmail = null,
        assigneeName = null,
        sortOrder = 0,
        etag = null,
        dirtyMask = emptySet(),
        baseJson = null,
        rawIcs = "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n",
    )
}
