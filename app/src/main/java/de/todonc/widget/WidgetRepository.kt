package de.todonc.widget

import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.domain.model.TaskList
import java.time.LocalDate

class WidgetRepository(private val database: ToDoNCDatabase) {
    suspend fun load(): WidgetData {
        val lists = database.taskListDao().getAll().map { it.toDomain() }
        val tasks = database.taskDao().getAll().map { it.toDomain() }
        return WidgetData.project(tasks, lists)
    }

    suspend fun loadScopeOptions(): List<WidgetScopeOption> {
        val lists: List<TaskList> = database.taskListDao().getAll().map { it.toDomain() }
        return WidgetData.scopeOptions(lists)
    }

    suspend fun loadScope(scopeId: String?): ScopedWidgetData {
        val lists = database.taskListDao().getAll().map { it.toDomain() }
        val tasks = database.taskDao().getAll().map { it.toDomain() }
        val myDayTaskUids = if (scopeId == WidgetData.MY_DAY_SCOPE) {
            database.myDayDao().getForDate(LocalDate.now()).mapTo(hashSetOf()) { it.taskUid }
        } else {
            emptySet()
        }
        return WidgetData.projectScope(tasks, lists, scopeId, myDayTaskUids)
    }
}
