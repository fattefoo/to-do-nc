package de.todonc.widget

import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain

class WidgetRepository(private val database: ToDoNCDatabase) {
    suspend fun load(): WidgetData {
        val lists = database.taskListDao().getAll().map { it.toDomain() }
        val tasks = database.taskDao().getAll().map { it.toDomain() }
        return WidgetData.project(tasks, lists)
    }
}
