package de.todonc.data.repo

import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.toDomain
import de.todonc.domain.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Duration
import java.time.Instant

data class TrashGroup(
    val listId: String,
    val listName: String,
    val tasks: List<Task>,
)

/**
 * Local safety net for deleted tasks. The server deletion is still queued by
 * [TaskRepository.deleteTask]; this repository only controls how long the local copy is
 * kept so an accidental deletion can be undone.
 */
class TrashRepository(
    private val taskDao: TaskDao,
    private val taskListDao: TaskListDao,
    private val taskRepository: TaskRepository,
) {
    fun observeGroups(): Flow<List<TrashGroup>> =
        combine(taskDao.observeTrash(), taskListDao.observeAll()) { tasks, lists ->
            val listNames = lists.associate { it.listId to it.name }
            tasks.groupBy { it.listId }
                .map { (listId, rows) ->
                    TrashGroup(
                        listId = listId,
                        listName = listNames[listId] ?: "Unbekannte Liste",
                        tasks = rows.map { it.toDomain() }.sortedByDescending { it.deletedAt },
                    )
                }
                .sortedWith(compareBy<TrashGroup> { group ->
                    lists.indexOfFirst { it.listId == group.listId }.takeIf { it >= 0 } ?: Int.MAX_VALUE
                }.thenBy { it.listName.lowercase() })
        }

    fun observeCount(): Flow<Int> = taskDao.observeTrash().map { it.size }

    suspend fun restore(task: Task) {
        val stored = taskDao.getByIdIncludingTrash(task.uid)?.toDomain() ?: return
        taskRepository.restoreTasks(listOf(stored))
    }

    suspend fun deletePermanently(task: Task) {
        taskDao.deleteById(task.uid)
    }

    /** Removes trash entries whose retention window has elapsed. */
    suspend fun purgeExpired(retentionDays: Int, now: Instant = Instant.now()) {
        val days = retentionDays.coerceIn(1, 30)
        taskDao.deleteTrashBefore(now.minus(Duration.ofDays(days.toLong())))
    }
}
