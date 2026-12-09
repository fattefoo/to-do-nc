package de.todonc.data.reminder

import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

object ReminderPlanner {
    fun triggerAt(task: Task, zone: ZoneId = ZoneId.systemDefault()): Instant? {
        if (task.status == TaskStatus.COMPLETED || task.status == TaskStatus.CANCELLED) return null
        val reminder = task.reminder ?: return null
        val trigger = try {
            when (reminder) {
                is Reminder.Absolute -> reminder.instant
                is Reminder.Relative -> {
                    val due = when (val value = task.due) {
                        is Due.AllDay -> value.date.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant()
                        is Due.AtTime -> value.dateTime.atZone(value.zoneId?.let(ZoneId::of) ?: zone).toInstant()
                        null -> return null
                    }
                    due.plus(reminder.trigger)
                }
            }
        } catch (_: DateTimeException) {
            return null
        } catch (_: ArithmeticException) {
            return null
        }
        return trigger.takeUnless { it.isBefore(Instant.now()) }
    }
}
