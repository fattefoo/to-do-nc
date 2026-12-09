package de.todonc.domain.model

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

sealed interface Due {
    data class AllDay(val date: LocalDate) : Due
    data class AtTime(val dateTime: LocalDateTime, val zoneId: String? = null) : Due
}

sealed interface Reminder {
    data class Absolute(val instant: Instant) : Reminder
    data class Relative(val trigger: Duration, val relatedToStart: Boolean = false) : Reminder
}

enum class DueKind { ALL_DAY, AT_TIME }

enum class ReminderKind { ABSOLUTE, RELATIVE }

enum class TaskStatus { NEEDS_ACTION, IN_PROCESS, COMPLETED, CANCELLED }

enum class Importance { NONE, LOW, NORMAL, HIGH }

fun importanceFromPriority(priority: Int): Importance = when (priority) {
    0 -> Importance.NONE
    in 1..4 -> Importance.HIGH
    5 -> Importance.NORMAL
    in 6..9 -> Importance.LOW
    else -> throw IllegalArgumentException("Priority must be between 0 and 9")
}
