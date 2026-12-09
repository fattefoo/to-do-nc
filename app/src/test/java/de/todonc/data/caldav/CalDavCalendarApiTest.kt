package de.todonc.data.caldav

import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalDavCalendarApiTest {
    private val server = MockWebServer()

    @After fun shutdown() = server.shutdown()

    @Test
    fun createsUpdatesSharesListsInvitesAndDeletesCalendar() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        server.enqueue(multistatus(""))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(multistatus("""
            <d:response><d:href>/calendars/user/list/</d:href><d:propstat><d:prop>
              <oc:invite><oc:user><d:href>/principals/users/sharee/</d:href><oc:common-name>Sharee</oc:common-name>
                <oc:invite-accepted/><oc:access><oc:read-only/></oc:access></oc:user></oc:invite>
            </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        """))
        server.enqueue(MockResponse().setResponseCode(204))

        val api = CalDavCalendarApi(client())
        val metadata = ListMetadata(listId = "123e4567-e89b-12d3-a456-426614174000")
        val href = api.createList("/calendars/user/", "New & List", "#123456", metadata)
        assertTrue(href.matches(Regex("/calendars/user/todonc-[0-9a-f-]{36}/")))
        val list = TaskList(metadata.listId, "/calendars/user/list/", "List", "#3366FF", 0)
        api.updateList(list, name = "Renamed", color = "#abcdef", order = 5, metadata = metadata)
        api.shareList(list, "/principals/users/sharee/", readOnly = false)
        api.unshareList(list, "/principals/users/sharee/")
        val shares = api.listShares(list)
        api.deleteList(list)

        assertEquals(1, shares.size)
        assertEquals("/principals/users/sharee/", shares.single().principalHref)
        assertEquals("Sharee", shares.single().displayName)
        assertTrue(shares.single().readOnly)
        assertTrue(shares.single().accepted)
        val create = server.takeRequest()
        assertEquals("MKCALENDAR", create.method)
        val createBody = create.body.readUtf8()
        assertTrue(createBody.contains("New &amp; List"))

        val patch = server.takeRequest()
        assertEquals("PROPPATCH", patch.method)
        assertTrue(patch.body.readUtf8().contains("calendar-order"))
        val share = server.takeRequest()
        assertEquals("POST", share.method)
        val shareBody = share.body.readUtf8()
        assertTrue(shareBody.contains("<oc:read-write/>"))
        assertTrue(shareBody.contains("principal:principals/users/sharee"))
        assertEquals("POST", server.takeRequest().method)
        assertEquals("PROPFIND", server.takeRequest().method)
        assertEquals("DELETE", server.takeRequest().method)
    }

    private fun multistatus(content: String) = MockResponse().setResponseCode(207).setBody(
        "<d:multistatus xmlns:d=\"DAV:\" xmlns:oc=\"http://owncloud.org/ns\">$content</d:multistatus>",
    )

    private fun client() = DavClient(
        OkHttpClient(), server.url("/"), { AccountCredentials(server.url("/").toString(), "user", "secret") },
    )
}
