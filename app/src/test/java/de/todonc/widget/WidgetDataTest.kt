package de.todonc.widget

import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetDataTest {
    @Test
    fun scopeOptionsOnlyContainWritableRegularLists() {
        val options = WidgetData.scopeOptions(
            listOf(
                list("readonly", readOnly = true, order = 1),
                list("write", order = 2),
                list("myday", myDay = true, order = 0),
            ),
        )

        assertEquals(listOf("write"), options.map { it.scopeId })
        assertEquals("write", options.single().name)
    }

    @Test
    fun scopeSummaryCountsOpenParentTasksForTheConfiguredList() {
        val lists = listOf(list("one"), list("two"), list("readonly", readOnly = true))
        val tasks = listOf(
            Task("a", "one", "A"),
            Task("child", "one", "Child", parentTaskId = "a"),
            Task("done", "one", "Done", status = TaskStatus.COMPLETED),
            Task("cancelled", "one", "Cancelled", status = TaskStatus.CANCELLED),
            Task("b", "two", "B"),
            Task("readonly-task", "readonly", "Hidden"),
        )

        val result = WidgetData.scopeSummary(tasks, lists, "one")

        assertEquals("one", result.title)
        assertEquals("one", result.scopeId)
        assertEquals(1, result.openTaskCount)
    }

    @Test
    fun scopeSummaryRejectsReadOnlyOrUnknownLists() {
        val lists = listOf(list("readonly", readOnly = true), list("write"))

        assertEquals("", WidgetData.scopeSummary(emptyList(), lists, "readonly").title)
        assertEquals("", WidgetData.scopeSummary(emptyList(), lists, "missing").title)
        assertEquals("", WidgetData.scopeSummary(emptyList(), lists, null).title)
    }

    private fun list(
        id: String,
        order: Int = 0,
        readOnly: Boolean = false,
        myDay: Boolean = false,
    ) = TaskList(id, "/$id/", id, "#3366FF", order, readOnly = readOnly, isMyDay = myDay)
}
