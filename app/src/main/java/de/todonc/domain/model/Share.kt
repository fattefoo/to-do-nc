package de.todonc.domain.model

data class Share(
    val listId: String,
    val principalHref: String,
    val displayName: String,
    val readOnly: Boolean,
    val accepted: Boolean,
)
