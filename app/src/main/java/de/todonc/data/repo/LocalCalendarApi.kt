package de.todonc.data.repo

import de.todonc.data.caldav.ListMetadata
import de.todonc.data.mday.MyDayCalendarApi
import de.todonc.data.sync.SyncStore
import de.todonc.domain.model.TaskList

/** Local calendar operations use deterministic identifiers and never open a network client. */
class LocalCalendarApi(private val store: SyncStore) : ListCalendarApi, MyDayCalendarApi {
    override suspend fun createList(name: String, color: String, metadata: ListMetadata): String = href(metadata.listId)

    override suspend fun updateList(
        list: TaskList,
        name: String?,
        color: String?,
        order: Int?,
        metadata: ListMetadata?,
    ) = Unit

    override suspend fun deleteList(list: TaskList) = Unit

    override suspend fun discoverCalendars(): List<TaskList> = store.getLists()

    override suspend fun createMyDayCalendar(name: String, color: String, metadata: ListMetadata): String {
        val list = TaskList(
            listId = metadata.listId,
            href = href(metadata.listId),
            name = name,
            color = color,
            order = 0,
            isMyDay = true,
        )
        store.upsertLists(listOf(list))
        return list.href
    }

    private fun href(id: String) = "local://lists/$id"
}
