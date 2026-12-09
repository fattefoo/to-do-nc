package de.todonc.data.caldav.auth

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginFlowClientTest {
    private val server = MockWebServer()
    private val client = LoginFlowClient(OkHttpClient())

    @After fun shutdown() = server.shutdown()

    @Test
    fun startParsesFlowAndPostsJsonWithAcceptHeader() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {"poll":{"token":"poll-secret","endpoint":"${server.url("login/v2/poll")}"},"login":"${server.url("login/v2/flow/abc")}"}
        """.trimIndent()))
        val flow = client.start(server.url("/"))
        val request = server.takeRequest()
        assertEquals("/index.php/login/v2", request.path)
        assertEquals("POST", request.method)
        assertEquals("application/json", request.getHeader("Accept"))
        assertEquals("poll-secret", flow.pollToken)
    }

    @Test
    fun pollMapsPendingExpiredAndSuccess(): Unit = runBlocking {
        val flow = LoginFlow("${server.url("flow")}", "t&k", "${server.url("poll")}")
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(client.poll(flow) is LoginPollResult.Pending)
        val pendingRequest = server.takeRequest()
        assertEquals("token=t%26k", pendingRequest.body.readUtf8())
        server.enqueue(MockResponse().setResponseCode(403))
        assertTrue(client.poll(flow) is LoginPollResult.Expired)
        server.takeRequest()
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {"server":"${server.url("/").toString().trimEnd('/')}","loginName":"user@example.test","appPassword":"app-secret"}
        """.trimIndent()))
        val success = client.poll(flow) as LoginPollResult.Success
        assertEquals("user@example.test", success.credentials.loginName)
        assertEquals("app-secret", success.credentials.appPassword)
        server.takeRequest()
        Unit
    }

    @Test
    fun startRetriesTransientServerErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {"poll":{"token":"poll-secret","endpoint":"${server.url("login/v2/poll")}"},"login":"${server.url("login/v2/flow/abc")}"}
        """.trimIndent()))
        val flow = client.start(server.url("/"))
        assertEquals("poll-secret", flow.pollToken)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rejectsLoginUrlsOnAnotherOrigin() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""
            {"poll":{"token":"t","endpoint":"${server.url("poll")}"},"login":"https://example.org/login"}
        """.trimIndent()))
        assertTrue(runCatching { runBlocking { client.start(server.url("/")) } }.isFailure)
    }
}
