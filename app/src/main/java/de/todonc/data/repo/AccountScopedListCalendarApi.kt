package de.todonc.data.repo

import de.todonc.data.caldav.CalDavCalendarApi
import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.TaskList
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl

/** CalDAV list operations bound to one stored profile, never to the active session. */
class AccountScopedListCalendarApi(
    httpClient: OkHttpClient,
    private val credentials: AccountCredentials,
) : ListCalendarApi {
    private val client = DavClient(httpClient, credentials.serverUrl.toHttpUrl()) { credentials }
    private val discovery = CalDavDiscovery(client)
    private val calendars = CalDavCalendarApi(client)

    init {
        require(!credentials.isLocal) { "Local profiles use LocalCalendarApi." }
    }

    override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
        val home = discovery.calendarHome(discovery.principal())
        return calendars.createList(home, name, color, metadata)
    }

    override suspend fun updateList(
        list: TaskList,
        name: String?,
        color: String?,
        order: Int?,
        metadata: ListMetadata?,
    ) = calendars.updateList(list, name, color, order, metadata)

    override suspend fun deleteList(list: TaskList) = calendars.deleteList(list)
}
