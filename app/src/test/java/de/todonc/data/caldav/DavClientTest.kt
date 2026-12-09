package de.todonc.data.caldav

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DavClientTest {
    private val server = MockWebServer()

    @After fun shutdown() = server.shutdown()

    @Test
    fun propfindSendsDepthAuthorizationAndUserAgentAndParses207() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(207).setBody("""
            <d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/list/</d:href><d:propstat><d:prop><d:displayname>List</d:displayname></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response></d:multistatus>
        """.trimIndent()))
        val client = client()
        val result = client.propfind("/dav/", "1", DavXml.calendarList())
        val request = server.takeRequest()
        assertEquals("PROPFIND", request.method)
        assertEquals("1", request.getHeader("Depth"))
        assertEquals("Basic dXNlcjpwYXNz", request.getHeader("Authorization"))
        assertEquals("ToDoNC/0.1 (Android)", request.getHeader("User-Agent"))
        assertEquals("List", result.responses.single().properties["displayname"])
    }

    @Test
    fun putCarriesConditionalHeadersAndCalendarContentType() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        client().put("tasks/one.ics", "BEGIN:VCALENDAR\nEND:VCALENDAR", ifNoneMatch = "*")
        val request = server.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("*", request.getHeader("If-None-Match"))
        assertEquals("text/calendar; charset=utf-8", request.getHeader("Content-Type"))
        server.enqueue(MockResponse().setResponseCode(204))
        client().put("tasks/one.ics", "updated", ifMatch = "etag")
        assertEquals("etag", server.takeRequest().getHeader("If-Match"))
    }

    @Test
    fun binaryDavRequestsKeepBytesAndUseConfiguredContentType() = runBlocking {
        val data = byteArrayOf(0, 1, -1, 10, 13)
        server.enqueue(MockResponse().setResponseCode(201))
        client().putBytes("/files/binary", data, "application/octet-stream")
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("application/octet-stream", put.getHeader("Content-Type"))
        assertEquals(data.toList(), put.body.readByteArray().toList())

        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(data)))
        assertEquals(data.toList(), client().getBytes("/files/binary").toList())
        assertEquals("GET", server.takeRequest().method)
    }

    @Test
    fun mkcolUsesDavMethod() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(201))
        client().mkcol("/files/folder")
        assertEquals("MKCOL", server.takeRequest().method)
    }

    @Test
    fun nonSuccessBecomesDavExceptionWithBoundedBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("missing"))
        val error = runCatching { client().get("/missing") }.exceptionOrNull() as DavException
        assertEquals(404, error.status)
        assertEquals("missing", error.responseBody)
    }

    @Test
    fun absoluteSameOriginHrefIsAcceptedAndForeignOriginRejectedBeforeRequest() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("calendar"))
        val base = server.url("dav/")
        assertEquals("calendar", client(base).get(base.resolve("dav/file.ics")!!.toString()))
        assertTrue(runCatching { client().get("https://example.com/steal") }.exceptionOrNull() is IllegalArgumentException)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun authIsUtf8AndIfMatchAndIfNoneMatchCannotConflict() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        val foreign = AccountCredentials("${server.url("/")}", "näme", "päss")
        val client = DavClient(OkHttpClient(), server.url("/"), { foreign })
        client.get("/")
        val authorization = server.takeRequest().getHeader("Authorization")!!
        assertEquals("Basic " + java.util.Base64.getEncoder().encodeToString("näme:päss".toByteArray(Charsets.UTF_8)), authorization)
        assertFalse(authorization.contains("päss"))
        assertTrue(runCatching { runBlocking { client.put("/", "x", "a", "*") } }.isFailure)
    }

    private fun client(base: okhttp3.HttpUrl = server.url("/")) = DavClient(
        OkHttpClient(), base, { AccountCredentials(base.toString(), "user", "pass") },
    )
}
