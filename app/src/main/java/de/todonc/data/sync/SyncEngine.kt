package de.todonc.data.sync

import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.DavException
import de.todonc.data.caldav.DavXml
import de.todonc.data.ical.VTodoCodec
import de.todonc.domain.conflict.ConflictMerger
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.util.UUID

data class SyncSummary(
    val lists: Int = 0,
    val pulled: Int = 0,
    val pushed: Int = 0,
    val conflicts: Int = 0,
    val failures: Int = 0,
)

class SyncEngine(
    private val client: DavClient,
    private val discovery: CalDavDiscovery,
    private val store: SyncStore,
    private val codec: VTodoCodec = VTodoCodec,
) {
    suspend fun sync(): SyncSummary {
        val pushed = push()
        val pulled = pull()
        return SyncSummary(
            lists = pulled.lists,
            pulled = pulled.pulled,
            pushed = pushed.pushed,
            conflicts = pushed.conflicts,
            failures = pushed.failures + pulled.failures,
        )
    }

    suspend fun pull(): SyncSummary {
        val principal = discovery.principal()
        val home = discovery.calendarHome(principal)
        val lists = discovery.listCalendars(home)
        store.upsertLists(lists)
        reconcileMissingLists(lists, Instant.now())
        var pulled = 0
        var failures = 0
        for (discovered in lists) {
            val list = store.getList(discovered.listId) ?: discovered
            try {
                pulled += if (list.syncToken.isNullOrBlank()) fullPull(list) else incrementalPull(list)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: DavException) {
                if (failure.status == 401 || failure.status == 403) throw failure
                if (list.syncToken != null && failure.status in INVALID_SYNC_TOKEN_STATUSES) {
                    store.setSyncState(list.listId, null, list.ctag)
                    try {
                        pulled += fullPull(list.copy(syncToken = null))
                    } catch (retryFailure: CancellationException) {
                        throw retryFailure
                    } catch (retryFailure: DavException) {
                        if (retryFailure.status == 401 || retryFailure.status == 403) throw retryFailure
                        if (!list.readOnly) failures++
                        println("ToDoNCSync: pull retry failed list=${list.name} status=${retryFailure.status}")
                    } catch (retryFailure: Exception) {
                        if (!list.readOnly) failures++
                        println("ToDoNCSync: pull retry failed list=${list.name} error=${retryFailure.message}")
                    }
                } else if (!list.readOnly) {
                    failures++
                    println("ToDoNCSync: pull failed list=${list.name} status=${failure.status}")
                }
            } catch (failure: Exception) {
                // Read-only calendars (for example Deck) may contain components or
                // permissions that this client cannot parse. They must not block
                // synchronisation of the user's writable lists.
                if (!list.readOnly) {
                    failures++
                    println("ToDoNCSync: pull failed list=${list.name} error=${failure::class.simpleName}: ${failure.message}")
                }
            }
        }
        return SyncSummary(lists.size, pulled, failures = failures)
    }

    private suspend fun reconcileMissingLists(discovered: List<TaskList>, now: Instant) {
        val discoveredIds = discovered.mapTo(mutableSetOf(), TaskList::listId)
        store.getListsIncludingTrash().forEach { list ->
            if (list.deletedAt == null && list.listId !in discoveredIds &&
                !list.readOnly && !list.href.startsWith("pending://")
            ) {
                store.markListDeleted(list.listId, now)
            }
        }
    }

    suspend fun push(): SyncSummary {
        val queue = store.getPendingOps().toMutableList()
        var pushed = 0
        var conflicts = 0
        var failures = 0
        var index = 0
        while (index < queue.size) {
            val op = queue[index++]
            val list = store.getList(op.listId)
            if (list == null || list.readOnly) {
                failures++
                continue
            }
            try {
                when (op.type) {
                    PendingOpType.CREATE -> pushCreate(op, list)
                    PendingOpType.UPDATE -> pushUpdate(op, list)
                    PendingOpType.DELETE -> pushDelete(op, list)
                }
                pushed++
                store.deletePendingOp(op.id)
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: DavException) {
                if (failure.status == 401 || failure.status == 403) throw failure
                if (failure.status in CONFLICT_STATUSES) {
                    val generated = resolveConflict(op, list)
                    conflicts++
                    pushed++
                    store.deletePendingOp(op.id)
                    queue.addAll(generated)
                } else {
                    failures++
                    println("ToDoNCSync: push failed list=${list.name} type=${op.type} status=${failure.status}")
                    store.upsertPendingOp(op.copy(attempts = op.attempts + 1))
                }
            } catch (failure: Exception) {
                failures++
                println("ToDoNCSync: push failed list=${list.name} type=${op.type} error=${failure::class.simpleName}: ${failure.message}")
                store.upsertPendingOp(op.copy(attempts = op.attempts + 1))
            }
        }
        return SyncSummary(pushed = pushed, conflicts = conflicts, failures = failures)
    }

    private suspend fun fullPull(list: TaskList): Int {
        val response = client.report(list.href, "1", DavXml.calendarQueryVtodo())
        var count = 0
        val retainedUids = linkedSetOf<String>()
        val remoteTasks = mutableListOf<Task>()
        response.responses.forEach { item ->
            val ics = item.calendarData ?: return@forEach
            val parsed = runCatching { codec.parse(ics, list.listId).getOrThrow() }.getOrNull() ?: return@forEach
            val etag = item.properties["getetag"]
            val clean = parsed.task.copy(
                href = item.href,
                etag = etag,
                rawIcs = parsed.rawIcs,
                baseJson = parsed.rawIcs,
                dirtyMask = emptySet(),
            )
            remoteTasks += clean
            retainedUids += clean.uid
            count++
        }
        val state = client.propfind(list.href, "0", DavXml.calendarList()).responses.firstOrNull()
        val token = state?.properties?.get("sync-token")?.takeIf(String::isNotBlank)
        val ctag = state?.properties?.get("getctag")?.takeIf(String::isNotBlank) ?: list.ctag
        // A VTODO may reference its parent task via RELATED-TO. Room enforces the
        // self-referencing foreign key, so parents must be inserted before children,
        // regardless of the order in the CalDAV response.
        orderParentsFirst(remoteTasks).forEach { store.upsertTask(it) }
        store.deleteTasksNotInList(list.listId, retainedUids)
        store.setSyncState(list.listId, token, ctag)
        return count
    }

    private fun orderParentsFirst(tasks: List<Task>): List<Task> {
        val byUid = tasks.associateBy(Task::uid)
        val result = LinkedHashMap<String, Task>()
        fun add(task: Task, visiting: MutableSet<String>) {
            if (task.uid in result || !visiting.add(task.uid)) return
            task.parentTaskId?.let { parentUid -> byUid[parentUid]?.let { add(it, visiting) } }
            result[task.uid] = task
            visiting.remove(task.uid)
        }
        tasks.forEach { add(it, mutableSetOf()) }
        return result.values.toList()
    }

    private suspend fun incrementalPull(list: TaskList): Int {
        val response = client.report(list.href, "1", DavXml.syncCollection(requireNotNull(list.syncToken)))
        if (response.responses.any { it.status in INVALID_SYNC_TOKEN_STATUSES }) {
            store.setSyncState(list.listId, null, list.ctag)
            return fullPull(list.copy(syncToken = null))
        }
        var count = 0
        var newToken: String? = response.syncToken
        response.responses.forEach { item ->
            item.properties["sync-token"]?.takeIf(String::isNotBlank)?.let { newToken = it }
            if (item.status == 404) {
                store.deleteTaskByHref(item.href)
            } else if (item.href.trimEnd('/') != list.href.trimEnd('/') && item.status in SUCCESS_STATUSES) {
                val parsed = runCatching { codec.parse(client.get(item.href), list.listId).getOrThrow() }.getOrNull()
                    ?: return@forEach
                val clean = parsed.task.copy(
                    href = item.href,
                    etag = item.properties["getetag"],
                    rawIcs = parsed.rawIcs,
                    baseJson = parsed.rawIcs,
                    dirtyMask = emptySet(),
                )
                store.upsertTask(clean)
                count++
            }
        }
        val token = newToken ?: response.responses.firstOrNull { it.properties.containsKey("sync-token") }
            ?.properties?.get("sync-token") ?: list.syncToken
        store.setSyncState(list.listId, token, list.ctag)
        return count
    }

    private suspend fun pushCreate(op: PendingOp, list: TaskList) {
        val task = op.taskUid?.let { store.getTask(it) } ?: decodeTask(op.payload, list.listId)
            ?: error("CREATE operation has no task")
        val href = task.href ?: "${list.href.trimEnd('/')}/${task.uid}.ics"
        val raw = codec.render(task)
        client.put(href, raw, ifNoneMatch = "*")
        val etag = etag(href)
        store.upsertTask(task.copy(href = href, etag = etag, rawIcs = raw, dirtyMask = emptySet()).asServerBase())
    }

    private suspend fun pushUpdate(op: PendingOp, list: TaskList) {
        val task = op.taskUid?.let { store.getTask(it) } ?: error("UPDATE operation task is missing")
        val href = task.href ?: "${list.href.trimEnd('/')}/${task.uid}.ics"
        val raw = codec.render(task)
        client.put(href, raw, ifMatch = task.etag ?: error("UPDATE task has no ETag"))
        store.upsertTask(task.copy(href = href, etag = etag(href), rawIcs = raw, dirtyMask = emptySet(), baseJson = raw))
    }

    private suspend fun pushDelete(op: PendingOp, list: TaskList) {
        val task = op.taskUid?.let { store.getTask(it) }
        val snapshot = task ?: decodeTask(op.payload, list.listId)
        val href = snapshot?.href ?: "${list.href.trimEnd('/')}/${op.taskUid ?: snapshot?.uid}.ics"
        try {
            client.delete(href, snapshot?.etag)
        } catch (failure: DavException) {
            if (failure.status != 404) throw failure
        }
        op.taskUid?.let { store.deleteTask(it) }
    }

    private suspend fun resolveConflict(op: PendingOp, list: TaskList): List<PendingOp> {
        if (op.type == PendingOpType.DELETE) {
            // A concurrent server edit wins over a stale delete; keep the server copy.
            val local = op.taskUid?.let { store.getTask(it) } ?: decodeTask(op.payload, list.listId)
            val href = local?.href ?: "${list.href.trimEnd('/')}/${op.taskUid ?: local?.uid}.ics"
            val server = fetchServerTask(href, list.listId)
            if (server == null) op.taskUid?.let { store.deleteTask(it) } else store.upsertTask(server)
            return emptyList()
        }

        val local = op.taskUid?.let { store.getTask(it) } ?: decodeTask(op.payload, list.listId)
            ?: error("Conflicting operation has no local task")
        val href = local.href ?: "${list.href.trimEnd('/')}/${local.uid}.ics"
        val server = fetchServerTask(href, list.listId)
        val base = local.baseJson?.let { decodeTask(it, list.listId) }
        val merged = ConflictMerger.merge(base, local, server, local.dirtyMask)
        val generated = mutableListOf<PendingOp>()
        merged.merged?.let { result ->
            if (server == null) store.deleteTask(local.uid) else store.upsertTask(result.copy(
                href = server.href,
                etag = server.etag,
                rawIcs = server.rawIcs,
                baseJson = server.rawIcs,
            ))
            if (result.dirtyMask.isNotEmpty()) {
                generated += enqueue(PendingOpType.UPDATE, result, codec.render(result))
            }
        } ?: store.deleteTask(local.uid)

        merged.conflictCopy?.let { conflictCopy ->
            val newCopy = conflictCopy.copy(href = null, baseJson = null)
            store.upsertTask(newCopy)
            generated += enqueue(PendingOpType.CREATE, newCopy, codec.render(newCopy))
        }
        return generated
    }

    private suspend fun fetchServerTask(href: String, listId: String): Task? = try {
        val parsed = codec.parse(client.get(href), listId).getOrThrow()
        parsed.task.copy(href = href, etag = etag(href), rawIcs = parsed.rawIcs, baseJson = parsed.rawIcs)
    } catch (failure: DavException) {
        if (failure.status == 404) null else throw failure
    }

    private suspend fun etag(href: String): String? {
        val response = client.propfind(href, "0", DavXml.getEtag()).responses
            .firstOrNull { it.properties.containsKey("getetag") }
        return response?.properties?.get("getetag")?.takeIf(String::isNotBlank)
    }

    private fun decodeTask(payload: String, listId: String): Task? {
        val decoded = PendingTaskPayloadCodec.decode(payload) ?: return codec.parse(payload, listId).getOrNull()?.task
        return codec.parse(decoded.ics, listId).getOrNull()?.task?.copy(href = decoded.href, etag = decoded.etag)
    }

    private suspend fun enqueue(type: PendingOpType, task: Task, payload: String): PendingOp {
        val op = PendingOp(
            id = UUID.randomUUID().toString(), type = type, listId = task.listId,
            taskUid = task.uid, payload = PendingTaskPayloadCodec.encode(task, payload), createdAt = Instant.now(),
        )
        store.upsertPendingOp(op)
        return op
    }

    private fun Task.asServerBase(): Task = copy(baseJson = rawIcs, dirtyMask = emptySet())

    private companion object {
        val INVALID_SYNC_TOKEN_STATUSES = setOf(403, 507)
        val CONFLICT_STATUSES = setOf(409, 412)
        val SUCCESS_STATUSES = setOf(200, 201, 207)
    }
}
