package de.todonc.ui.list

import de.todonc.domain.model.TaskList

data class ListTreeItem(val list: TaskList, val depth: Int)

/** Builds a stable flat display tree; malformed parents and cycles remain visible. */
object ListTreeBuilder {
    fun build(lists: List<TaskList>): List<ListTreeItem> {
        val ordered = lists.filterNot(TaskList::isMyDay)
            .sortedWith(compareBy<TaskList>({ it.order }, { it.name.lowercase() }, { it.listId }))
        val byId = ordered.associateBy(TaskList::listId)
        val children = ordered.groupBy { list ->
            list.parentListId?.takeIf { it in byId && it != list.listId }
        }
        val visited = mutableSetOf<String>()
        val result = mutableListOf<ListTreeItem>()

        fun append(list: TaskList, depth: Int) {
            if (!visited.add(list.listId)) return
            result += ListTreeItem(list, depth)
            children[list.listId].orEmpty().forEach { append(it, depth + 1) }
        }

        children[null].orEmpty().forEach { append(it, 0) }
        ordered.forEach { append(it, 0) }
        return result
    }
}
