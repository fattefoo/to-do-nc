package de.todonc.domain.model

import java.time.Instant

data class PendingOp(
    val id: String,
    val type: PendingOpType,
    val listId: String,
    val taskUid: String?,
    val payload: String,
    val attempts: Int = 0,
    val createdAt: Instant,
)

enum class PendingOpType {
    CREATE,
    UPDATE,
    DELETE,
}
