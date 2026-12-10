package de.todonc.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.Instant

@Entity(tableName = "task_lists", indices = [Index("deletedAt")])
data class TaskListEntity(
    @PrimaryKey val listId: String,
    val href: String,
    val name: String,
    val color: String,
    val order: Int,
    val parentListId: String?,
    val ownerPrincipal: String?,
    val ownerName: String?,
    val readOnly: Boolean,
    val shared: Boolean,
    val ctag: String?,
    val syncToken: String?,
    val lastSyncAt: Instant?,
    @ColumnInfo(defaultValue = "0") val isMyDay: Boolean = false,
    @ColumnInfo(defaultValue = "0") val memberCount: Int = 0,
    val deletedAt: Instant? = null,
)
