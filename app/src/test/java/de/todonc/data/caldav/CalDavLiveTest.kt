package de.todonc.data.caldav

import de.todonc.data.ical.VTodoCodec
import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.Task
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID

class CalDavLiveTest {
    @Test
    fun createsSharesUsesAndCleansTemporaryParentAndChildLists() = runBlocking {
        assumeTrue("Live CalDAV test is disabled", System.getenv("NC_LIVE") == "1")
        val env = readTestEnvironment()
        val clientA = liveClient(env, "NC_TEST_USER", "NC_TEST_PASS")
        val clientB = liveClient(env, "NC_TEST_SHAREE_USER", "NC_TEST_SHAREE_PASS")
        val discoveryA = CalDavDiscovery(clientA)
        val discoveryB = CalDavDiscovery(clientB)
        val apiA = CalDavCalendarApi(clientA)
        var parentList: de.todonc.domain.model.TaskList? = null
        var childList: de.todonc.domain.model.TaskList? = null
        var parentShared = false
        var childShared = false
        var taskHref: String? = null
        var primaryFailure: Throwable? = null
        var stage = "A discovery"

        try {
            val parentMetadata = ListMetadata(listId = PARENT_LIST_ID)
            val childMetadata = ListMetadata(listId = CHILD_LIST_ID, parentListId = PARENT_LIST_ID)
            val homeA = discoveryA.calendarHome(discoveryA.principal())
            val initiallyDiscovered = discoveryA.listCalendars(homeA)
            parentList = initiallyDiscovered.firstOrNull { it.listId == PARENT_LIST_ID }
            childList = initiallyDiscovered.firstOrNull { it.listId == CHILD_LIST_ID }

            if (parentList == null) {
                stage = "creating parent list"
                val href = apiA.createList(homeA, PARENT_NAME, PARENT_COLOR, parentMetadata)
                parentList = de.todonc.domain.model.TaskList(
                    PARENT_LIST_ID, href, PARENT_NAME, PARENT_COLOR, PARENT_ORDER,
                )
            }
            if (childList == null) {
                stage = "creating child list"
                val href = apiA.createList(homeA, CHILD_NAME, CHILD_COLOR, childMetadata)
                childList = de.todonc.domain.model.TaskList(
                    CHILD_LIST_ID, href, CHILD_NAME, CHILD_COLOR, CHILD_ORDER, parentListId = PARENT_LIST_ID,
                )
            }

            stage = "updating parent list"
            apiA.updateList(
                requireNotNull(parentList), name = PARENT_NAME, color = PARENT_COLOR, order = PARENT_ORDER,
                metadata = parentMetadata,
            )
            stage = "updating child list"
            apiA.updateList(
                requireNotNull(childList), name = CHILD_NAME, color = CHILD_COLOR, order = CHILD_ORDER,
                metadata = childMetadata,
            )

            stage = "discovering created lists as owner"
            val discoveredA = discoveryA.listCalendars(homeA)
            val storedParent = discoveredA.firstOrNull { it.listId == PARENT_LIST_ID }
                ?: error("Parent list was not discovered")
            val storedChild = discoveredA.firstOrNull { it.listId == CHILD_LIST_ID }
                ?: error("Child list was not discovered")
            parentList = storedParent
            childList = storedChild
            assertEquals(PARENT_NAME, storedParent.name)
            assertEquals(PARENT_COLOR, storedParent.color)
            assertEquals(PARENT_ORDER, storedParent.order)
            assertEquals(PARENT_LIST_ID, storedParent.listId)
            assertEquals(CHILD_NAME, storedChild.name)
            assertEquals(CHILD_COLOR, storedChild.color)
            assertEquals(CHILD_ORDER, storedChild.order)
            assertEquals(CHILD_LIST_ID, storedChild.listId)
            assertEquals(PARENT_LIST_ID, storedChild.parentListId)

            val shareeUser = env.getValue("NC_TEST_SHAREE_USER")
            stage = "searching for sharee"
            val sharee = discoveryA.searchPrincipals(shareeUser)
                .firstOrNull { it.href.contains("/$shareeUser/") || it.href.endsWith("/$shareeUser") }
                ?: error("Temporary sharee principal was not found")
            stage = "sharing parent list"
            parentShared = true
            apiA.shareList(storedParent, sharee.href, readOnly = false)
            stage = "sharing child list"
            childShared = true
            apiA.shareList(storedChild, sharee.href, readOnly = false)

            stage = "discovering shares as sharee"
            val homeB = discoveryB.calendarHome(discoveryB.principal())
            val discoveredB = discoveryB.listCalendars(homeB)
            val sharedParent = discoveredB.firstOrNull { it.listId == PARENT_LIST_ID }
                ?: error("Sharee did not discover parent list")
            val sharedChild = discoveredB.firstOrNull { it.listId == CHILD_LIST_ID }
                ?: error("Sharee did not discover child list")
            assertTrue(sharedParent.shared)
            assertTrue(sharedChild.shared)
            assertEquals(PARENT_LIST_ID, sharedParent.listId)
            assertEquals(CHILD_LIST_ID, sharedChild.listId)
            assertEquals(PARENT_LIST_ID, sharedChild.parentListId)
            assertFalse(sharedParent.readOnly)
            assertFalse(sharedChild.readOnly)

            val uid = "todonc-e2e-${UUID.randomUUID()}"
            val task = Task(uid = uid, listId = CHILD_LIST_ID, title = "ZZ ToDoNC live task $uid")
            taskHref = "${sharedChild.href.trimEnd('/')}/$uid.ics"
            stage = "creating VTODO as sharee"
            clientB.put(requireNotNull(taskHref), VTodoCodec.render(task), ifNoneMatch = "*")
            stage = "reading VTODO as owner"
            val report = clientA.report(storedChild.href, "1", DavXml.calendarQueryVtodo())
            val found = report.responses.asSequence().mapNotNull { it.calendarData }
                .mapNotNull { VTodoCodec.parse(it, CHILD_LIST_ID).getOrNull()?.task }
                .firstOrNull { it.uid == uid }
            assertNotNull("Owner could not read sharee's VTODO", found)
            assertEquals(task.title, requireNotNull(found).title)
            clientA.delete(requireNotNull(taskHref))
            taskHref = null

            stage = "unsharing parent list"
            apiA.unshareList(storedParent, sharee.href)
            parentShared = false
            stage = "unsharing child list"
            apiA.unshareList(storedChild, sharee.href)
            childShared = false
            val afterUnshare = discoveryB.listCalendars(homeB)
            assertFalse(afterUnshare.any { it.listId == PARENT_LIST_ID || it.listId == CHILD_LIST_ID })
        } catch (failure: Throwable) {
            primaryFailure = failure
            if (failure is DavException) {
                if (failure.status == 429 && stage.startsWith("creating ")) {
                    assumeTrue("Calendar creation rate-limited", false)
                }
                throw IllegalStateException("Live CalDAV request failed at $stage (HTTP ${failure.status})")
            }
            throw failure
        } finally {
            val cleanupFailures = mutableListOf<Throwable>()
            val shareeHref = runCatching {
                val shareeUser = env.getValue("NC_TEST_SHAREE_USER")
                discoveryA.searchPrincipals(shareeUser)
                    .firstOrNull { it.href.contains("/$shareeUser/") || it.href.endsWith("/$shareeUser") }?.href
            }.getOrNull()
            if (parentShared && shareeHref != null) parentList?.let { list ->
                runCatching { apiA.unshareList(list, shareeHref) }.onFailure(cleanupFailures::add)
            }
            if (childShared && shareeHref != null) childList?.let { list ->
                runCatching { apiA.unshareList(list, shareeHref) }.onFailure(cleanupFailures::add)
            }
            taskHref?.let { href -> runCatching { clientA.delete(href) }.onFailure(cleanupFailures::add) }
            if (System.getenv("NC_LIVE_CLEANUP") == "1") {
                childList?.let { list -> runCatching { apiA.deleteList(list) }.onFailure(cleanupFailures::add) }
                parentList?.let { list -> runCatching { apiA.deleteList(list) }.onFailure(cleanupFailures::add) }
            }
            if (cleanupFailures.isNotEmpty() && primaryFailure == null) {
                throw IllegalStateException("Temporary CalDAV E2E resources could not all be cleaned up")
            }
        }
    }

    private companion object {
        const val PARENT_LIST_ID = "11111111-1111-4111-8111-111111111111"
        const val CHILD_LIST_ID = "22222222-2222-4222-8222-222222222222"
        const val PARENT_NAME = "ZZ ToDoNC E2E Parent"
        const val CHILD_NAME = "ZZ ToDoNC E2E Child"
        const val PARENT_COLOR = "#3157D5"
        const val CHILD_COLOR = "#E85D2A"
        const val PARENT_ORDER = 12
        const val CHILD_ORDER = 13
    }

    private fun readTestEnvironment(): Map<String, String> {
        val fromFile = System.getenv("NC_TEST_ENV_FILE")?.let(::File)?.takeIf(File::isFile)?.readLines(StandardCharsets.UTF_8)
            .orEmpty()
            .mapNotNull { line ->
                val entry = line.trim().removePrefix("export ")
                if (entry.isBlank() || entry.startsWith('#')) return@mapNotNull null
                val separator = entry.indexOf('=')
                if (separator <= 0) return@mapNotNull null
                val key = entry.substring(0, separator).trim()
                var value = entry.substring(separator + 1).trim()
                if (value.length >= 2 && value.first() == value.last() && value.first() in "\"'") {
                    value = value.substring(1, value.length - 1)
                }
                key to value
            }.toMap()
        return fromFile + System.getenv().filterKeys { it.startsWith("NC_TEST_") }
    }

    private fun liveClient(env: Map<String, String>, userKey: String, passKey: String): DavClient {
        val baseUrl = env.getValue("NC_TEST_URL").toHttpUrl()
        val credentials = AccountCredentials(
            serverUrl = baseUrl.toString().trimEnd('/'),
            loginName = env.getValue(userKey),
            appPassword = env.getValue(passKey),
        )
        return DavClient(OkHttpClient(), baseUrl, { credentials })
    }
}
