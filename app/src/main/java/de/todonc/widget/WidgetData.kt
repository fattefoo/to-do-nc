package de.todonc.widget

import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus

data class WidgetScopeOption(
    val scopeId: String,
    val name: String,
    val color: String,
)

data class ScopedWidgetData(
    val title: String,
    val openTaskCount: Int = 0,
    val scopeId: String? = null,
    val color: String = "#6D28D9",
)

object WidgetData {
    /** Only writable, regular lists are selectable; read-only and My Day are not shown in the app as editable lists. */
    fun scopeOptions(lists: List<TaskList>): List<WidgetScopeOption> =
        lists.filter { list ->
            !list.isMyDay && !list.readOnly && list.listId.isNotBlank()
        }
            .sortedWith(compareBy({ it.order }, { it.name.lowercase() }))
            .map { list -> WidgetScopeOption(list.listId, list.name, list.color) }

    fun scopeSummary(tasks: List<Task>, lists: List<TaskList>, scopeId: String?): ScopedWidgetData {
        val list = lists.firstOrNull { it.listId == scopeId && !it.isMyDay && !it.readOnly }
            ?: return ScopedWidgetData("")
        val openCount = tasks.count { task ->
            task.listId == list.listId &&
                task.parentTaskId == null &&
                task.status != TaskStatus.COMPLETED &&
                task.status != TaskStatus.CANCELLED
        }
        return ScopedWidgetData(
            title = list.name,
            openTaskCount = openCount,
            scopeId = list.listId,
            color = list.color,
        )
    }
}
