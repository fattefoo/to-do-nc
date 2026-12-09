package de.todonc.data.caldav

data class ShareInfo(
    val principalHref: String,
    val displayName: String,
    val readOnly: Boolean,
    val accepted: Boolean,
)
