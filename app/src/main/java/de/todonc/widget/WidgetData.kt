package de.todonc.widget

import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import de.todonc.ui.list.ListTreeBuilder
import java.time.LocalDateTime

data class WidgetTask(
    val uid: String,
    val listId: String,
    val title: String,
    val listName: String,
    val due: Due?,
)

data class WidgetList(
    val listId: String,
    val name: String,
    val color: String,
    val openTaskCount: Int,
    val depth: Int,
)

data class WidgetScopeOption(
    val scopeId: String,
    val name: String,
    val color: String,
    val isMyDay: Boolean = false,
    val readOnly: Boolean = false,
)

data class ScopedWidgetData(
    val title: String,
    val tasks: List<WidgetTask>,
    val listName: String? = null,
    val canComplete: Boolean = true,
    val scopeId: String? = null,
)

data class WidgetData(
    val tasks: List<WidgetTask>,
    val lists: List<WidgetList>,
) {
    companion object {
        const val MY_DAY_SCOPE = "__my_day__"
        private const val TASK_LIMIT = 5
        private const val LIST_LIMIT = 6

        /** Projects only the locally cached, writable lists and their open tasks. */
        fun project(tasks: List<Task>, lists: List<TaskList>): WidgetData {
            val visibleLists = lists.filter { !it.readOnly && !it.isMyDay }
            val visibleById = visibleLists.associateBy(TaskList::listId)
            val openTasks = tasks.filter { task ->
                task.listId in visibleById &&
                    task.parentTaskId == null &&
                    task.status != TaskStatus.COMPLETED &&
                    task.status != TaskStatus.CANCELLED
            }

            val widgetTasks = sortOpenTasks(openTasks)
                .take(TASK_LIMIT)
                .map { task ->
                    WidgetTask(task.uid, task.listId, task.title, visibleById.getValue(task.listId).name, task.due)
                }

            val widgetLists = ListTreeBuilder.build(visibleLists)
                .take(LIST_LIMIT)
                .map { item ->
                    val count = tasks.count { task ->
                        task.listId == item.list.listId &&
                            task.status != TaskStatus.COMPLETED &&
                            task.status != TaskStatus.CANCELLED
                    }
                    WidgetList(item.list.listId, item.list.name, item.list.color, count, item.depth)
                }

            return WidgetData(widgetTasks, widgetLists)
        }

        /** Lists that can be selected for a scoped widget, plus the My Day pseudo-list. */
        fun scopeOptions(lists: List<TaskList>): List<WidgetScopeOption> {
            val normal = lists.filterNot(TaskList::isMyDay)
                .filter { it.listId.isNotBlank() }
                .sortedWith(compareBy({ it.order }, { it.name.lowercase() }))
                .map {
                    WidgetScopeOption(
                        scopeId = it.listId,
                        name = it.name,
                        color = it.color,
                        readOnly = it.readOnly,
                    )
                }
            return listOf(
                WidgetScopeOption(MY_DAY_SCOPE, "Mein Tag", "#6D28D9", isMyDay = true),
            ) + normal
        }

        fun projectScope(
            tasks: List<Task>,
            lists: List<TaskList>,
            scopeId: String?,
            myDayTaskUids: Set<String> = emptySet(),
        ): ScopedWidgetData {
            val byList = lists.associateBy(TaskList::listId)
            if (scopeId == MY_DAY_SCOPE) {
                val selected = tasks.filter { task ->
                    task.uid in myDayTaskUids &&
                        task.parentTaskId == null &&
                        task.status != TaskStatus.COMPLETED &&
                        task.status != TaskStatus.CANCELLED
                }
                val widgetTasks = sortOpenTasks(selected)
                    .take(TASK_LIMIT)
                    .map { task ->
                        WidgetTask(task.uid, task.listId, task.title, byList[task.listId]?.name.orEmpty(), task.due)
                    }
                val canComplete = selected.all { task -> byList[task.listId]?.readOnly == false }
                return ScopedWidgetData("Mein Tag", widgetTasks, canComplete = canComplete, scopeId = MY_DAY_SCOPE)
            }

            val list = scopeId?.let(byList::get) ?: return ScopedWidgetData("", emptyList())
            val selected = tasks.filter { task ->
                task.listId == list.listId &&
                    task.parentTaskId == null &&
                    task.status != TaskStatus.COMPLETED &&
                    task.status != TaskStatus.CANCELLED
            }
            val widgetTasks = sortOpenTasks(selected)
                .take(TASK_LIMIT)
                .map { task -> WidgetTask(task.uid, task.listId, task.title, list.name, task.due) }
            return ScopedWidgetData(list.name, widgetTasks, list.name, canComplete = !list.readOnly, scopeId = list.listId)
        }

        private fun sortOpenTasks(tasks: List<Task>): List<Task> = tasks.sortedWith(
            compareBy<Task>(
                { task -> task.due?.asSortDateTime() ?: LocalDateTime.MAX },
                Task::sortOrder,
                Task::uid,
            ),
        )

        private fun Due.asSortDateTime(): LocalDateTime = when (this) {
            is Due.AllDay -> date.atStartOfDay()
            is Due.AtTime -> dateTime
        }
    }
}
