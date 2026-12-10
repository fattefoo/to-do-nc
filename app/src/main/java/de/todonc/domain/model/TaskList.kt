package de.todonc.domain.model

data class TaskList(
    val listId: String,
    val href: String,
    val name: String,
    val color: String,
    val order: Int,
    val parentListId: String? = null,
    val ownerPrincipal: String? = null,
    val ownerName: String? = null,
    val readOnly: Boolean = false,
    val shared: Boolean = false,
    val ctag: String? = null,
    val syncToken: String? = null,
    val lastSyncAt: java.time.Instant? = null,
    val isMyDay: Boolean = false,
    val memberCount: Int = 0,
    val deletedAt: java.time.Instant? = null,
)
