package de.todonc.domain.validation

import de.todonc.domain.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListTreeValidatorTest {
    private fun list(id: String, parent: String? = null) = TaskList(
        listId = id,
        href = "/$id/",
        name = id,
        color = "#3366FF",
        order = 0,
        parentListId = parent,
    )

    @Test
    fun acceptsAValidTreeAtMaximumDepth() {
        val lists = (1..ListTreeValidator.MAX_DEPTH).map { depth ->
            list("list-$depth", if (depth == 1) null else "list-${depth - 1}")
        }
        assertTrue(ListTreeValidator.validate(lists).isEmpty())
    }

    @Test
    fun detectsOrphanParent() {
        assertEquals(
            listOf(ValidationError.OrphanParent("child", "missing")),
            ListTreeValidator.validate(listOf(list("child", "missing"))),
        )
    }

    @Test
    fun detectsCyclesWithoutRecursingIndefinitely() {
        val errors = ListTreeValidator.validate(listOf(list("a", "b"), list("b", "a")))
        assertEquals(1, errors.size)
        assertEquals(ValidationError.ListCycle(setOf("a", "b")), errors.single())
    }

    @Test
    fun rejectsDepthOverTen() {
        val lists = (1..ListTreeValidator.MAX_DEPTH + 1).map { depth ->
            list("list-$depth", if (depth == 1) null else "list-${depth - 1}")
        }
        assertTrue(ListTreeValidator.validate(lists).any { it.code == ValidationErrorCode.TREE_TOO_DEEP })
    }
}
