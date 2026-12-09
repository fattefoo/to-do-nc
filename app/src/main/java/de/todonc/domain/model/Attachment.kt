package de.todonc.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class Attachment(
    val url: String,
    val name: String,
    val mimeType: String? = null,
    val size: Long? = null,
)
