package de.todonc.widget

import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.domain.model.TaskList

class WidgetRepository(private val database: ToDoNCDatabase) {
    suspend fun loadScopeOptions(): List<WidgetScopeOption> {
        val lists: List<TaskList> = database.taskListDao().getAll().map { it.toDomain() }
        return WidgetData.scopeOptions(lists)
    }

    suspend fun loadScope(scopeId: String?): ScopedWidgetData {
        val lists = database.taskListDao().getAll().map { it.toDomain() }
        val tasks = database.taskDao().getAll().map { it.toDomain() }
        return WidgetData.scopeSummary(tasks, lists, scopeId)
    }
}
