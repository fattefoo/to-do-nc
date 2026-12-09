package de.todonc.data.caldav

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.Buffer
import okio.IOException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class DavException(val status: Int, val responseBody: String?) : IOException("DAV $status")

class DavClient(
    http: OkHttpClient,
    private val baseUrl: HttpUrl,
    private val credentials: () -> AccountCredentials?,
) {
    private val http = http.newBuilder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    init {
        require(baseUrl.isHttps || baseUrl.isLoopback()) { "DAV must use HTTPS except for loopback tests" }
    }

    suspend fun propfind(href: String, depth: String, body: String): DavMultistatus =
        xmlRequest("PROPFIND", href, body, depth)

    suspend fun report(href: String, depth: String, body: String): DavMultistatus =
        xmlRequest("REPORT", href, body, depth)

    suspend fun get(href: String): String = request("GET", href).toUtf8()

    suspend fun getBytes(href: String): ByteArray = request("GET", href, responseLimit = MAX_ATTACHMENT_BYTES)

    suspend fun putBytes(href: String, bytes: ByteArray, contentType: String) {
        require(bytes.size.toLong() <= MAX_ATTACHMENT_BYTES) { "DAV upload exceeds size limit" }
        request("PUT", href, contentType = contentType, binaryBody = bytes, responseLimit = MAX_ATTACHMENT_BYTES)
    }

    suspend fun mkcol(href: String) {
        request("MKCOL", href)
    }

    suspend fun put(href: String, ics: String, ifMatch: String? = null, ifNoneMatch: String? = null) {
        require(ifMatch == null || ifNoneMatch == null) { "If-Match and If-None-Match cannot both be set" }
        request("PUT", href, ics, "text/calendar; charset=utf-8", ifMatch, ifNoneMatch)
    }

    suspend fun delete(href: String, ifMatch: String? = null) {
        request("DELETE", href, ifMatch = ifMatch)
    }

    suspend fun mkcalendar(href: String, body: String) {
        request("MKCALENDAR", href, body, "application/xml; charset=utf-8")
    }

    suspend fun proppatch(href: String, body: String): DavMultistatus =
        DavXml.parseMultistatus(request("PROPPATCH", href, body, "application/xml; charset=utf-8").toUtf8())

    suspend fun post(href: String, body: String): String =
        request("POST", href, body, "application/xml; charset=utf-8").toUtf8()

    private suspend fun xmlRequest(method: String, href: String, body: String, depth: String): DavMultistatus {
        require(depth == "0" || depth == "1" || depth.equals("infinity", ignoreCase = true)) { "Invalid DAV Depth" }
        return DavXml.parseMultistatus(
            request(method, href, body, "application/xml; charset=utf-8", extraHeaders = mapOf("Depth" to depth)).toUtf8(),
        )
    }

    private suspend fun request(
        method: String,
        href: String,
        body: String? = null,
        contentType: String? = null,
        ifMatch: String? = null,
        ifNoneMatch: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        binaryBody: ByteArray? = null,
        responseLimit: Long = MAX_RESPONSE_BYTES,
    ): ByteArray {
        require(body == null || binaryBody == null) { "Request cannot have both text and binary bodies" }
        val url = resolve(href)
        val mediaType = (contentType ?: "application/octet-stream").toMediaType()
        val requestBody = body?.toRequestBody(mediaType) ?: binaryBody?.toRequestBody(mediaType)
        val builder = Request.Builder().url(url).header("User-Agent", USER_AGENT)
        val account = credentials()
        if (account != null) {
            builder.header("Authorization", Credentials.basic(account.loginName, account.appPassword, StandardCharsets.UTF_8))
        }
        if (body != null || binaryBody != null) builder.header("Content-Type", contentType ?: "application/octet-stream")
        if (ifMatch != null) builder.header("If-Match", ifMatch)
        if (ifNoneMatch != null) builder.header("If-None-Match", ifNoneMatch)
        extraHeaders.forEach(builder::header)
        builder.method(method, requestBody)
        val response = execute(http.newCall(builder.build()))
        response.use {
            val finalUrl = it.request.url
            if (!finalUrl.sameOrigin(baseUrl)) throw IOException("DAV redirect to another origin was rejected")
            if (it.code !in SUCCESS_CODES) {
                throw DavException(it.code, it.body.source().readPrefix(ERROR_BODY_LIMIT).toString(StandardCharsets.UTF_8))
            }
            val responseBody = it.body
            return responseBody.source().readBounded(responseLimit)
        }
    }

    private fun resolve(href: String): HttpUrl {
        val url = baseUrl.resolve(href) ?: throw IllegalArgumentException("Invalid DAV href")
        require(url.username.isEmpty() && url.password.isEmpty() && url.fragment == null) { "DAV href must not contain credentials or a fragment" }
        require(url.sameOrigin(baseUrl)) { "DAV href must use the configured origin" }
        return url
    }

    private fun ByteArray.toUtf8(): String = toString(StandardCharsets.UTF_8)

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

    private fun okio.BufferedSource.readBounded(limit: Long): ByteArray {
        val buffer = Buffer()
        while (buffer.size <= limit) {
            val remaining = limit + 1 - buffer.size
            val read = read(buffer, minOf(8_192L, remaining))
            if (read == -1L) break
        }
        if (buffer.size > limit) throw IOException("DAV response exceeds size limit")
        return buffer.readByteArray()
    }

    private fun okio.BufferedSource.readPrefix(limit: Long): ByteArray {
        val buffer = Buffer()
        var remaining = limit
        while (remaining > 0) {
            val read = read(buffer, minOf(8_192L, remaining))
            if (read == -1L) break
            remaining -= read
        }
        return buffer.readByteArray()
    }

    private fun HttpUrl.sameOrigin(other: HttpUrl): Boolean =
        scheme == other.scheme && host.equals(other.host, ignoreCase = true) && port == other.port

    private fun HttpUrl.isLoopback(): Boolean = host.equals("localhost", true) || host == "127.0.0.1" || host == "::1"

    private companion object {
        const val USER_AGENT = "ToDoNC/0.1 (Android)"
        const val ERROR_BODY_LIMIT = 8 * 1024L
        const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024L
        const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024L
        val SUCCESS_CODES = setOf(200, 201, 204, 207)
    }
}
