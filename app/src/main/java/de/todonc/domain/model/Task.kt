package de.todonc.domain.model

import java.time.Instant

data class Task(
    val uid: String,
    val listId: String,
    val title: String,
    val notes: String? = null,
    val due: Due? = null,
    val reminder: Reminder? = null,
    val rrule: String? = null,
    val priority: Int = 0,
    val status: TaskStatus = TaskStatus.NEEDS_ACTION,
    val percentComplete: Int = 0,
    val completedAt: Instant? = null,
    val createdAt: Instant? = null,
    val updatedAt: Instant? = null,
    val sequence: Int = 0,
    val parentTaskId: String? = null,
    val assigneeEmail: String? = null,
    val assigneeName: String? = null,
    val sortOrder: Int = 0,
    val etag: String? = null,
    val dirtyMask: Set<DirtyField> = emptySet(),
    val baseJson: String? = null,
    val rawIcs: String? = null,
    val href: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val deletedAt: Instant? = null,
) {
    val isCompleted: Boolean get() = status == TaskStatus.COMPLETED
    val importance: Importance get() = importanceFromPriority(priority)
}
