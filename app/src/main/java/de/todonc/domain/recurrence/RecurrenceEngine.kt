package de.todonc.domain.recurrence

import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import net.fortuna.ical4j.model.Recur
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64

data class RecurrenceResult(val due: Due, val reminder: Reminder?)

object RecurrenceEngine {
    private const val SERIES_START_PROPERTY = "X-TODONC-RECURRENCE-START"
    private val seriesStartPattern = Regex("(?im)^$SERIES_START_PROPERTY:([^\\r\\n]+)")

    fun nextOccurrence(
        task: Task,
        completedAt: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
    ): RecurrenceResult? {
        val rule = task.rrule?.trim()?.removePrefixIgnoreCase("RRULE:")?.trim()?.takeIf(String::isNotEmpty)
            ?: return null

        return try {
            val storedStart = task.rawIcs?.let(::readSeriesStart)
            val seriesStart = storedStart ?: task.due ?: Due.AllDay(completedAt.atZone(zone).toLocalDate())
            val current = task.due ?: seriesStart
            val nextDue = when (seriesStart) {
                is Due.AllDay -> {
                    val seed = seriesStart.date
                    val after = (current as? Due.AllDay)?.date ?: seed
                    val end = seed.plusYears(10)
                    Recur<LocalDate>(rule).getDates(seed, end)
                        .asSequence()
                        .filter { it.isAfter(after) }
                        .minOrNull()
                        ?.let(Due::AllDay)
                }
                is Due.AtTime -> {
                    val seed = seriesStart.dateTime
                    val after = (current as? Due.AtTime)?.dateTime ?: seed
                    val end = seed.plusYears(10)
                    Recur<LocalDateTime>(rule).getDates(seed, end)
                        .asSequence()
                        .filter { it.isAfter(after) }
                        .minOrNull()
                        ?.let { Due.AtTime(it, seriesStart.zoneId) }
                }
            } ?: return null

            RecurrenceResult(nextDue, shiftAbsoluteReminder(task, current.takeUnless { storedStart == null && task.due == null }, nextDue, zone))
        } catch (_: Exception) {
            null
        }
    }

    /** Stores the original DTSTART-equivalent for COUNT rules so advancing DUE does not restart COUNT. */
    internal fun withSeriesStart(task: Task, completedAt: Instant, zone: ZoneId, ics: String): Task {
        val rule = task.rrule?.trim()?.removePrefixIgnoreCase("RRULE:")?.trim().orEmpty()
        if (!Regex("(?:^|;)COUNT=\\d+", RegexOption.IGNORE_CASE).containsMatchIn(rule)) return task
        if (task.rawIcs?.let(::readSeriesStart) != null) return task

        val start = task.due ?: Due.AllDay(completedAt.atZone(zone).toLocalDate())
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(start.encode().toByteArray(Charsets.UTF_8))
        val marker = "$SERIES_START_PROPERTY:$encoded"
        val endTodo = Regex("(?im)^END:VTODO\\s*$")
        val endMatch = endTodo.find(ics) ?: return task
        val anchored = ics.replaceRange(endMatch.range, "$marker\r\nEND:VTODO")
        return if (anchored == ics) task else task.copy(rawIcs = anchored)
    }

    private fun shiftAbsoluteReminder(task: Task, oldDue: Due?, newDue: Due, fallbackZone: ZoneId): Reminder? {
        val reminder = task.reminder ?: return null
        if (reminder !is Reminder.Absolute || oldDue == null) return reminder
        val delta = java.time.Duration.between(oldDue.asInstant(fallbackZone), newDue.asInstant(fallbackZone))
        return Reminder.Absolute(reminder.instant.plus(delta))
    }

    private fun Due.asInstant(fallbackZone: ZoneId): Instant = when (this) {
        is Due.AllDay -> date.atStartOfDay(fallbackZone).toInstant()
        is Due.AtTime -> dateTime.atZone(zoneId?.let { runCatching { ZoneId.of(it) }.getOrDefault(fallbackZone) } ?: fallbackZone).toInstant()
    }

    private fun readSeriesStart(ics: String): Due? {
        val encoded = seriesStartPattern.find(ics)?.groupValues?.getOrNull(1) ?: return null
        return runCatching {
            String(Base64.getUrlDecoder().decode(encoded), Charsets.UTF_8).decodeDue()
        }.getOrNull()
    }

    private fun Due.encode(): String = when (this) {
        is Due.AllDay -> "D|$date"
        is Due.AtTime -> "T|$dateTime|${zoneId.orEmpty()}"
    }

    private fun String.decodeDue(): Due? {
        val parts = split('|', limit = 3)
        return when (parts.firstOrNull()) {
            "D" -> parts.getOrNull(1)?.let { Due.AllDay(LocalDate.parse(it)) }
            "T" -> parts.getOrNull(1)?.let { Due.AtTime(LocalDateTime.parse(it), parts.getOrNull(2)?.ifEmpty { null }) }
            else -> null
        }
    }

    private fun String.removePrefixIgnoreCase(prefix: String): String =
        if (startsWith(prefix, ignoreCase = true)) drop(prefix.length) else this
}
