package de.todonc.domain.model

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class TaskList(
    val listId: String,
    val href: String,
    val name: String,
    val color: String,
    val order: Int,
    val parentListId: String? = null,
    val ownerPrincipal: String? = null,
    val ownerName: String? = null,
    val readOnly: Boolean = false,
    val shared: Boolean = false,
    val ctag: String? = null,
    val syncToken: String? = null,
    val lastSyncAt: java.time.Instant? = null,
    val isMyDay: Boolean = false,
    val memberCount: Int = 0,
    val deletedAt: java.time.Instant? = null,
)

/** Local/legacy lists have no remote owner and are treated as owned by the active account. */
fun TaskList.isOwnedBy(loginName: String?): Boolean {
    val principal = ownerPrincipal ?: return true
    val owner = principal.lastPathSegmentOrValue() ?: return false
    val login = loginName?.lastPathSegmentOrValue() ?: return false
    return owner.equals(login, ignoreCase = true)
}

private fun String.lastPathSegmentOrValue(): String? {
    val value = trim()
    val path = runCatching { URI(value).rawPath }.getOrNull()
        ?.takeIf(String::isNotBlank)
        ?: value.substringBefore('?').substringBefore('#')
    return path.trimEnd('/')
        .substringAfterLast('/')
        .takeIf(String::isNotBlank)
        ?.replace("+", "%2B")
        ?.let { runCatching { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }.getOrDefault(it) }
        ?.lowercase(Locale.ROOT)
}
