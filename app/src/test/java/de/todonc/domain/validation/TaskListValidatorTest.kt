package de.todonc.domain.validation

import de.todonc.domain.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskListValidatorTest {
    private fun list(name: String = "Groceries", color: String = "#3366FF", order: Int = 0) = TaskList(
        listId = "list-1",
        href = "/calendar/list-1/",
        name = name,
        color = color,
        order = order,
    )

    @Test
    fun acceptsValidListAndSixDigitHexColors() {
        assertTrue(TaskListValidator.validate(list()).isEmpty())
        assertTrue(TaskListValidator.validate(list(color = "#aBc123")).isEmpty())
    }

    @Test
    fun rejectsBlankAndOverlongNames() {
        assertEquals(
            setOf(ValidationError.EmptyListName),
            TaskListValidator.validate(list(name = "  ")).toSet(),
        )
        assertEquals(
            setOf(ValidationError.ListNameTooLong),
            TaskListValidator.validate(list(name = "x".repeat(TaskListValidator.MAX_NAME_LENGTH + 1))).toSet(),
        )
    }

    @Test
    fun rejectsInvalidColorAndNegativeOrder() {
        assertEquals(
            setOf(ValidationError.InvalidColor, ValidationError.NegativeOrder),
            TaskListValidator.validate(list(color = "3366FF", order = -1)).toSet(),
        )
    }
}
