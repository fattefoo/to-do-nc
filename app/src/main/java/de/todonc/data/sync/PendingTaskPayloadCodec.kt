package de.todonc.data.sync

import de.todonc.domain.model.Task
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
data class PendingTaskPayload(val ics: String, val href: String?, val etag: String?)

object PendingTaskPayloadCodec {
    private val json = Json { encodeDefaults = true }

    fun encode(task: Task, ics: String): String = json.encodeToString(
        PendingTaskPayload.serializer(), PendingTaskPayload(ics, task.href, task.etag),
    )

    fun decode(value: String): PendingTaskPayload? = try {
        json.decodeFromString(PendingTaskPayload.serializer(), value)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
