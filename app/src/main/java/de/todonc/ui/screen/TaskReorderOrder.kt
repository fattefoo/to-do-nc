package de.todonc.ui.screen

import de.todonc.domain.model.Task

internal fun moveTaskOrder(tasks: List<Task>, fromIndex: Int, toIndex: Int): List<Task> {
    if (fromIndex !in tasks.indices || toIndex !in tasks.indices || fromIndex == toIndex) return tasks
    return tasks.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
}

internal fun displayTaskOrder(
    sortedActive: List<Task>,
    manualOrder: List<Task>,
    manualSort: Boolean,
): List<Task> = when {
    !manualSort -> sortedActive
    manualOrder.map(Task::uid) == sortedActive.map(Task::uid) -> manualOrder
    manualOrder.isEmpty() -> sortedActive
    else -> manualOrder
}
