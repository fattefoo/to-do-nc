package de.todonc.data.caldav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DavXmlTest {
    @Test
    fun parsesPrincipalCalendarPropertiesAndStatuses() {
        val result = DavXml.parseMultistatus("""
            <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:oc="http://owncloud.org/ns" xmlns:nc="http://nextcloud.org/ns">
              <d:response><d:href>/remote.php/dav/principals/users/test/</d:href>
                <d:propstat><d:prop><d:current-user-principal><d:href>/principals/users/test</d:href></d:current-user-principal></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
              </d:response>
              <d:response><d:href>/calendars/test/einkauf/</d:href>
                <d:propstat><d:prop><d:displayname>Einkauf</d:displayname><c:calendar-description>{"app":"to-do-nc"}</c:calendar-description></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
                <d:propstat><d:prop><oc:read-only/></d:prop><d:status>HTTP/1.1 404 Not Found</d:status></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent())

        assertEquals(2, result.responses.size)
        assertEquals(207, result.responses[0].status)
        assertEquals("/principals/users/test", result.responses[0].properties["current-user-principal"])
        assertEquals("Einkauf", result.responses[1].properties["displayname"])
        assertEquals(200, result.responses[1].propertyStatuses["calendar-description"])
        assertEquals(404, result.responses[1].propertyStatuses["read-only"])
    }

    @Test
    fun parsesSyncDeltaAndDeletedResponse() {
        val xml = """
            <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
              <d:response><d:href>/calendars/u/list/task.ics</d:href><d:propstat><d:prop><d:getetag>"abc"</d:getetag><c:calendar-data>BEGIN:VCALENDAR&#10;END:VCALENDAR</c:calendar-data></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
              <d:response><d:href>/calendars/u/list/deleted.ics</d:href><d:status>HTTP/1.1 404 Not Found</d:status></d:response>
            </d:multistatus>
        """.trimIndent()
        val responses = DavXml.parseMultistatus(xml).responses
        assertEquals("\"abc\"", responses[0].properties["getetag"])
        assertTrue(responses[0].calendarData!!.contains("BEGIN:VCALENDAR"))
        assertEquals(404, responses[1].status)
        assertTrue(responses[1].properties.isEmpty())
    }

    @Test
    fun buildersIncludeExpectedElementsAndEscapeAllXmlSpecialCharacters() {
        assertTrue(DavXml.principal().contains("current-user-principal"))
        assertTrue(DavXml.calendarHome().contains("calendar-home-set"))
        assertTrue(DavXml.calendarList().contains("calendar-order"))
        assertTrue(DavXml.calendarList().contains("current-user-privilege-set"))
        assertTrue(DavXml.calendarQueryVtodo().contains("name=\"VTODO\""))
        assertTrue(DavXml.syncCollection("t<&>\"'").contains("t&lt;&amp;&gt;&quot;&apos;"))
        val mkcalendar = DavXml.mkcalendar("A & B", "#fff", "desc <ok>")
        assertTrue(mkcalendar.contains("A &amp; B"))
        assertTrue(mkcalendar.contains("desc &lt;ok&gt;"))
        val patch = DavXml.proppatch(name = "A'B", color = "#123", order = 3, description = "x")
        assertTrue(patch.contains("A&apos;B"))
        assertTrue(patch.contains("<i:calendar-order>3</i:calendar-order>"))
        assertTrue(DavXml.shareSet("principal:test", readOnly = false).contains("<oc:read-write/>"))
        assertTrue(!DavXml.shareSet("principal:test", readOnly = true).contains("read-write"))
        assertTrue(DavXml.shareRemove("principal:test").contains("<oc:remove>"))
        assertTrue(DavXml.principalSearch("A & B").contains("<d:match>A &amp; B</d:match>"))
    }

    @Test
    fun parsesCalendarTypesPrivilegesAndStructuredShareInvites() {
        val response = DavXml.parseMultistatus("""
            <d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:oc="http://owncloud.org/ns">
              <d:response><d:href>/calendars/u/list/</d:href>
                <d:propstat><d:prop>
                  <d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
                  <c:supported-calendar-component-set><c:comp name="VTODO"/></c:supported-calendar-component-set>
                  <d:current-user-privilege-set><d:privilege><d:read/><d:write/></d:privilege></d:current-user-privilege-set>
                  <oc:invite><oc:user><d:href>/remote.php/dav/principals/users/test-b/</d:href>
                    <oc:common-name>Test B</oc:common-name><oc:invite-accepted/><oc:access><oc:read-write/></oc:access>
                  </oc:user></oc:invite>
                </d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat>
              </d:response>
            </d:multistatus>
        """.trimIndent()).responses.single()

        assertEquals(setOf("collection", "calendar"), response.resourceTypes)
        assertEquals(setOf("VTODO"), response.calendarComponents)
        assertTrue("write" in response.privileges)
        assertEquals(
            ShareInfo("/remote.php/dav/principals/users/test-b/", "Test B", readOnly = false, accepted = true),
            response.shares.single(),
        )
    }

    @Test(expected = Exception::class)
    fun rejectsDoctypeAndExternalEntityPayloads() {
        DavXml.parseMultistatus("""
            <!DOCTYPE d:multistatus [<!ENTITY x SYSTEM "file:///etc/passwd">]>
            <d:multistatus xmlns:d="DAV:"><d:response><d:href>&x;</d:href></d:response></d:multistatus>
        """.trimIndent())
    }
}
