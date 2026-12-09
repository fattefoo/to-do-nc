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
    suspend fun deleteList(listId: String)
    suspend fun upsertTask(task: Task)
    suspend fun getTasks(): List<Task>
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
            val existing = taskListDao.getById(incoming.listId)?.toDomain()
            incoming.copy(syncToken = existing?.syncToken, lastSyncAt = existing?.lastSyncAt).toEntity()
        }
        taskListDao.insertAll(merged)
    }
    override suspend fun getLists(): List<TaskList> = taskListDao.getAll().map { it.toDomain() }
    override suspend fun getList(listId: String): TaskList? = taskListDao.getById(listId)?.toDomain()
    override suspend fun deleteList(listId: String) {
        taskListDao.deleteById(listId)
        taskDao.deleteByList(listId)
        pendingOpDao.deleteByList(listId)
    }
    override suspend fun upsertTask(task: Task) = taskDao.insert(task.toEntity())
    override suspend fun getTasks(): List<Task> = taskDao.getAll().map { it.toDomain() }
    override suspend fun getTask(uid: String): Task? = taskDao.getById(uid)?.toDomain()
    override suspend fun getTaskByHref(href: String): Task? = taskDao.getByHref(href)?.toDomain()
    override suspend fun deleteTask(uid: String) = taskDao.deleteById(uid)
    override suspend fun deleteTaskByHref(href: String) {
        taskDao.getByHref(href)?.let { taskDao.deleteById(it.uid) }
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
            )
        }
    }
    override suspend fun getLists(): List<TaskList> = mutex.withLock { lists.values.toList() }
    override suspend fun getList(listId: String): TaskList? = mutex.withLock { lists[listId] }
    override suspend fun deleteList(listId: String) {
        mutex.withLock {
            lists.remove(listId)
            tasks.entries.removeAll { it.value.listId == listId }
            ops.entries.removeAll { it.value.listId == listId }
        }
    }
    override suspend fun upsertTask(task: Task) = mutex.withLock { tasks[task.uid] = task }
    override suspend fun getTasks(): List<Task> = mutex.withLock { tasks.values.toList() }
    override suspend fun getTask(uid: String): Task? = mutex.withLock { tasks[uid] }
    override suspend fun getTaskByHref(href: String): Task? = mutex.withLock { tasks.values.firstOrNull { it.href == href } }
    override suspend fun deleteTask(uid: String) { mutex.withLock { tasks.remove(uid) } }
    override suspend fun deleteTaskByHref(href: String) {
        mutex.withLock { tasks.values.firstOrNull { it.href == href }?.let { tasks.remove(it.uid) } }
    }
    override suspend fun deleteTasksNotInList(listId: String, retainedUids: Set<String>) {
        mutex.withLock { tasks.entries.removeAll { it.value.listId == listId && it.key !in retainedUids } }
    }
    override suspend fun setSyncState(listId: String, syncToken: String?, ctag: String?) {
        mutex.withLock { lists[listId]?.let { lists[listId] = it.copy(syncToken = syncToken, ctag = ctag, lastSyncAt = Instant.now()) } }
    }
    override suspend fun getPendingOps(): List<PendingOp> = mutex.withLock { ops.values.sortedWith(compareBy(PendingOp::createdAt, PendingOp::id)) }
    override suspend fun upsertPendingOp(op: PendingOp) { mutex.withLock { ops[op.id] = op } }
    override suspend fun deletePendingOp(id: String) { mutex.withLock { ops.remove(id) } }
}
