package de.todonc.domain.validation

import de.todonc.domain.model.TaskList

object TaskListValidator {
    private val colorPattern = Regex("^#[0-9A-Fa-f]{6}$")
    const val MAX_NAME_LENGTH = 255

    fun validate(taskList: TaskList): List<ValidationError> = buildList {
        if (taskList.name.isBlank()) add(ValidationError.EmptyListName)
        if (taskList.name.length > MAX_NAME_LENGTH) add(ValidationError.ListNameTooLong)
        if (!colorPattern.matches(taskList.color)) add(ValidationError.InvalidColor)
        if (taskList.order < 0) add(ValidationError.NegativeOrder)
    }
}
