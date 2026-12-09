package de.todonc.domain.validation

import de.todonc.domain.model.TaskList

object ListTreeValidator {
    const val MAX_DEPTH = 10

    fun validate(lists: Collection<TaskList>): List<ValidationError> {
        val byId = lists.associateBy(TaskList::listId)
        val errors = linkedSetOf<ValidationError>()

        byId.values.forEach { list ->
            val parentId = list.parentListId
            if (parentId != null && parentId !in byId) {
                errors += ValidationError.OrphanParent(list.listId, parentId)
            }
        }

        byId.keys.forEach { startId ->
            val path = mutableListOf<String>()
            val indexById = mutableMapOf<String, Int>()
            var currentId: String? = startId
            while (currentId != null && currentId in byId) {
                val cycleStart = indexById[currentId]
                if (cycleStart != null) {
                    errors += ValidationError.ListCycle(path.subList(cycleStart, path.size).toSet())
                    break
                }
                indexById[currentId] = path.size
                path += currentId
                currentId = byId[currentId]?.parentListId
            }
        }

        byId.values.forEach { list ->
            var depth = 1
            var parentId = list.parentListId
            val seen = mutableSetOf(list.listId)
            while (parentId != null && parentId in byId && seen.add(parentId)) {
                depth++
                parentId = byId[parentId]?.parentListId
            }
            if (depth > MAX_DEPTH) errors += ValidationError.TreeTooDeep(list.listId, depth, MAX_DEPTH)
        }

        return errors.toList()
    }
}
