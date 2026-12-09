package de.todonc.widget

import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import de.todonc.ui.list.ListTreeBuilder
import java.time.LocalDateTime

data class WidgetTask(
    val uid: String,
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

data class WidgetData(
    val tasks: List<WidgetTask>,
    val lists: List<WidgetList>,
) {
    companion object {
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

            val widgetTasks = openTasks
                .sortedWith(
                    compareBy<Task>(
                        { task -> task.due?.asSortDateTime() ?: LocalDateTime.MAX },
                        Task::sortOrder,
                        Task::uid,
                    ),
                )
                .take(TASK_LIMIT)
                .map { task ->
                    WidgetTask(task.uid, task.title, visibleById.getValue(task.listId).name, task.due)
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

        private fun Due.asSortDateTime(): LocalDateTime = when (this) {
            is Due.AllDay -> date.atStartOfDay()
            is Due.AtTime -> dateTime
        }
    }
}
