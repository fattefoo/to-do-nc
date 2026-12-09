package de.todonc.data.caldav.auth

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileApiTest {
    private val server = MockWebServer()
    private val api = ProfileApi(OkHttpClient())

    @After fun shutdown() = server.shutdown()

    @Test
    fun fetchesFullProfileNameWithRequiredOcsHeadersAndBasicAuth() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody(
            """{"ocs":{"meta":{"status":"ok"},"data":{"displayname":"Alex Example"}}}""",
        ))

        val name = api.fetchDisplayName(
            AccountCredentials(server.url("/").toString().trimEnd('/'), "alex", "test-password"),
        )

        assertEquals("Alex Example", name)
        val request = server.takeRequest()
        assertEquals("/ocs/v2.php/cloud/user?format=json", request.path)
        assertEquals("GET", request.method)
        assertEquals("true", request.getHeader("OCS-APIRequest"))
        assertEquals("application/json", request.getHeader("Accept"))
        assertEquals("Basic YWxleDp0ZXN0LXBhc3N3b3Jk", request.getHeader("Authorization"))
    }

    @Test
    fun malformedEmptyAndFailedResponsesReturnNull() = runBlocking {
        assertNull(ProfileApi.parseDisplayName("not json"))
        assertNull(ProfileApi.parseDisplayName("""{"ocs":{"data":{"displayname":"  "}}}"""))

        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(api.fetchDisplayName(AccountCredentials(server.url("/").toString(), "alex", "pw")))
        assertTrue(server.takeRequest().path!!.startsWith("/ocs/v2.php/cloud/user"))
    }
}
