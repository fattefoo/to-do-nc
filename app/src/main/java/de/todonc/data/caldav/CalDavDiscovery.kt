package de.todonc.data.caldav

import de.todonc.domain.model.TaskList

data class Principal(val href: String, val displayName: String)

class CalDavDiscovery(private val client: DavClient) {
    suspend fun principal(davRoot: String = "/remote.php/dav/"): String {
        val response = client.propfind(davRoot, "0", DavXml.principal()).responses
            .firstOrNull { it.properties.containsKey("current-user-principal") }
        return response?.properties?.get("current-user-principal")?.takeIf(String::isNotBlank)
            ?: error("DAV principal was not returned")
    }

    suspend fun calendarHome(principalHref: String): String {
        val response = client.propfind(principalHref, "0", DavXml.calendarHome()).responses
            .firstOrNull { it.properties.containsKey("calendar-home-set") }
        return response?.properties?.get("calendar-home-set")?.takeIf(String::isNotBlank)
            ?: error("DAV calendar home was not returned")
    }

    suspend fun listCalendars(homeHref: String): List<TaskList> {
        val currentUser = homeHref.trimEnd('/').substringAfterLast('/')
        return client.propfind(homeHref, "1", DavXml.calendarList())
            .responses
            .asSequence()
            .filter { response ->
                "collection" in response.resourceTypes && "calendar" in response.resourceTypes &&
                    "VTODO" in response.calendarComponents
            }
            .map { response ->
                val metadata = ListMetadataCodec.decode(response.properties["calendar-description"], response.href)
                val name = response.properties["displayname"]?.takeIf(String::isNotBlank)
                    ?: response.href.trimEnd('/').substringAfterLast('/')
                val ownerPrincipal = response.properties["owner-principal"]?.takeIf(String::isNotBlank)
                val ownerUser = ownerPrincipal?.trimEnd('/')?.substringAfterLast('/')
                val ownerIsCurrent = ownerUser == currentUser
                val shared = response.shares.isNotEmpty() || (ownerPrincipal != null && !ownerIsCurrent)
                val memberCount = when {
                    response.shares.isNotEmpty() -> response.shares.size + 1
                    ownerPrincipal != null && !ownerIsCurrent -> 2
                    else -> 1
                }
                TaskList(
                    listId = metadata.listId,
                    href = response.href,
                    name = name,
                    color = response.properties["calendar-color"]?.takeIf(String::isNotBlank) ?: DEFAULT_COLOR,
                    order = response.properties["calendar-order"]?.toIntOrNull() ?: 0,
                    parentListId = metadata.parentListId,
                    ownerPrincipal = ownerPrincipal,
                    ownerName = response.properties["owner-displayname"]?.takeIf(String::isNotBlank) ?: ownerUser,
                    readOnly = response.properties["read-only"]?.trim() == "1" ||
                        ("write" !in response.privileges && "write-content" !in response.privileges),
                    shared = shared,
                    ctag = response.properties["getctag"]?.takeIf(String::isNotBlank),
                    syncToken = response.properties["sync-token"]?.takeIf(String::isNotBlank),
                    isMyDay = metadata.app == "to-do-nc-myday",
                    memberCount = memberCount,
                )
            }
            .toList()
    }

    suspend fun searchPrincipals(query: String): List<Principal> = client
        .report("/remote.php/dav/principals/users/", "0", DavXml.principalSearch(query))
        .responses
        .asSequence()
        .filter { it.href.contains("/principals/users/") }
        .mapNotNull { response ->
            val displayName = response.properties["displayname"]?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            Principal(response.href, displayName)
        }
        .toList()

    private companion object {
        const val DEFAULT_COLOR = "#3366FF"
    }
}
