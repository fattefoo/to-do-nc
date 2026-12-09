package de.todonc.ui.list

import de.todonc.domain.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Test

class ListTreeBuilderTest {
    @Test
    fun nestsChildrenAndSortsEachLevelByOrderThenName() {
        val result = ListTreeBuilder.build(
            listOf(
                list("child-z", "Zulu", order = 2, parent = "root"),
                list("root", "Root", order = 0),
                list("child-a", "Alpha", order = 1, parent = "root"),
                list("other", "Other", order = 3),
            ),
        )
        assertEquals(listOf("root", "child-a", "child-z", "other"), result.map { it.list.listId })
        assertEquals(listOf(0, 1, 1, 0), result.map { it.depth })
    }

    @Test
    fun showsOrphanAndCycleNodesExactlyOnce() {
        val result = ListTreeBuilder.build(
            listOf(
                list("orphan", "Orphan", parent = "missing"),
                list("cycle-a", "Cycle A", parent = "cycle-b"),
                list("cycle-b", "Cycle B", parent = "cycle-a"),
            ),
        )
        assertEquals(setOf("orphan", "cycle-a", "cycle-b"), result.map { it.list.listId }.toSet())
        assertEquals(3, result.size)
    }

    @Test
    fun filtersMyDayCalendarFromTheVisibleTree() {
        val result = ListTreeBuilder.build(
            listOf(list("normal", "Normal"), list("my-day", "ToDoNC My Day", isMyDay = true)),
        )
        assertEquals(listOf("normal"), result.map { it.list.listId })
    }

    private fun list(id: String, name: String, order: Int = 0, parent: String? = null, isMyDay: Boolean = false) = TaskList(
        listId = id,
        href = "/$id/",
        name = name,
        color = "#3366FF",
        order = order,
        parentListId = parent,
        isMyDay = isMyDay,
    )
}
