package de.todonc.data.repo

import de.todonc.data.caldav.ListMetadata
import de.todonc.data.sync.SyncStore
import de.todonc.data.reminder.TaskReminderScheduler
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.isOwnedBy
import de.todonc.domain.validation.ListTreeValidator
import de.todonc.domain.validation.TaskListValidator
import java.util.UUID
import java.time.Instant

interface ListCalendarApi {
    suspend fun createList(name: String, color: String, metadata: ListMetadata): String
    suspend fun updateList(list: TaskList, name: String? = null, color: String? = null, order: Int? = null, metadata: ListMetadata? = null)
    suspend fun deleteList(list: TaskList)
}

class ListRepository(
    private val store: SyncStore,
    private val api: ListCalendarApi,
    private val sync: suspend () -> Unit = {},
    private val reminderScheduler: TaskReminderScheduler? = null,
    private val currentUserLogin: () -> String? = { null },
) {
    private data class ListChanges(
        val name: String? = null,
        val color: String? = null,
        val order: Int? = null,
        val metadata: ListMetadata? = null,
    )

    suspend fun createList(name: String, color: String, parentListId: String?): TaskList {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Der Listenname darf nicht leer sein." }
        require(COLOR.matches(color)) { "Bitte eine Farbe im Format #RRGGBB eingeben." }
        val cleanColor = color.uppercase()
        val lists = store.getLists()
        val parent = parentListId?.let { id -> lists.firstOrNull { it.listId == id } ?: error("Die übergeordnete Liste wurde nicht gefunden.") }
        require(parent?.readOnly != true) { "In einer Nur-Lesen-Liste kann keine Unterliste angelegt werden." }
        val id = UUID.randomUUID().toString()
        val list = TaskList(
            listId = id,
            href = "pending://$id",
            name = cleanName,
            color = cleanColor,
            order = (lists.filter { it.parentListId == parentListId }.maxOfOrNull(TaskList::order) ?: -1) + 1,
            parentListId = parentListId,
        )
        require(TaskListValidator.validate(list).isEmpty()) { "Listenname, Farbe oder Reihenfolge sind ungültig." }
        validate(lists + list)
        store.upsertLists(listOf(list))
        val href = try {
            api.createList(cleanName, cleanColor, ListMetadata(listId = id, parentListId = parentListId))
        } catch (failure: Throwable) {
            store.deleteList(id)
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            throw failure
        }
        val created = list.copy(href = href)
        store.upsertLists(listOf(created))
        runSync()
        return created
    }

    suspend fun renameList(listId: String, name: String) = update(listId) { list ->
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Der Listenname darf nicht leer sein." }
        val changed = list.copy(name = cleanName)
        require(TaskListValidator.validate(changed).none { it.code == de.todonc.domain.validation.ValidationErrorCode.LIST_NAME_TOO_LONG }) {
            "Der Listenname darf höchstens ${TaskListValidator.MAX_NAME_LENGTH} Zeichen lang sein."
        }
        changed to ListChanges(name = cleanName)
    }

    suspend fun setColor(listId: String, color: String) = update(listId) { list ->
        require(COLOR.matches(color)) { "Bitte eine Farbe im Format #RRGGBB eingeben." }
        list.copy(color = color.uppercase()) to ListChanges(color = color.uppercase())
    }

    suspend fun setOrder(listId: String, order: Int) = update(listId) { list ->
        require(order >= 0) { "Die Reihenfolge muss positiv sein." }
        list.copy(order = order) to ListChanges(order = order)
    }

    suspend fun moveList(listId: String, parentListId: String?) = update(listId) { list ->
        require(parentListId != listId) { "Eine Liste kann nicht ihr eigener Elternknoten sein." }
        require(parentListId == null || store.getList(parentListId)?.readOnly == false) {
            "Eine Liste kann nicht unter einer schreibgeschützten Liste abgelegt werden."
        }
        val changed = list.copy(parentListId = parentListId)
        validate(store.getLists().map { if (it.listId == listId) changed else it })
        changed to ListChanges(metadata = ListMetadata(listId = listId, parentListId = parentListId))
    }

    suspend fun deleteList(listId: String) {
        val list = store.getList(listId) ?: error("Die Liste wurde nicht gefunden.")
        require(list.isOwnedBy(currentUserLogin())) { "Nur der Eigentümer kann diese geteilte Liste löschen." }
        require(!list.readOnly) { "Diese Liste ist schreibgeschützt." }
        require(store.getListsIncludingTrash().none { it.parentListId == listId }) {
            "Verschiebe oder lösche zuerst die Unterlisten."
        }
        val taskUids = store.getTasksIncludingTrash().filter { it.listId == listId }.map { it.uid }
        api.deleteList(list)
        store.markListDeleted(listId, Instant.now())
        taskUids.forEach { reminderScheduler?.cancel(it) }
        runSync()
    }

    suspend fun restoreDeletedList(listId: String): TaskList {
        val list = store.getListIncludingTrash(listId)
            ?: error("Die gelöschte Liste ist nicht mehr verfügbar.")
        if (list.deletedAt == null) return list
        val href = api.createList(
            list.name,
            list.color,
            ListMetadata(listId = list.listId, parentListId = list.parentListId),
        )
        val restored = list.copy(href = href, deletedAt = null)
        store.restoreList(restored)
        runSync()
        return restored
    }

    private suspend fun update(listId: String, transform: suspend (TaskList) -> Pair<TaskList, ListChanges>) {
        val current = writableList(listId)
        val (changed, fields) = transform(current)
        if (changed == current) return
        store.upsertLists(listOf(changed))
        try {
            api.updateList(
                current,
                name = fields.name,
                color = fields.color,
                order = fields.order,
                metadata = fields.metadata,
            )
        } catch (failure: Throwable) {
            store.upsertLists(listOf(current))
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            throw failure
        }
        runSync()
    }

    private suspend fun writableList(listId: String): TaskList {
        val list = store.getList(listId) ?: error("Die Liste wurde nicht gefunden.")
        require(!list.readOnly) { "Diese Liste ist schreibgeschützt." }
        return list
    }

    private suspend fun validate(lists: List<TaskList>) {
        val errors = ListTreeValidator.validate(lists)
        require(errors.isEmpty()) {
            errors.firstOrNull { it.code == de.todonc.domain.validation.ValidationErrorCode.LIST_CYCLE }?.let {
                "Verschieben würde einen Zyklus im Listenbaum erzeugen."
            } ?: errors.firstOrNull { it.code == de.todonc.domain.validation.ValidationErrorCode.TREE_TOO_DEEP }?.let {
                "Listen dürfen höchstens ${ListTreeValidator.MAX_DEPTH} Ebenen tief sein."
            } ?: "Der Listenbaum ist ungültig."
        }
    }

    private suspend fun runSync() {
        try {
            sync()
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (_: Exception) {
            // The calendar operation succeeded; keep the local state and let the next sync retry discovery.
        }
    }

    private companion object {
        val COLOR = Regex("#[0-9A-Fa-f]{6}")
    }
}
