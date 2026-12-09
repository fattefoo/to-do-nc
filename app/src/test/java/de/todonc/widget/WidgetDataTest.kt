package de.todonc.widget

import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetDataTest {
    @Test
    fun tasksExcludeReadOnlyCompletedCancelledAndChildTasksThenSortAndLimit() {
        val lists = listOf(
            list("write"),
            list("readonly", readOnly = true),
            list("myday", myDay = true),
        )
        val tasks = listOf(
            Task("no-due", "write", "Ohne Termin", sortOrder = 0),
            Task("late", "write", "Später", due = Due.AllDay(LocalDate.parse("2026-12-20"))),
            Task("early", "write", "Früher", due = Due.AllDay(LocalDate.parse("2026-12-09"))),
            Task("readonly-task", "readonly", "Nicht zeigen"),
            Task("myday-task", "myday", "Nicht zeigen"),
            Task("done", "write", "Erledigt", status = TaskStatus.COMPLETED),
            Task("cancelled", "write", "Abgebrochen", status = TaskStatus.CANCELLED),
            Task("child", "write", "Schritt", parentTaskId = "early"),
        ) + (1..5).map { Task("extra-$it", "write", "Extra $it", due = Due.AllDay(LocalDate.parse("2026-12-${10 + it}"))) }

        val projection = WidgetData.project(tasks, lists)

        assertEquals(5, projection.tasks.size)
        assertEquals(listOf("early", "extra-1", "extra-2", "extra-3", "extra-4"), projection.tasks.map { it.uid })
    }

    @Test
    fun listsExcludeReadOnlyAndMyDayAndShowOpenCountsWithSixListLimit() {
        val lists = (1..7).map { list("list-$it", order = it) } +
            list("readonly", order = 8, readOnly = true) + list("myday", order = 9, myDay = true)
        val tasks = listOf(
            Task("open", "list-1", "Offen"),
            Task("child", "list-1", "Schritt", parentTaskId = "open"),
            Task("done", "list-1", "Erledigt", status = TaskStatus.COMPLETED),
            Task("cancelled", "list-1", "Abgebrochen", status = TaskStatus.CANCELLED),
            Task("hidden", "readonly", "Read-only"),
        )

        val projection = WidgetData.project(tasks, lists)

        assertEquals(6, projection.lists.size)
        assertEquals("list-1", projection.lists.first().listId)
        assertEquals(2, projection.lists.first().openTaskCount)
        assertEquals(listOf("list-1", "list-2", "list-3", "list-4", "list-5", "list-6"), projection.lists.map { it.listId })
    }

    @Test
    fun emptyVisibleDataProducesEmptyWidgetCollections() {
        val result = WidgetData.project(emptyList(), listOf(list("readonly", readOnly = true)))

        assertEquals(emptyList<WidgetTask>(), result.tasks)
        assertEquals(emptyList<WidgetList>(), result.lists)
    }

    @Test
    fun scopeOptionsPutMyDayFirstAndIncludeReadOnlyLists() {
        val options = WidgetData.scopeOptions(
            listOf(
                list("readonly", readOnly = true, order = 1),
                list("write", order = 2),
                list("myday", myDay = true, order = 0),
            ),
        )

        assertEquals(listOf("__my_day__", "readonly", "write"), options.map { it.scopeId })
        assertEquals(true, options.first().isMyDay)
        assertEquals(true, options[1].readOnly)
    }

    @Test
    fun scopedListProjectionOnlyContainsThatListAndOpenParentTasks() {
        val lists = listOf(list("one"), list("two"))
        val tasks = listOf(
            Task("a", "one", "A", due = Due.AllDay(LocalDate.parse("2026-12-10"))),
            Task("b", "two", "B"),
            Task("child", "one", "Child", parentTaskId = "a"),
            Task("done", "one", "Done", status = TaskStatus.COMPLETED),
            Task("c", "one", "C", sortOrder = 1),
        )

        val result = WidgetData.projectScope(tasks, lists, "one")

        assertEquals("one", result.title)
        assertEquals(listOf("a", "c"), result.tasks.map { it.uid })
        assertEquals(true, result.canComplete)
    }

    @Test
    fun scopedReadOnlyListCannotCompleteTasks() {
        val lists = listOf(list("readonly", readOnly = true))
        val tasks = listOf(Task("a", "readonly", "A"))

        val result = WidgetData.projectScope(tasks, lists, "readonly")

        assertEquals(false, result.canComplete)
    }

    @Test
    fun myDayProjectionUsesEntryUidsAndSkipsCompletedEntries() {
        val lists = listOf(list("one"), list("two"), list("myday", myDay = true))
        val tasks = listOf(
            Task("a", "one", "A"),
            Task("b", "two", "B"),
            Task("done", "one", "Done", status = TaskStatus.COMPLETED),
            Task("other", "two", "Other"),
        )

        val result = WidgetData.projectScope(
            tasks = tasks,
            lists = lists,
            scopeId = WidgetData.MY_DAY_SCOPE,
            myDayTaskUids = setOf("a", "b", "done"),
        )

        assertEquals("Mein Tag", result.title)
        assertEquals(listOf("a", "b"), result.tasks.map { it.uid })
        assertEquals(listOf("one", "two"), result.tasks.map { it.listName })
    }

    private fun list(
        id: String,
        order: Int = 0,
        readOnly: Boolean = false,
        myDay: Boolean = false,
    ) = TaskList(id, "/$id/", id, "#3366FF", order, readOnly = readOnly, isMyDay = myDay)
}
