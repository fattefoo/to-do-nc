package de.todonc.data.caldav.auth

import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class ProfileApi(private val http: OkHttpClient) {
    suspend fun fetchDisplayName(credentials: AccountCredentials): String? = withContext(Dispatchers.IO) {
        try {
            val url = credentials.serverUrl.toHttpUrl().newBuilder()
                .addPathSegments("ocs/v2.php/cloud/user")
                .addQueryParameter("format", "json")
                .build()
            val request = Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic(credentials.loginName, credentials.appPassword))
                .header("OCS-APIRequest", "true")
                .header("Accept", "application/json")
                .get()
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) null else parseDisplayName(response.body.string())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun parseDisplayName(json: String): String? = try {
            Json.parseToJsonElement(json)
                .jsonObject["ocs"]?.jsonObject
                ?.get("data")?.jsonObject
                ?.get("displayname")?.jsonPrimitive?.content
                ?.trim()?.takeIf(String::isNotEmpty)
        } catch (_: Exception) {
            null
        }
    }
}
