package de.todonc.ui.screen

import de.todonc.domain.model.Task
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskReorderOrderTest {
    private val tasks = listOf(
        Task(uid = "a", listId = "list", title = "A"),
        Task(uid = "b", listId = "list", title = "B"),
        Task(uid = "c", listId = "list", title = "C"),
        Task(uid = "d", listId = "list", title = "D"),
    )

    @Test
    fun manualPreviewUsesCurrentOrderAndCanBeReorderedAgain() {
        assertEquals(tasks, displayTaskOrder(tasks, emptyList(), manualSort = true))

        val firstPreview = moveTaskOrder(tasks, fromIndex = 1, toIndex = 3)
        assertEquals(listOf("a", "c", "d", "b"), displayTaskOrder(tasks, firstPreview, true).map(Task::uid))

        val secondPreview = moveTaskOrder(firstPreview, fromIndex = 3, toIndex = 0)
        assertEquals(listOf("b", "a", "c", "d"), displayTaskOrder(firstPreview, secondPreview, true).map(Task::uid))
    }

    @Test
    fun nonManualSortIgnoresManualPreviewAndInvalidMovesAreNoOps() {
        val preview = moveTaskOrder(tasks, fromIndex = 0, toIndex = 2)

        assertEquals(tasks, displayTaskOrder(tasks, preview, manualSort = false))
        assertEquals(tasks, moveTaskOrder(tasks, fromIndex = -1, toIndex = 2))
        assertEquals(tasks, moveTaskOrder(tasks, fromIndex = 0, toIndex = tasks.size))
    }
}
