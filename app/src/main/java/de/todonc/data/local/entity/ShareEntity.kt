package de.todonc.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "shares",
    primaryKeys = ["listId", "principalHref"],
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["listId"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("listId")],
)
data class ShareEntity(
    val listId: String,
    val principalHref: String,
    val displayName: String,
    val readOnly: Boolean,
    val accepted: Boolean,
)
