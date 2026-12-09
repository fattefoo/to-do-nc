package de.todonc.ui.screen

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.todonc.AppContainer
import de.todonc.data.local.toEntity
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class TaskViewModelsTest {
    @Test
    fun openTaskCountsExcludeCompletedAndCancelledTasks() {
        val tasks = listOf(
            Task(uid = "open", listId = "list-a", title = "Offen"),
            Task(uid = "done", listId = "list-a", title = "Erledigt", status = TaskStatus.COMPLETED),
            Task(uid = "cancelled", listId = "list-a", title = "Abgebrochen", status = TaskStatus.CANCELLED),
            Task(uid = "other", listId = "list-b", title = "Andere Liste"),
        )

        assertEquals(mapOf("list-a" to 1, "list-b" to 1), openTaskCountsByList(tasks))
    }

    @Test
    fun smartViewsProjectTasksAndExcludeCompletedTasksFromPlanned() {
        val list = TaskList("list", "/list/", "Liste", "#3366FF", 0)
        val important = Task(uid = "important", listId = list.listId, title = "Wichtig", priority = 1, due = Due.AllDay(LocalDate.of(2026, 12, 8)))
        val ordinary = Task(uid = "ordinary", listId = list.listId, title = "Normal")
        val completed = important.copy(uid = "completed", title = "Erledigt", status = TaskStatus.COMPLETED, completedAt = Instant.now())

        val importantState = projectTaskListState(listOf(important, ordinary, completed), listOf(list), null, TaskViewFilter.IMPORTANT)
        assertEquals(listOf("important", "completed"), importantState.activeTasks.map(Task::uid) + importantState.completedTasks.map(Task::uid))

        val plannedState = projectTaskListState(listOf(important, ordinary, completed), listOf(list), null, TaskViewFilter.PLANNED)
        assertEquals(listOf("important"), plannedState.activeTasks.map(Task::uid))
        assertTrue(plannedState.completedTasks.isEmpty())
    }

    @Test
    fun tasksSmartViewHidesReadOnlyListsButDirectListViewStillShowsTheirTasks() {
        val writableList = TaskList("writable", "/writable/", "Schreibbar", "#3366FF", 0)
        val readOnlyList = TaskList("read-only", "/read-only/", "Nur Lesen", "#3366FF", 1, readOnly = true)
        val tasks = listOf(
            Task(uid = "writable-open", listId = writableList.listId, title = "Offen"),
            Task(uid = "writable-done", listId = writableList.listId, title = "Erledigt", status = TaskStatus.COMPLETED),
            Task(uid = "read-only-open", listId = readOnlyList.listId, title = "Offen"),
            Task(uid = "read-only-done", listId = readOnlyList.listId, title = "Erledigt", status = TaskStatus.COMPLETED),
        )

        val tasksState = projectTaskListState(tasks, listOf(writableList, readOnlyList), null, TaskViewFilter.TASKS)
        assertEquals(
            listOf("writable-open", "writable-done"),
            tasksState.activeTasks.map(Task::uid) + tasksState.completedTasks.map(Task::uid),
        )

        val listState = projectTaskListState(tasks, listOf(writableList, readOnlyList), readOnlyList.listId, TaskViewFilter.LIST)
        assertEquals(
            listOf("read-only-open", "read-only-done"),
            listState.activeTasks.map(Task::uid) + listState.completedTasks.map(Task::uid),
        )
    }

    @Test
    fun myDaySmartViewJoinsEntriesToTasksAndHidesCalendar() {
        val source = TaskList("source", "/source/", "Einkauf", "#3366FF", 0)
        val hidden = TaskList("hidden", "/hidden/", "My Day", "#3366FF", 1, isMyDay = true)
        val task = Task(uid = "task", listId = source.listId, title = "Milch")
        val state = projectTaskListState(
            listOf(task), listOf(source, hidden), null, TaskViewFilter.MY_DAY, setOf(task.uid), LocalDate.parse("2026-12-08"),
        )
        assertEquals(listOf(task), state.activeTasks)
        assertEquals(listOf(source), state.lists)
        assertEquals(setOf(task.uid), state.myDayTaskUids)
        assertEquals(LocalDate.parse("2026-12-08"), state.myDayDate)
    }

    @Test
    fun reorderAllPersistsEverySortOrderIn1024Steps() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context, "task-reorder-${UUID.randomUUID()}.db", InMemoryCredentialStore())
        try {
            val list = TaskList("list", "/list/", "Liste", "#3366FF", 0)
            container.database.taskListDao().insert(list.toEntity())
            val tasks = listOf(
                Task(uid = "a", listId = list.listId, title = "A"),
                Task(uid = "b", listId = list.listId, title = "B"),
                Task(uid = "c", listId = list.listId, title = "C"),
            )
            tasks.forEach { container.taskRepository.createTask(list, it) }

            persistTaskOrder(container.taskRepository, tasks, listOf("c", "a", "b"))

            val persisted = container.taskRepository.observeAllTasks().first().associateBy(Task::uid)
            assertEquals(1024, persisted.getValue("c").sortOrder)
            assertEquals(2048, persisted.getValue("a").sortOrder)
            assertEquals(3072, persisted.getValue("b").sortOrder)
            assertTrue(persisted.values.all { DirtyField.SORT_ORDER in it.dirtyMask })
        } finally {
            container.close()
        }
    }

    @Test
    fun taskAndStepsAreStoredOfflineAndDeleteCanBeUndone() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context, "task-offline-${UUID.randomUUID()}.db", InMemoryCredentialStore())
        try {
            val list = TaskList("list", "/list/", "Liste", "#3366FF", 0)
            container.database.taskListDao().insert(list.toEntity())
            val parent = Task(uid = "parent", listId = list.listId, title = "Einkaufen")
            val step = Task(uid = "step", listId = list.listId, title = "Brot", parentTaskId = parent.uid)
            val completedStep = Task(uid = "completed-step", listId = list.listId, title = "Milch", parentTaskId = parent.uid)
            container.taskRepository.createTask(list, parent)
            container.taskRepository.createTask(list, step)
            container.taskRepository.createTask(list, completedStep)
            container.taskRepository.updateTask(
                step.copy(status = TaskStatus.COMPLETED, completedAt = Instant.now(), percentComplete = 100),
                setOf(DirtyField.STATUS, DirtyField.COMPLETED_AT, DirtyField.PERCENT_COMPLETE),
            )

            val tasks = container.taskRepository.observeAllTasks().first()
            val state = projectTaskListState(tasks, listOf(list), list.listId, TaskViewFilter.LIST)
            assertEquals(listOf(parent.uid), state.activeTasks.map(Task::uid))
            assertEquals(2, state.stepCounts[parent.uid])
            assertEquals(1, state.stepCompletedCounts[parent.uid])

            container.taskRepository.deleteTask(step)
            assertTrue(container.taskRepository.observeAllTasks().first().none { it.uid == step.uid })
            container.taskRepository.restoreTasks(listOf(step))
            assertTrue(container.taskRepository.observeAllTasks().first().any { it.uid == step.uid })
            assertTrue(container.database.pendingOpDao().getAll().any { it.taskUid == step.uid && it.type == PendingOpType.CREATE })

            container.taskRepository.deleteTasks(listOf(completedStep, step, parent))
            assertTrue(container.taskRepository.observeAllTasks().first().isEmpty())
            container.taskRepository.restoreTasks(listOf(parent, step, completedStep))
            assertEquals(
                setOf(parent.uid, step.uid, completedStep.uid),
                container.taskRepository.observeAllTasks().first().map(Task::uid).toSet(),
            )
        } finally {
            container.close()
        }
    }
}
