package de.todonc.data.sync

import de.todonc.data.local.dao.PendingOpDao
import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.toDomain
import de.todonc.data.local.toEntity
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant

interface SyncStore {
    suspend fun upsertLists(lists: List<TaskList>)
    suspend fun getLists(): List<TaskList>
    suspend fun getList(listId: String): TaskList?
    suspend fun getListsIncludingTrash(): List<TaskList>
    suspend fun getListIncludingTrash(listId: String): TaskList?
    suspend fun deleteList(listId: String)
    suspend fun markListDeleted(listId: String, deletedAt: Instant)
    suspend fun restoreList(list: TaskList)
    suspend fun upsertTask(task: Task)
    suspend fun getTasks(): List<Task>
    suspend fun getTasksIncludingTrash(): List<Task>
    suspend fun getTask(uid: String): Task?
    suspend fun getTaskByHref(href: String): Task?
    suspend fun deleteTask(uid: String)
    suspend fun deleteTaskByHref(href: String)
    suspend fun deleteTasksNotInList(listId: String, retainedUids: Set<String>)
    suspend fun setSyncState(listId: String, syncToken: String?, ctag: String?)
    suspend fun getPendingOps(): List<PendingOp>
    suspend fun upsertPendingOp(op: PendingOp)
    suspend fun deletePendingOp(id: String)
}

class RoomSyncStore(
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val pendingOpDao: PendingOpDao,
) : SyncStore {
    override suspend fun upsertLists(lists: List<TaskList>) {
        val merged = lists.map { incoming ->
            val existing = taskListDao.getByIdIncludingTrash(incoming.listId)?.toDomain()
            incoming.copy(
                syncToken = existing?.syncToken,
                lastSyncAt = existing?.lastSyncAt,
                deletedAt = existing?.deletedAt ?: incoming.deletedAt,
            ).toEntity()
        }
        taskListDao.insertAll(merged)
    }
    override suspend fun getLists(): List<TaskList> = taskListDao.getAll().map { it.toDomain() }
    override suspend fun getList(listId: String): TaskList? = taskListDao.getById(listId)?.toDomain()
    override suspend fun getListsIncludingTrash(): List<TaskList> = taskListDao.getAllIncludingTrash().map { it.toDomain() }
    override suspend fun getListIncludingTrash(listId: String): TaskList? = taskListDao.getByIdIncludingTrash(listId)?.toDomain()
    override suspend fun deleteList(listId: String) {
        taskListDao.deleteById(listId)
        taskDao.deleteByList(listId)
        pendingOpDao.deleteByList(listId)
    }
    override suspend fun markListDeleted(listId: String, deletedAt: Instant) {
        val list = taskListDao.getByIdIncludingTrash(listId) ?: return
        taskListDao.insert(list.copy(deletedAt = deletedAt))
        taskDao.markListDeleted(listId, deletedAt)
        pendingOpDao.deleteByList(listId)
    }
    override suspend fun restoreList(list: TaskList) {
        taskListDao.insert(list.copy(deletedAt = null).toEntity())
    }
    override suspend fun upsertTask(task: Task) {
        val entity = task.toEntity()
        // A server pull can still contain a task that is waiting in the local trash.
        // Keep the tombstone so it cannot reappear in the active task lists.
        val trashed = taskDao.getByIdIncludingTrash(task.uid)?.deletedAt != null
        taskDao.insert(if (trashed) entity.copy(deletedAt = taskDao.getByIdIncludingTrash(task.uid)?.deletedAt) else entity)
    }
    override suspend fun getTasks(): List<Task> = taskDao.getAll().map { it.toDomain() }
    override suspend fun getTasksIncludingTrash(): List<Task> = taskDao.getAllIncludingTrash().map { it.toDomain() }
    override suspend fun getTask(uid: String): Task? = taskDao.getById(uid)?.toDomain()
    override suspend fun getTaskByHref(href: String): Task? = taskDao.getByHref(href)?.toDomain()
    override suspend fun deleteTask(uid: String) = taskDao.deleteByIdIfNotTrashed(uid)
    override suspend fun deleteTaskByHref(href: String) {
        taskDao.getByHref(href)?.let { taskDao.deleteByIdIfNotTrashed(it.uid) }
    }
    override suspend fun deleteTasksNotInList(listId: String, retainedUids: Set<String>) =
        taskDao.deleteMissingFromList(listId, retainedUids.toList())
    override suspend fun setSyncState(listId: String, syncToken: String?, ctag: String?) =
        taskListDao.updateSyncState(listId, syncToken, ctag, Instant.now())
    override suspend fun getPendingOps(): List<PendingOp> = pendingOpDao.getAll().map { it.toDomain() }
    override suspend fun upsertPendingOp(op: PendingOp) = pendingOpDao.insert(op.toEntity())
    override suspend fun deletePendingOp(id: String) {
        pendingOpDao.getById(id)?.let { pendingOpDao.delete(it) }
    }
}

class InMemorySyncStore : SyncStore {
    private val mutex = Mutex()
    private val lists = linkedMapOf<String, TaskList>()
    private val tasks = linkedMapOf<String, Task>()
    private val ops = linkedMapOf<String, PendingOp>()

    override suspend fun upsertLists(lists: List<TaskList>) = mutex.withLock {
        lists.forEach { incoming ->
            val existing = this.lists[incoming.listId]
            this.lists[incoming.listId] = incoming.copy(
                syncToken = existing?.syncToken,
                lastSyncAt = existing?.lastSyncAt,
                deletedAt = existing?.deletedAt ?: incoming.deletedAt,
            )
        }
    }
    override suspend fun getLists(): List<TaskList> = mutex.withLock { lists.values.filter { it.deletedAt == null } }
    override suspend fun getList(listId: String): TaskList? = mutex.withLock { lists[listId]?.takeIf { it.deletedAt == null } }
    override suspend fun getListsIncludingTrash(): List<TaskList> = mutex.withLock { lists.values.toList() }
    override suspend fun getListIncludingTrash(listId: String): TaskList? = mutex.withLock { lists[listId] }
    override suspend fun deleteList(listId: String) {
        mutex.withLock {
            lists.remove(listId)
            tasks.entries.removeAll { it.value.listId == listId }
            ops.entries.removeAll { it.value.listId == listId }
        }
    }
    override suspend fun markListDeleted(listId: String, deletedAt: Instant) = mutex.withLock {
        lists[listId]?.let { lists[listId] = it.copy(deletedAt = deletedAt) }
        tasks.entries.filter { it.value.listId == listId }.forEach { (uid, task) ->
            tasks[uid] = task.copy(deletedAt = deletedAt)
        }
        ops.entries.removeAll { it.value.listId == listId }
        Unit
    }
    override suspend fun restoreList(list: TaskList) = mutex.withLock {
        val existing = lists[list.listId]
        lists[list.listId] = list.copy(
            deletedAt = null,
            syncToken = existing?.syncToken,
            lastSyncAt = existing?.lastSyncAt,
        )
    }
    override suspend fun upsertTask(task: Task) = mutex.withLock {
        val deletedAt = tasks[task.uid]?.deletedAt
        tasks[task.uid] = if (deletedAt != null) task.copy(deletedAt = deletedAt) else task
    }
    override suspend fun getTasks(): List<Task> = mutex.withLock { tasks.values.filter { it.deletedAt == null } }
    override suspend fun getTasksIncludingTrash(): List<Task> = mutex.withLock { tasks.values.toList() }
    override suspend fun getTask(uid: String): Task? = mutex.withLock { tasks[uid]?.takeIf { it.deletedAt == null } }
    override suspend fun getTaskByHref(href: String): Task? = mutex.withLock { tasks.values.firstOrNull { it.href == href && it.deletedAt == null } }
    override suspend fun deleteTask(uid: String) { mutex.withLock { tasks[uid]?.let { if (it.deletedAt == null) tasks.remove(uid) } } }
    override suspend fun deleteTaskByHref(href: String) {
        mutex.withLock { tasks.values.firstOrNull { it.href == href && it.deletedAt == null }?.let { tasks.remove(it.uid) } }
    }
    override suspend fun deleteTasksNotInList(listId: String, retainedUids: Set<String>) {
        mutex.withLock { tasks.entries.removeAll { it.value.listId == listId && it.value.deletedAt == null && it.key !in retainedUids } }
    }
    override suspend fun setSyncState(listId: String, syncToken: String?, ctag: String?) {
        mutex.withLock { lists[listId]?.let { lists[listId] = it.copy(syncToken = syncToken, ctag = ctag, lastSyncAt = Instant.now()) } }
    }
    override suspend fun getPendingOps(): List<PendingOp> = mutex.withLock { ops.values.sortedWith(compareBy(PendingOp::createdAt, PendingOp::id)) }
    override suspend fun upsertPendingOp(op: PendingOp) { mutex.withLock { ops[op.id] = op } }
    override suspend fun deletePendingOp(id: String) { mutex.withLock { ops.remove(id) } }
}
