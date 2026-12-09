package de.todonc.domain.conflict

import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Task
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.TaskStatus
import java.time.Instant
import java.util.UUID

data class MergeResult(
    val merged: Task?,
    val conflictCopy: Task?,
    val conflict: Boolean,
)

object ConflictMerger {
    fun merge(base: Task?, local: Task?, server: Task?, dirty: Set<DirtyField>): MergeResult {
        if (local == null && server == null) return MergeResult(null, null, false)

        if (local == null) {
            val serverChanged = base == null || mergeFields.any { field -> value(base, field) != value(server!!, field) }
            return if (serverChanged) MergeResult(server, null, true) else MergeResult(null, null, false)
        }

        if (server == null) {
            return if (dirty.isEmpty()) MergeResult(null, null, false)
            else MergeResult(null, conflictCopy(local, dirty), true)
        }

        if (base == null) {
            return MergeResult(server, conflictCopy(local, dirty.ifEmpty { DirtyField.entries.toSet() }), true)
        }

        val mergedValues = mutableMapOf<DirtyField, Any?>()
        val remainingDirty = mutableSetOf<DirtyField>()
        val conflicts = mutableSetOf<DirtyField>()

        mergeFields.forEach { field ->
            val baseValue = value(base, field)
            val localValue = value(local, field)
            val serverValue = value(server, field)
            when {
                field !in dirty -> mergedValues[field] = serverValue
                localValue == serverValue -> mergedValues[field] = serverValue
                localValue == baseValue -> mergedValues[field] = serverValue
                serverValue == baseValue -> {
                    mergedValues[field] = localValue
                    remainingDirty += field
                }
                else -> {
                    mergedValues[field] = serverValue
                    conflicts += field
                }
            }
        }

        val merged = server.copy(
            title = mergedValues.getValue(DirtyField.TITLE) as String,
            notes = mergedValues.getValue(DirtyField.NOTES) as String?,
            due = mergedValues.getValue(DirtyField.DUE) as Due?,
            reminder = mergedValues.getValue(DirtyField.REMINDER) as Reminder?,
            rrule = mergedValues.getValue(DirtyField.RRULE) as String?,
            priority = mergedValues.getValue(DirtyField.PRIORITY) as Int,
            status = mergedValues.getValue(DirtyField.STATUS) as TaskStatus,
            percentComplete = mergedValues.getValue(DirtyField.PERCENT_COMPLETE) as Int,
            completedAt = mergedValues.getValue(DirtyField.COMPLETED_AT) as Instant?,
            parentTaskId = mergedValues.getValue(DirtyField.PARENT_TASK_ID) as String?,
            assigneeEmail = mergedValues.getValue(DirtyField.ASSIGNEE_EMAIL) as String?,
            assigneeName = mergedValues.getValue(DirtyField.ASSIGNEE_NAME) as String?,
            sortOrder = mergedValues.getValue(DirtyField.SORT_ORDER) as Int,
            attachments = (mergedValues.getValue(DirtyField.ATTACHMENTS) as? List<*>)
                ?.filterIsInstance<Attachment>().orEmpty(),
            dirtyMask = remainingDirty,
        )
        val copy = conflicts.takeIf { it.isNotEmpty() }?.let { conflictCopy(local, it) }
        return MergeResult(merged, copy, conflicts.isNotEmpty())
    }

    private fun conflictCopy(task: Task, fields: Set<DirtyField>): Task {
        val descriptions = fields.sortedBy { it.ordinal }.joinToString(", ") { field ->
            "${field.name}=${value(task, field)}"
        }
        val notes = listOfNotNull(task.notes?.takeIf { it.isNotEmpty() }, "Konfliktfelder: $descriptions")
            .joinToString("\n")
        return task.copy(
            uid = UUID.randomUUID().toString(),
            title = task.title + " (Konflikt)",
            notes = notes,
            dirtyMask = DirtyField.entries.toSet(),
            etag = null,
            rawIcs = null,
        )
    }

    private fun value(task: Task, field: DirtyField): Any? = when (field) {
        DirtyField.TITLE -> task.title
        DirtyField.NOTES -> task.notes
        DirtyField.DUE -> task.due
        DirtyField.REMINDER -> task.reminder
        DirtyField.RRULE -> task.rrule
        DirtyField.PRIORITY -> task.priority
        DirtyField.STATUS -> task.status
        DirtyField.PERCENT_COMPLETE -> task.percentComplete
        DirtyField.COMPLETED_AT -> task.completedAt
        DirtyField.PARENT_TASK_ID -> task.parentTaskId
        DirtyField.ASSIGNEE_EMAIL -> task.assigneeEmail
        DirtyField.ASSIGNEE_NAME -> task.assigneeName
        DirtyField.SORT_ORDER -> task.sortOrder
        DirtyField.ATTACHMENTS -> task.attachments
    }

    private val mergeFields = DirtyField.entries
}
