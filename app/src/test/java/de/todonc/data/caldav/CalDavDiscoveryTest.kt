package de.todonc.data.caldav

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalDavDiscoveryTest {
    private val server = MockWebServer()

    @After fun shutdown() = server.shutdown()

    @Test
    fun discoversPrincipalHomeAndOnlyTodoCalendarsWithDefaultsAndSharingProperties() = runBlocking {
        server.enqueue(xml("""
            <d:multistatus xmlns:d="DAV:"><d:response><d:href>/remote.php/dav/</d:href>
              <d:propstat><d:prop><d:current-user-principal><d:href>/principals/users/a/</d:href></d:current-user-principal></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
            </d:response></d:multistatus>
        """))
        server.enqueue(xml("""
            <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav"><d:response><d:href>/principals/users/a/</d:href>
              <d:propstat><d:prop><c:calendar-home-set><d:href>/remote.php/dav/calendars/a/</d:href></c:calendar-home-set></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
            </d:response></d:multistatus>
        """))
        server.enqueue(xml("""
            <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:i="http://apple.com/ns/ical/" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
              <d:response><d:href>/remote.php/dav/calendars/a/list/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                <oc:owner-principal><d:href>/principals/users/a/</d:href></oc:owner-principal>
                <d:current-user-privilege-set><d:privilege><d:read/><d:write/></d:privilege></d:current-user-privilege-set>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/a/owner-shares/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>Owner shares</d:displayname>
                <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                <oc:owner-principal><d:href>/principals/users/a/</d:href></oc:owner-principal>
                <oc:invite>
                  <oc:user><d:href>/principals/users/b/</d:href><oc:common-name>User B</oc:common-name></oc:user>
                  <oc:user><d:href>/principals/users/c/</d:href><oc:common-name>User C</oc:common-name></oc:user>
                </oc:invite>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/a/writable-shared/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>Writable shared</d:displayname>
                <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                <oc:owner-principal><d:href>/principals/users/owner/</d:href></oc:owner-principal>
                <oc:read-only/><d:current-user-privilege-set><d:privilege><d:read/><d:write/><d:write-content/></d:privilege></d:current-user-privilege-set>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/a/shared/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>Shared</d:displayname>
                <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                <c:calendar-description>{&quot;app&quot;:&quot;to-do-nc&quot;,&quot;v&quot;:1,&quot;listId&quot;:&quot;123e4567-e89b-12d3-a456-426614174000&quot;}</c:calendar-description>
                <oc:owner-principal><d:href>/principals/users/owner/</d:href></oc:owner-principal><nc:owner-displayname>Owner</nc:owner-displayname>
                <i:calendar-color>#abcdef</i:calendar-color><i:calendar-order>7</i:calendar-order><d:sync-token>token-1</d:sync-token>
                <oc:read-only/><d:current-user-privilege-set><d:privilege><d:read/></d:privilege></d:current-user-privilege-set>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/a/my-day/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><d:displayname>My Day</d:displayname>
                <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                <c:calendar-description>{&quot;app&quot;:&quot;to-do-nc-myday&quot;,&quot;v&quot;:1,&quot;listId&quot;:&quot;987e6543-e21b-12d3-a456-426614174000&quot;}</c:calendar-description>
                <d:current-user-privilege-set><d:privilege><d:read/><d:write/></d:privilege></d:current-user-privilege-set>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/remote.php/dav/calendars/a/events/</d:href><d:propstat><d:prop>
                <d:resourcetype><d:collection/><c:calendar/></d:resourcetype><c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set>
              </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
            </d:multistatus>
        """))

        val discovery = CalDavDiscovery(client())
        val principal = discovery.principal()
        val home = discovery.calendarHome(principal)
        val calendars = discovery.listCalendars(home)

        assertEquals("/principals/users/a/", principal)
        assertEquals("/remote.php/dav/calendars/a/", home)
        assertEquals(5, calendars.size)
        val own = calendars.first { it.name == "list" }
        assertEquals("#3366FF", own.color)
        assertEquals(0, own.order)
        assertFalse(own.shared)
        assertEquals(1, own.memberCount)
        assertFalse(own.readOnly)
        val ownShared = calendars.single { it.name == "Owner shares" }
        assertTrue(ownShared.shared)
        assertEquals(3, ownShared.memberCount)
        val writableShared = calendars.single { it.name == "Writable shared" }
        assertTrue(writableShared.shared)
        assertEquals(2, writableShared.memberCount)
        assertEquals("owner", writableShared.ownerName)
        assertFalse(writableShared.readOnly)
        val shared = calendars.single { it.name == "Shared" }
        assertEquals("123e4567-e89b-12d3-a456-426614174000", shared.listId)
        assertEquals("#abcdef", shared.color)
        assertEquals(7, shared.order)
        assertEquals("/principals/users/owner/", shared.ownerPrincipal)
        assertEquals("Owner", shared.ownerName)
        assertTrue(shared.shared)
        assertEquals(2, shared.memberCount)
        assertTrue(shared.readOnly)
        assertEquals("token-1", shared.syncToken)
        val myDay = calendars.single { it.isMyDay }
        assertEquals("987e6543-e21b-12d3-a456-426614174000", myDay.listId)
        assertEquals("0", server.takeRequest().getHeader("Depth"))
        assertEquals("0", server.takeRequest().getHeader("Depth"))
        assertEquals("1", server.takeRequest().getHeader("Depth"))
    }

    @Test
    fun principalSearchUsesTheExactUsersPrincipalsEndpointAndDepthZero() = runBlocking {
        server.enqueue(xml("""
            <d:multistatus xmlns:d="DAV:"><d:response><d:href>/remote.php/dav/principals/users/test-a/</d:href>
              <d:propstat><d:prop><d:displayname>Test A</d:displayname></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
            </d:response></d:multistatus>
        """))
        val found = CalDavDiscovery(client()).searchPrincipals("Test & A")
        val request = server.takeRequest()
        assertEquals("/remote.php/dav/principals/users/", request.requestUrl!!.encodedPath)
        assertEquals("0", request.getHeader("Depth"))
        assertTrue(request.body.readUtf8().contains("Test &amp; A"))
        assertEquals(listOf(Principal("/remote.php/dav/principals/users/test-a/", "Test A")), found)
    }

    private fun xml(body: String) = MockResponse().setResponseCode(207).setBody(body)

    private fun client() = DavClient(
        OkHttpClient(), server.url("/"), { AccountCredentials(server.url("/").toString(), "user", "secret") },
    )
}
