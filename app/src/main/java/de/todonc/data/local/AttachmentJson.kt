package de.todonc.data.local

import de.todonc.domain.model.Attachment
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

object AttachmentJson {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(Attachment.serializer())

    fun encode(attachments: List<Attachment>): String = json.encodeToString(serializer, attachments)

    fun decode(value: String): List<Attachment> = runCatching { json.decodeFromString(serializer, value) }
        .getOrDefault(emptyList())
}
