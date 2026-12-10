package de.todonc.data.local

import de.todonc.data.local.entity.PendingOpEntity
import de.todonc.data.local.entity.TaskEntity
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.domain.model.Due
import de.todonc.domain.model.DueKind
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.ReminderKind
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList

fun TaskEntity.toDomain(): Task = Task(
    uid = uid,
    listId = listId,
    title = title,
    notes = notes,
    due = when (dueKind) {
        DueKind.ALL_DAY -> dueDate?.let(Due::AllDay)
        DueKind.AT_TIME -> dueDateTime?.let { Due.AtTime(it, dueZoneId) }
        null -> null
    },
    reminder = when (reminderKind) {
        ReminderKind.ABSOLUTE -> reminderAbsolute?.let(Reminder::Absolute)
        ReminderKind.RELATIVE -> reminderDurationSeconds?.let {
            Reminder.Relative(java.time.Duration.ofSeconds(it), reminderRelatedToStart ?: false)
        }
        null -> null
    },
    rrule = rrule,
    priority = priority,
    status = status,
    percentComplete = percentComplete,
    completedAt = completedAt,
    createdAt = createdAt,
    updatedAt = updatedAt,
    sequence = sequence,
    parentTaskId = parentTaskId,
    assigneeEmail = assigneeEmail,
    assigneeName = assigneeName,
    sortOrder = sortOrder,
    etag = etag,
    dirtyMask = dirtyMask,
    baseJson = baseJson,
    rawIcs = rawIcs,
    href = href,
    attachments = AttachmentJson.decode(attachmentsJson),
    deletedAt = deletedAt,
)

fun Task.toEntity(): TaskEntity {
    val allDay = due as? Due.AllDay
    val atTime = due as? Due.AtTime
    val absolute = reminder as? Reminder.Absolute
    val relative = reminder as? Reminder.Relative
    return TaskEntity(
        uid = uid,
        listId = listId,
        title = title,
        notes = notes,
        dueKind = when (due) {
            is Due.AllDay -> DueKind.ALL_DAY
            is Due.AtTime -> DueKind.AT_TIME
            null -> null
        },
        dueDate = allDay?.date,
        dueDateTime = atTime?.dateTime,
        dueZoneId = atTime?.zoneId,
        reminderKind = when (reminder) {
            is Reminder.Absolute -> ReminderKind.ABSOLUTE
            is Reminder.Relative -> ReminderKind.RELATIVE
            null -> null
        },
        reminderAbsolute = absolute?.instant,
        reminderDurationSeconds = relative?.trigger?.seconds,
        reminderRelatedToStart = relative?.relatedToStart,
        rrule = rrule,
        priority = priority,
        status = status,
        percentComplete = percentComplete,
        completedAt = completedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sequence = sequence,
        parentTaskId = parentTaskId,
        assigneeEmail = assigneeEmail,
        assigneeName = assigneeName,
        sortOrder = sortOrder,
        etag = etag,
        dirtyMask = dirtyMask,
        baseJson = baseJson,
        rawIcs = rawIcs,
        href = href,
        attachmentsJson = AttachmentJson.encode(attachments),
        deletedAt = deletedAt,
    )
}

fun TaskListEntity.toDomain(): TaskList = TaskList(
    listId, href, name, color, order, parentListId, ownerPrincipal, ownerName,
    readOnly, shared, ctag, syncToken, lastSyncAt, isMyDay, memberCount, deletedAt,
)

fun TaskList.toEntity(): TaskListEntity = TaskListEntity(
    listId, href, name, color, order, parentListId, ownerPrincipal, ownerName,
    readOnly, shared, ctag, syncToken, lastSyncAt, isMyDay, memberCount, deletedAt,
)

fun PendingOpEntity.toDomain(): PendingOp = PendingOp(id, type, listId, taskUid, payload, attempts, createdAt)

fun PendingOp.toEntity(): PendingOpEntity = PendingOpEntity(id, type, listId, taskUid, payload, attempts, createdAt)
