package de.todonc.data.repo

import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.toDomain
import de.todonc.domain.model.Task
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Duration
import java.time.Instant

data class TrashGroup(
    val listId: String,
    val listName: String,
    val tasks: List<Task>,
    val isDeletedList: Boolean = false,
    val profileId: String = "",
    val profileName: String = "",
)

/**
 * Local safety net for deleted tasks. The server deletion is still queued by
 * [TaskRepository.deleteTask]; this repository also exposes deleted-list tombstones and
 * controls restoration or permanent removal of locally retained rows.
 */
class TrashRepository(
    private val taskDao: TaskDao,
    private val taskListDao: TaskListDao,
    private val taskRepository: TaskRepository,
    private val listRepository: ListRepository? = null,
    private val profileId: String = "",
    private val profileName: String = "",
) {
    fun observeGroups(): Flow<List<TrashGroup>> =
        combine(taskDao.observeTrash(), taskListDao.observeAllIncludingTrash()) { tasks, lists ->
            val listNames = lists.associate { it.listId to it.name }
            val deletedLists = lists.filter { it.deletedAt != null }
            val taskGroups = tasks.groupBy { it.listId }
            (taskGroups.keys + deletedLists.map { it.listId }).distinct()
                .map { listId ->
                    val rows = taskGroups[listId].orEmpty()
                    TrashGroup(
                        listId = listId,
                        listName = listNames[listId] ?: "Unbekannte Liste",
                        tasks = rows.map { it.toDomain() }.sortedByDescending { it.deletedAt },
                        isDeletedList = deletedLists.any { it.listId == listId },
                        profileId = profileId,
                        profileName = profileName,
                    )
                }
                .sortedWith(compareBy<TrashGroup> { group ->
                    lists.indexOfFirst { it.listId == group.listId }.takeIf { it >= 0 } ?: Int.MAX_VALUE
                }.thenBy { it.listName.lowercase() })
        }

    fun observeCount(): Flow<Int> = combine(taskDao.observeTrash(), taskListDao.observeAllIncludingTrash()) { tasks, lists ->
        tasks.size + lists.count { list ->
            list.deletedAt != null && tasks.none { it.listId == list.listId }
        }
    }

    suspend fun restore(task: Task) {
        val stored = taskDao.getByIdIncludingTrash(task.uid)?.toDomain() ?: return
        val list = taskListDao.getByIdIncludingTrash(stored.listId)
            ?: error("Die Liste „Unbekannte Liste“ ist nicht verfügbar; die Aufgabe kann nicht wiederhergestellt werden.")
        if (list.deletedAt != null) {
            (listRepository ?: error("Die gelöschte Liste kann ohne Kalenderverbindung nicht wiederhergestellt werden."))
                .restoreDeletedList(list.listId)
        }
        taskRepository.restoreTasks(listOf(stored))
    }

    suspend fun restoreGroup(listId: String) {
        val list = taskListDao.getByIdIncludingTrash(listId)
            ?: error("Die gelöschte Liste ist nicht mehr verfügbar.")
        if (list.deletedAt != null) {
            (listRepository ?: error("Die gelöschte Liste kann ohne Kalenderverbindung nicht wiederhergestellt werden."))
                .restoreDeletedList(listId)
        }
        val tasks = taskDao.getAllInTrash().filter { it.listId == listId }.map { it.toDomain() }
        taskRepository.restoreTasks(tasks)
    }

    suspend fun deleteGroupPermanently(listId: String) {
        taskDao.deleteByList(listId)
        taskListDao.deleteById(listId)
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
