package de.todonc.domain.validation

import de.todonc.domain.model.Task
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.TaskStatus
import java.nio.charset.StandardCharsets

object TaskValidator {
    const val MAX_TITLE_LENGTH = 1024
    const val MAX_NOTES_BYTES = 64 * 1024

    fun validate(task: Task): List<ValidationError> = buildList {
        if (task.title.isBlank()) add(ValidationError.EmptyTitle)
        if (task.title.length > MAX_TITLE_LENGTH) add(ValidationError.TitleTooLong)
        if ((task.notes?.toByteArray(StandardCharsets.UTF_8)?.size ?: 0) > MAX_NOTES_BYTES) {
            add(ValidationError.NotesTooLong)
        }
        if (task.priority !in 0..9) add(ValidationError.InvalidPriority)
        if (task.percentComplete !in 0..100) add(ValidationError.InvalidPercentComplete)
        if (task.reminder is Reminder.Relative && task.due == null) add(ValidationError.ReminderWithoutDue)
        if ((task.status == TaskStatus.COMPLETED) != (task.completedAt != null)) {
            add(ValidationError.CompletionTimestampMismatch)
        }
    }
}
