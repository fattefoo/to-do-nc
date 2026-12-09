package de.todonc.data.share

import de.todonc.data.caldav.DavException
import de.todonc.data.caldav.Principal
import de.todonc.data.local.dao.ShareDao
import de.todonc.data.local.dao.TaskListDao
import de.todonc.data.local.entity.ShareEntity
import de.todonc.data.local.toDomain
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.CancellationException

interface SharingCalendarApi {
    suspend fun listShares(list: TaskList): List<Share>
    suspend fun shareList(list: TaskList, principalHref: String, readOnly: Boolean)
    suspend fun unshareList(list: TaskList, principalHref: String)
}

fun interface PrincipalSearchApi {
    suspend fun searchPrincipals(query: String): List<Principal>
}

class SharingException(message: String, cause: Throwable? = null) : Exception(message, cause)

class SharingRepository(
    private val taskListDao: TaskListDao,
    private val shareDao: ShareDao,
    private val calendarApi: SharingCalendarApi,
    private val principalSearchApi: PrincipalSearchApi,
    private val sync: suspend () -> Unit = {},
) {
    suspend fun loadShares(list: TaskList): List<Share> = withMappedErrors {
        val shares = calendarApi.listShares(list)
        shares.forEach { share ->
            shareDao.insert(
                ShareEntity(
                    listId = share.listId,
                    principalHref = share.principalHref,
                    displayName = share.displayName,
                    readOnly = share.readOnly,
                    accepted = share.accepted,
                ),
            )
        }
        shares
    }

    suspend fun search(query: String): List<Principal> {
        val cleanQuery = query.trim()
        if (cleanQuery.length < MIN_QUERY_LENGTH) return emptyList()
        return withMappedErrors { principalSearchApi.searchPrincipals(cleanQuery) }
    }

    suspend fun share(list: TaskList, principalHref: String, readOnly: Boolean, recursive: Boolean) {
        requireShareable(list)
        val targets = targets(list, recursive)
        var changed = false
        try {
            for (target in targets) {
                if (target.readOnly || target.isMyDay) continue
                withMappedErrors { calendarApi.shareList(target, principalHref, readOnly) }
                shareDao.insert(
                    ShareEntity(
                        listId = target.listId,
                        principalHref = principalHref,
                        displayName = principalHref.trimEnd('/').substringAfterLast('/'),
                        readOnly = readOnly,
                        accepted = false,
                    ),
                )
                changed = true
            }
        } finally {
            if (changed) syncSafely()
        }
    }

    suspend fun unshare(list: TaskList, principalHref: String, recursive: Boolean) {
        requireShareable(list)
        val targets = targets(list, recursive)
        var changed = false
        try {
            for (target in targets) {
                if (target.readOnly || target.isMyDay) continue
                withMappedErrors { calendarApi.unshareList(target, principalHref) }
                shareDao.deleteForPrincipal(target.listId, principalHref)
                changed = true
            }
        } finally {
            if (changed) syncSafely()
        }
    }

    suspend fun leave(list: TaskList, loginName: String) {
        val principal = "principal:principals/users/${loginName.trim().trim('/')}"
        withMappedErrors { calendarApi.unshareList(list, principal) }
        shareDao.deleteForPrincipal(list.listId, principal)
        syncSafely()
    }

    private suspend fun targets(list: TaskList, recursive: Boolean): List<TaskList> {
        if (!recursive) return listOf(list)
        val allLists = taskListDao.getAll().map { it.toDomain() }
        val includedIds = mutableSetOf(list.listId)
        var added: Boolean
        do {
            added = allLists
                .filter { it.parentListId in includedIds }
                .map(TaskList::listId)
                .any(includedIds::add)
        } while (added)
        val byId = allLists.associateBy(TaskList::listId) + (list.listId to list)
        return includedIds.mapNotNull(byId::get)
    }

    private fun requireShareable(list: TaskList) {
        require(!list.isMyDay) { "My Day kann nicht geteilt werden." }
        require(!list.readOnly) { "Nur der Eigentümer darf teilen." }
    }

    private suspend fun syncSafely() {
        try {
            sync()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Share state is already committed remotely; the next scheduled sync will refresh discovery.
        }
    }

    private suspend fun <T> withMappedErrors(action: suspend () -> T): T = try {
        action()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: DavException) {
        val message = when (failure.status) {
            403 -> "Nur der Eigentümer darf teilen."
            404 -> "Benutzer nicht gefunden."
            429 -> "Nextcloud begrenzt gerade Freigaben."
            else -> "Freigabe fehlgeschlagen (DAV ${failure.status})."
        }
        throw SharingException(message, failure)
    }

    private companion object {
        const val MIN_QUERY_LENGTH = 2
    }
}
