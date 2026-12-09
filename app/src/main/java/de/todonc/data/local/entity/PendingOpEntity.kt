package de.todonc.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import de.todonc.domain.model.PendingOpType
import java.time.Instant

@Entity(tableName = "pending_ops")
data class PendingOpEntity(
    @PrimaryKey val id: String,
    val type: PendingOpType,
    val listId: String,
    val taskUid: String?,
    val payload: String,
    val attempts: Int,
    val createdAt: Instant,
)
