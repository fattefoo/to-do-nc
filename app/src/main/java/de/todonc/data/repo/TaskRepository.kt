package de.todonc.data.repo

import de.todonc.data.ical.VTodoCodec
import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.toDomain
import de.todonc.data.local.toEntity
import de.todonc.data.sync.SyncStore
import de.todonc.data.sync.PendingTaskPayloadCodec
import de.todonc.data.reminder.TaskReminderScheduler
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import de.todonc.domain.recurrence.RecurrenceEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.util.UUID

class TaskRepository(
    private val taskListDao: TaskListDao,
    private val taskDao: TaskDao,
    private val store: SyncStore,
    private val reminderScheduler: TaskReminderScheduler? = null,
) {
    fun observeLists(): Flow<List<TaskList>> = taskListDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    fun observeTasks(listId: String): Flow<List<Task>> = taskDao.observeByList(listId).map { rows -> rows.map { it.toDomain() } }

    fun observeAllTasks(): Flow<List<Task>> = taskDao.observeAllTasks().map { rows -> rows.map { it.toDomain() } }

    fun observeChildren(parentTaskId: String): Flow<List<Task>> = taskDao.observeChildren(parentTaskId).map { rows -> rows.map { it.toDomain() } }

    suspend fun getTask(uid: String): Task? = store.getTask(uid)

    suspend fun createTask(list: TaskList, task: Task) {
        require(task.listId == list.listId) { "Task/list IDs do not match" }
        require(!list.readOnly) { "Cannot create a task in a read-only list" }
        store.upsertTask(task.copy(href = null, etag = null))
        reminderScheduler?.schedule(task)
        enqueue(PendingOpType.CREATE, task.copy(href = null, etag = null))
    }

    suspend fun updateTask(task: Task, dirtyFields: Set<DirtyField>) {
        require(dirtyFields.isNotEmpty()) { "At least one changed field is required" }
        val list = store.getList(task.listId) ?: error("Task list was not found")
        require(!list.readOnly) { "Cannot update a task in a read-only list" }
        val previous = store.getTask(task.uid)
        val completingRecurrence = previous?.status != TaskStatus.COMPLETED &&
            task.status == TaskStatus.COMPLETED && task.rrule != null
        val recurrenceCompletedAt = task.completedAt ?: Instant.now()
        val recurring = if (completingRecurrence) {
            RecurrenceEngine.nextOccurrence(task, recurrenceCompletedAt)?.let { result ->
                val anchored = RecurrenceEngine.withSeriesStart(
                    task,
                    recurrenceCompletedAt,
                    java.time.ZoneId.systemDefault(),
                    VTodoCodec.render(task),
                )
                task.copy(
                    status = TaskStatus.NEEDS_ACTION,
                    percentComplete = 0,
                    completedAt = null,
                    due = result.due,
                    reminder = result.reminder,
                    sequence = task.sequence,
                    rawIcs = anchored.rawIcs,
                )
            }
        } else {
            null
        }
        val savedTask = recurring ?: task
        val effectiveDirtyFields = if (recurring != null) {
            dirtyFields + setOf(
                DirtyField.STATUS,
                DirtyField.PERCENT_COMPLETE,
                DirtyField.COMPLETED_AT,
                DirtyField.DUE,
                DirtyField.REMINDER,
            )
        } else {
            dirtyFields
        }
        val changed = savedTask.copy(
            dirtyMask = (previous?.dirtyMask.orEmpty() + effectiveDirtyFields),
            baseJson = previous?.baseJson ?: savedTask.baseJson,
        )
        store.upsertTask(changed)
        reminderScheduler?.schedule(changed)
        enqueue(PendingOpType.UPDATE, changed)
    }

    suspend fun deleteTask(task: Task) {
        val list = store.getList(task.listId) ?: error("Task list was not found")
        require(!list.readOnly) { "Cannot delete a task in a read-only list" }
        val activeTasks = store.getTasks()
        val childrenByParent = activeTasks.groupBy { it.parentTaskId }
        val subtree = mutableListOf<Task>()
        fun collect(node: Task) {
            if (subtree.any { it.uid == node.uid }) return
            subtree += node
            childrenByParent[node.uid].orEmpty().forEach(::collect)
        }
        collect(task)
        val deletedAt = Instant.now()
        subtree.forEach { target ->
            val existingOps = store.getPendingOps().filter { it.taskUid == target.uid }
            val unsyncedCreate = existingOps.any { it.type == PendingOpType.CREATE } && target.href == null
            existingOps.forEach { store.deletePendingOp(it.id) }
            if (!unsyncedCreate) {
                enqueue(PendingOpType.DELETE, target)
            }
            taskDao.markDeleted(target.uid, deletedAt)
            reminderScheduler?.cancel(target.uid)
        }
    }

    suspend fun deleteTasks(tasks: List<Task>) {
        tasks.forEach { deleteTask(it) }
    }

    suspend fun copyTask(
        task: Task,
        targetList: TaskList,
        newUid: String = UUID.randomUUID().toString(),
        parentTaskId: String? = null,
    ): Task {
        require(task.listId != targetList.listId || newUid != task.uid) { "Task is already in the target list" }
        require(!targetList.readOnly) { "Cannot copy a task into a read-only list" }
        val order = (store.getTasks().filter { it.listId == targetList.listId }.maxOfOrNull(Task::sortOrder) ?: 0) + 1024
        val copy = task.copy(
            uid = newUid,
            listId = targetList.listId,
            href = null,
            etag = null,
            rawIcs = null,
            baseJson = null,
            dirtyMask = emptySet(),
            parentTaskId = parentTaskId,
            sortOrder = order,
        )
        createTask(targetList, copy)
        return copy
    }

    suspend fun moveTask(task: Task, targetList: TaskList): Task {
        if (task.listId == targetList.listId) return task
        val moved = copyTask(task, targetList)
        deleteTask(task)
        return moved
    }

    suspend fun restoreTasks(tasks: List<Task>) {
        // Parents must be restored before children because of the self-referencing FK.
        tasks.sortedBy { it.parentTaskId != null }.forEach { task ->
            val restored = task.copy(deletedAt = null)
            val existingOps = store.getPendingOps().filter { it.taskUid == task.uid }
            val deleteOps = existingOps.filter { it.type == PendingOpType.DELETE }
            taskDao.markRestored(task.uid)
            if (deleteOps.isNotEmpty()) {
                // The server delete had not completed yet. Keep the server copy and
                // simply remove the pending delete operation.
                deleteOps.forEach { store.deletePendingOp(it.id) }
                store.upsertTask(restored)
                reminderScheduler?.schedule(restored)
            } else if (existingOps.none { it.type == PendingOpType.CREATE || it.type == PendingOpType.UPDATE }) {
                // Either the task was never synced or the server delete already
                // completed. Recreate it at its deterministic UID path.
                val recreated = restored.copy(href = null, etag = null, rawIcs = null, baseJson = null)
                store.upsertTask(recreated)
                reminderScheduler?.schedule(recreated)
                enqueue(PendingOpType.CREATE, recreated)
            } else {
                store.upsertTask(restored)
                reminderScheduler?.schedule(restored)
            }
        }
    }

    private suspend fun enqueue(type: PendingOpType, task: Task) {
        store.upsertPendingOp(
            PendingOp(
                id = UUID.randomUUID().toString(),
                type = type,
                listId = task.listId,
                taskUid = task.uid,
                payload = PendingTaskPayloadCodec.encode(task, VTodoCodec.render(task)),
                createdAt = Instant.now(),
            ),
        )
    }
}
