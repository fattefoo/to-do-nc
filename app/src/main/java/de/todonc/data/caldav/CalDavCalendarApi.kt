package de.todonc.data.caldav

import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import java.net.URI
import java.util.UUID

class CalDavCalendarApi(private val client: DavClient) {
    suspend fun createList(homeHref: String, name: String, color: String?, metadata: ListMetadata): String {
        val href = "${homeHref.trimEnd('/')}/todonc-${UUID.randomUUID().toString().lowercase()}/"
        client.mkcalendar(href, DavXml.mkcalendar(name, color, ListMetadataCodec.encode(metadata)))
        return href
    }

    suspend fun updateList(
        list: TaskList,
        name: String? = null,
        color: String? = null,
        order: Int? = null,
        metadata: ListMetadata? = null,
    ) {
        if (name == null && color == null && order == null && metadata == null) return
        client.proppatch(list.href, DavXml.proppatch(name, color, order, metadata?.let(ListMetadataCodec::encode)))
    }

    suspend fun deleteList(list: TaskList) {
        client.delete(list.href)
    }

    suspend fun shareList(list: TaskList, principalHref: String, readOnly: Boolean) {
        val commonName = principalHref.trimEnd('/').substringAfterLast('/').ifBlank { principalHref }
        client.post(
            list.href,
            DavXml.shareSet(
                principalHref = sharePrincipal(principalHref),
                readOnly = readOnly,
                commonName = commonName,
                summary = "ToDoNC Todo list share",
            ),
        )
    }

    suspend fun unshareList(list: TaskList, principalHref: String) {
        client.post(list.href, DavXml.shareRemove(sharePrincipal(principalHref)))
    }

    suspend fun listShares(list: TaskList): List<Share> {
        val response = client.propfind(list.href, "0", DavXml.calendarList()).responses
            .firstOrNull { it.href.trimEnd('/') == list.href.trimEnd('/') }
            ?: return emptyList()
        return response.shares.map { share ->
            Share(
                listId = list.listId,
                principalHref = share.principalHref,
                displayName = share.displayName,
                readOnly = share.readOnly,
                accepted = share.accepted,
            )
        }
    }

    private fun sharePrincipal(principalHref: String): String {
        if (principalHref.startsWith("principal:")) return principalHref
        val path = runCatching { URI(principalHref).rawPath }.getOrNull() ?: principalHref.substringBefore('?')
        val marker = "/principals/users/"
        val principalIndex = path.indexOf(marker)
        require(principalIndex >= 0) { "Expected a DAV users-principal href" }
        val userId = path.substring(principalIndex + marker.length).trim('/')
        require(userId.isNotBlank()) { "Expected a DAV users-principal href" }
        return "principal:principals/users/$userId"
    }
}
