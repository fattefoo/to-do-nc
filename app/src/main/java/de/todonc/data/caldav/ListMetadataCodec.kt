package de.todonc.data.caldav

import java.nio.charset.StandardCharsets
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

@Serializable
data class ListMetadata(
    val app: String = "to-do-nc",
    val v: Int = 1,
    val listId: String,
    val parentListId: String? = null,
)

object ListMetadataCodec {
    private val json = Json {
        encodeDefaults = true
        explicitNulls = true
    }

    fun encode(metadata: ListMetadata): String = json.encodeToString(ListMetadata.serializer(), metadata)

    fun decode(description: String?, href: String): ListMetadata {
        if (description.isNullOrBlank()) return fallback(href)

        return try {
            val fields = json.parseToJsonElement(description).jsonObject
            if (!fields.containsKey("app") || !fields.containsKey("v") || !fields.containsKey("listId")) {
                return fallback(href)
            }
            val metadata = json.decodeFromJsonElement(ListMetadata.serializer(), fields)
            if (metadata.app !in SUPPORTED_APPS || metadata.v != 1 || !metadata.listId.isUuid()) {
                fallback(href)
            } else {
                metadata
            }
        } catch (_: IllegalArgumentException) {
            fallback(href)
        } catch (_: SerializationException) {
            fallback(href)
        }
    }

    private fun fallback(href: String) = ListMetadata(
        listId = UUID.nameUUIDFromBytes(href.toByteArray(StandardCharsets.UTF_8)).toString(),
    )

    private fun String.isUuid(): Boolean = try {
        UUID.fromString(this).toString().equals(this, ignoreCase = true)
    } catch (_: IllegalArgumentException) {
        false
    }

    private val SUPPORTED_APPS = setOf("to-do-nc", "to-do-nc-myday")
}
