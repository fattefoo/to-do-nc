package de.todonc.data.local.entity

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.DueKind
import de.todonc.domain.model.ReminderKind
import de.todonc.domain.model.TaskStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@Entity(
    tableName = "tasks",
    foreignKeys = [
        ForeignKey(
            entity = TaskListEntity::class,
            parentColumns = ["listId"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TaskEntity::class,
            parentColumns = ["uid"],
            childColumns = ["parentTaskId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("listId"), Index("parentTaskId"), Index("status"), Index("dueDate"), Index("href"), Index("deletedAt")],
)
data class TaskEntity(
    @PrimaryKey val uid: String,
    val listId: String,
    val title: String,
    val notes: String?,
    val dueKind: DueKind?,
    val dueDate: LocalDate?,
    val dueDateTime: LocalDateTime?,
    val dueZoneId: String?,
    val reminderKind: ReminderKind?,
    val reminderAbsolute: Instant?,
    val reminderDurationSeconds: Long?,
    val reminderRelatedToStart: Boolean?,
    val rrule: String?,
    val priority: Int,
    val status: TaskStatus,
    val percentComplete: Int,
    val completedAt: Instant?,
    val createdAt: Instant?,
    val updatedAt: Instant?,
    val sequence: Int,
    val parentTaskId: String?,
    val assigneeEmail: String?,
    val assigneeName: String?,
    val sortOrder: Int,
    val etag: String?,
    val dirtyMask: Set<DirtyField>,
    val baseJson: String?,
    val rawIcs: String?,
    val href: String? = null,
    @ColumnInfo(defaultValue = "[]") val attachmentsJson: String = "[]",
    val deletedAt: Instant? = null,
)
