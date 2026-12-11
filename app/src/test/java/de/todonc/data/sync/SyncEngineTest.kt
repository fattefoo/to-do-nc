package de.todonc.data.sync

import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.DavException
import de.todonc.data.ical.VTodoCodec
import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class SyncEngineTest {
    private val server = MockWebServer()
    private val store = InMemorySyncStore()
    private val client by lazy {
        DavClient(OkHttpClient(), server.url("/") , { AccountCredentials(server.url("/").toString(), "user", "secret") })
    }
    private val engine by lazy { SyncEngine(client, CalDavDiscovery(client), store) }
    private val list = TaskList(LIST_ID, "/calendars/user/tasks/", "Tasks", "#3366FF", 0)

    @After fun shutdown() = server.shutdown()

    @Test
    fun initialAndIncrementalPullUseLocalTokenAndApplyTombstones() = runBlocking {
        enqueueDiscovery("server-token-1")
        server.enqueue(multistatus("""
            <d:response><d:href>/calendars/user/tasks/one.ics</d:href><d:propstat><d:prop>
              <d:getetag>\"one-1\"</d:getetag><c:calendar-data>${xml(VTodoCodec.render(Task("one", LIST_ID, "First")))}</c:calendar-data>
            </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """))
        server.enqueue(multistatus("""
            <d:response><d:href>/calendars/user/tasks/</d:href><d:propstat><d:prop>
              <d:sync-token>token-1</d:sync-token><cs:getctag>ctag-1</cs:getctag>
            </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """))

        val initial = engine.pull()
        assertEquals(1, initial.pulled)
        assertEquals("/calendars/user/tasks/one.ics", store.getTask("one")?.href)
        assertEquals("token-1", store.getList(LIST_ID)?.syncToken)
        repeat(5) { server.takeRequest() }

        enqueueDiscovery("server-token-2")
        server.enqueue(multistatus("""
            <d:response><d:href>/calendars/user/tasks/one.ics</d:href><d:propstat><d:prop><d:getetag>\"one-2\"</d:getetag></d:prop>
              <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
            <d:response><d:href>/calendars/user/tasks/gone.ics</d:href><d:status>HTTP/1.1 404 Not Found</d:status></d:response>
        """, rootToken = "token-2"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(VTodoCodec.render(Task("one", LIST_ID, "Changed"))))

        val incremental = engine.pull()
        assertEquals(1, incremental.pulled)
        assertEquals("Changed", store.getTask("one")?.title)
        assertEquals("token-2", store.getList(LIST_ID)?.syncToken)
        repeat(3) { server.takeRequest() }
        val syncRequest = server.takeRequest()
        assertEquals("REPORT", syncRequest.method)
        assertTrue(syncRequest.body.readUtf8().contains("token-1"))
    }

    @Test
    fun invalidSyncTokenFallsBackToFullPull() = runBlocking {
        store.upsertLists(listOf(list))
        store.setSyncState(LIST_ID, "expired", null)
        store.upsertTask(Task("stale", LIST_ID, "No longer on the server"))
        enqueueDiscovery("ignored-server-token")
        server.enqueue(MockResponse().setResponseCode(507))
        server.enqueue(multistatus("""<d:response><d:href>/calendars/user/tasks/fresh.ics</d:href>
            <d:propstat><d:prop><d:getetag>\"fresh\"</d:getetag><c:calendar-data>${xml(VTodoCodec.render(Task("fresh", LIST_ID, "Fresh")))}</c:calendar-data></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
        server.enqueue(multistatus("""<d:response><d:href>/calendars/user/tasks/</d:href><d:propstat><d:prop><d:sync-token>new-token</d:sync-token></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))

        val summary = engine.pull()
        assertEquals(1, summary.pulled)
        assertEquals("Fresh", store.getTask("fresh")?.title)
        assertNull(store.getTask("stale"))
        assertEquals("new-token", store.getList(LIST_ID)?.syncToken)
        repeat(3) { assertEquals("PROPFIND", server.takeRequest().method) }
        assertEquals("REPORT", server.takeRequest().method)
        assertEquals("REPORT", server.takeRequest().method)
    }

    @Test
    fun missingRemoteListIsMarkedDeletedLocally() = runBlocking {
        val hiddenList = list.copy(listId = HIDDEN_LIST_ID, isMyDay = true)
        store.upsertLists(listOf(list, hiddenList))
        store.setSyncState(LIST_ID, "local-token", "local-ctag")
        store.upsertTask(Task("local-task", HIDDEN_LIST_ID, "Local task"))
        enqueueEmptyDiscovery()

        engine.pull()

        assertTrue(store.getLists().none { it.listId == LIST_ID })
        assertTrue(store.getLists().none { it.listId == HIDDEN_LIST_ID })
        assertNotNull(store.getListsIncludingTrash().singleOrNull { it.listId == LIST_ID }?.deletedAt)
        assertNotNull(store.getListsIncludingTrash().singleOrNull { it.listId == HIDDEN_LIST_ID }?.deletedAt)
        assertNotNull(store.getTasksIncludingTrash().singleOrNull { it.uid == "local-task" }?.deletedAt)
        repeat(3) { server.takeRequest() }
    }

    @Test
    fun pendingLocalListIsPreserved() = runBlocking {
        store.upsertLists(listOf(list.copy(href = "pending://$LIST_ID")))
        enqueueEmptyDiscovery()

        engine.pull()

        assertNotNull(store.getList(LIST_ID))
        assertNull(store.getListIncludingTrash(LIST_ID)?.deletedAt)
    }

    @Test
    fun readOnlyListIsPreserved() = runBlocking {
        store.upsertLists(listOf(list.copy(readOnly = true)))
        enqueueEmptyDiscovery()

        engine.pull()

        assertNotNull(store.getList(LIST_ID))
        assertNull(store.getListIncludingTrash(LIST_ID)?.deletedAt)
    }

    @Test
    fun existingTombstoneIsPreserved() = runBlocking {
        store.upsertLists(listOf(list))
        store.markListDeleted(LIST_ID, Instant.parse("2024-01-01T00:00:00Z"))
        enqueueEmptyDiscovery()

        engine.pull()

        assertEquals(Instant.parse("2024-01-01T00:00:00Z"), store.getListIncludingTrash(LIST_ID)?.deletedAt)
        assertEquals(1, store.getListsIncludingTrash().count { it.listId == LIST_ID })
    }

    @Test
    fun authenticationFailureEscapesSyncEngineForWorkerStatusHandling() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))

        try {
            engine.pull()
            fail("Authentication failure should not be reduced to a partial sync result")
        } catch (failure: DavException) {
            assertEquals(401, failure.status)
        }
    }

    @Test
    fun pushesCreateUpdateAndDeleteWithPreconditions() = runBlocking {
        store.upsertLists(listOf(list))
        val task = Task("push", LIST_ID, "New", href = "/calendars/user/tasks/push.ics")
        store.upsertTask(task)
        store.upsertPendingOp(op(PendingOpType.CREATE, task))
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(etagResponse("\"v1\""))
        val create = engine.push()
        assertEquals(1, create.pushed)
        assertEquals("\"v1\"", store.getTask("push")?.etag)
        server.takeRequest() // create PUT
        server.takeRequest() // ETag PROPFIND

        val current = requireNotNull(store.getTask("push"))
        val changed = current.copy(title = "Updated", dirtyMask = setOf(DirtyField.TITLE))
        store.upsertTask(changed)
        store.upsertPendingOp(op(PendingOpType.UPDATE, changed))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(etagResponse("\"v2\""))
        assertEquals(1, engine.push().pushed)
        val updateRequest = server.takeRequest()
        assertEquals("\"v1\"", updateRequest.getHeader("If-Match"))
        server.takeRequest() // ETag PROPFIND

        val toDelete = requireNotNull(store.getTask("push"))
        store.deleteTask(toDelete.uid)
        store.upsertPendingOp(op(PendingOpType.DELETE, toDelete))
        server.enqueue(MockResponse().setResponseCode(204))
        assertEquals(1, engine.push().pushed)
        val deleteRequest = server.takeRequest()
        assertEquals("DELETE", deleteRequest.method)
        assertEquals("\"v2\"", deleteRequest.getHeader("If-Match"))
        assertNull(store.getTask("push"))
        assertTrue(store.getPendingOps().isEmpty())
    }

    @Test
    fun preconditionConflictKeepsServerValueAndPushesConflictCopy() = runBlocking {
        store.upsertLists(listOf(list))
        val href = "/calendars/user/tasks/conflict.ics"
        val base = Task("conflict", LIST_ID, "Original", href = href, etag = "\"old\"")
        val baseIcs = VTodoCodec.render(base)
        val local = base.copy(title = "Client B", dirtyMask = setOf(DirtyField.TITLE), rawIcs = baseIcs, baseJson = baseIcs)
        store.upsertTask(local)
        store.upsertPendingOp(op(PendingOpType.UPDATE, local))
        val serverTask = base.copy(title = "Client A")
        server.enqueue(MockResponse().setResponseCode(412))
        server.enqueue(MockResponse().setResponseCode(200).setBody(VTodoCodec.render(serverTask)))
        server.enqueue(etagResponse("\"server\""))
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(etagResponse("\"copy\""))

        val summary = engine.push()
        assertEquals(1, summary.conflicts)
        assertEquals(0, summary.failures)
        assertEquals("Client A", store.getTask("conflict")?.title)
        val copy = store.getTasks().single { it.uid != "conflict" }
        assertEquals("Client B (Konflikt)", copy.title)
        assertNotNull(copy.href)
        assertTrue(store.getPendingOps().isEmpty())
    }

    private fun enqueueDiscovery(serverToken: String) {
        server.enqueue(multistatus("""<d:response><d:href>/remote.php/dav/</d:href><d:propstat><d:prop>
            <d:current-user-principal><d:href>/principals/users/user/</d:href></d:current-user-principal></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
        server.enqueue(multistatus("""<d:response><d:href>/principals/users/user/</d:href><d:propstat><d:prop>
            <c:calendar-home-set><d:href>/calendars/user/</d:href></c:calendar-home-set></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
        server.enqueue(multistatus("""<d:response><d:href>/calendars/user/tasks/</d:href><d:propstat><d:prop>
            <d:displayname>Tasks</d:displayname><d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
            <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
            <c:calendar-description>{&quot;app&quot;:&quot;to-do-nc&quot;,&quot;v&quot;:1,&quot;listId&quot;:&quot;$LIST_ID&quot;}</c:calendar-description>
            <d:sync-token>$serverToken</d:sync-token><cs:getctag>ctag</cs:getctag>
            <d:current-user-privilege-set><d:privilege><d:write/></d:privilege><d:privilege><d:write-content/></d:privilege></d:current-user-privilege-set>
            </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
    }

    private fun enqueueEmptyDiscovery() {
        server.enqueue(multistatus("""<d:response><d:href>/remote.php/dav/</d:href><d:propstat><d:prop>
            <d:current-user-principal><d:href>/principals/users/user/</d:href></d:current-user-principal></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
        server.enqueue(multistatus("""<d:response><d:href>/principals/users/user/</d:href><d:propstat><d:prop>
            <c:calendar-home-set><d:href>/calendars/user/</d:href></c:calendar-home-set></d:prop>
            <d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""))
        server.enqueue(multistatus(""))
    }

    private fun multistatus(content: String, rootToken: String? = null): MockResponse {
        val token = rootToken?.let { "<d:sync-token>$it</d:sync-token>" }.orEmpty()
        return MockResponse().setResponseCode(207).setBody(
            "<d:multistatus xmlns:d=\"DAV:\" xmlns:c=\"urn:ietf:params:xml:ns:caldav\" " +
                "xmlns:cs=\"http://calendarserver.org/ns/\">$content$token</d:multistatus>",
        )
    }

    private fun etagResponse(value: String) = multistatus("""<d:response><d:href>/calendars/user/tasks/push.ics</d:href>
        <d:propstat><d:prop><d:getetag>$value</d:getetag></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>""")

    private fun op(type: PendingOpType, task: Task) = PendingOp(
        id = "${type.name}-${task.uid}-${Instant.now().toEpochMilli()}", type = type, listId = LIST_ID,
        taskUid = task.uid, payload = PendingTaskPayloadCodec.encode(task, VTodoCodec.render(task)), createdAt = Instant.now(),
    )

    private fun xml(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private companion object {
        const val LIST_ID = "22222222-2222-4222-8222-222222222222"
        const val HIDDEN_LIST_ID = "33333333-3333-4333-8333-333333333333"
    }
}
