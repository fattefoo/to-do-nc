package de.todonc.data.caldav.auth

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class LoginFlow(val loginUrl: String, val pollToken: String, val pollEndpoint: String)

sealed interface LoginPollResult {
    data object Pending : LoginPollResult
    data object Expired : LoginPollResult
    data class Success(val credentials: AccountCredentials) : LoginPollResult
}

class LoginFlowClient(http: OkHttpClient) {
    private val http = http.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    suspend fun start(baseUrl: HttpUrl): LoginFlow {
        requireSecureOrLoopback(baseUrl)
        var lastFailure: java.io.IOException? = null
        repeat(START_RETRIES) { attempt ->
            try {
                return startOnce(baseUrl)
            } catch (failure: java.io.IOException) {
                lastFailure = failure
                if (attempt < START_RETRIES - 1) delay(START_RETRY_DELAY_MILLIS * (attempt + 1L))
            }
        }
        throw lastFailure ?: IOException("Login Flow start failed")
    }

    private suspend fun startOnce(baseUrl: HttpUrl): LoginFlow {
        val endpoint = baseUrl.newBuilder().addPathSegments("index.php/login/v2").build()
        val response = execute(http.newCall(
            Request.Builder().url(endpoint).header("Accept", "application/json")
                .post("{}".toRequestBody(JSON)).build(),
        ))
        response.use {
            if (it.code != 200) {
                if (it.code == 429 || it.code >= 500) {
                    throw IOException("Login Flow start failed with HTTP ${it.code}")
                }
                require(false) { "Login Flow start failed with HTTP ${it.code}" }
            }
            val json = Json.parseToJsonElement(it.body.string()).jsonObject
            val poll = json.getValue("poll").jsonObject
            val flow = LoginFlow(
                loginUrl = json.getValue("login").jsonPrimitive.content,
                pollToken = poll.getValue("token").jsonPrimitive.content,
                pollEndpoint = poll.getValue("endpoint").jsonPrimitive.content,
            )
            requireSameOrigin(baseUrl, flow.loginUrl)
            requireSameOrigin(baseUrl, flow.pollEndpoint)
            requireSecureOrLoopback(flow.pollEndpoint.toHttpUrl())
            return flow
        }
    }

    suspend fun poll(flow: LoginFlow): LoginPollResult {
        val endpoint = flow.pollEndpoint.toHttpUrl()
        requireSecureOrLoopback(endpoint)
        requireSameOrigin(endpoint, flow.loginUrl)
        val response = execute(http.newCall(
            Request.Builder().url(endpoint).header("Accept", "application/json")
                .post(FormBody.Builder().add("token", flow.pollToken).build()).build(),
        ))
        response.use {
            return when (it.code) {
                404 -> LoginPollResult.Pending
                403 -> LoginPollResult.Expired
                200 -> {
                    val json = Json.parseToJsonElement(it.body.string()).jsonObject
                    val server = json.getValue("server").jsonPrimitive.content
                    val parsedServer = server.toHttpUrl()
                    requireSameOrigin(endpoint, server)
                    LoginPollResult.Success(
                        AccountCredentials(
                            serverUrl = parsedServer.toString().trimEnd('/'),
                            loginName = json.getValue("loginName").jsonPrimitive.content,
                            appPassword = json.getValue("appPassword").jsonPrimitive.content,
                        ),
                    )
                }
                else -> throw IOException("Login Flow poll failed with HTTP ${it.code}")
            }
        }
    }

    private fun requireSameOrigin(base: HttpUrl, value: String) {
        val target = value.toHttpUrl()
        require(target.scheme == base.scheme && target.host.equals(base.host, true) && target.port == base.port) {
            "Login Flow URL must use the server origin"
        }
    }

    private fun requireSecureOrLoopback(url: HttpUrl) {
        require(url.isHttps || url.host.equals("localhost", true) || url.host == "127.0.0.1" || url.host == "::1") {
            "Login Flow requires HTTPS except for loopback tests"
        }
    }

    private suspend fun execute(call: Call): Response = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: java.io.IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (continuation.isActive) continuation.resume(response) else response.close()
            }
        })
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        const val START_RETRIES = 3
        const val START_RETRY_DELAY_MILLIS = 1_500L
    }
}
