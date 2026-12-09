package de.todonc.data.local

import androidx.room.TypeConverter
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.DueKind
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.ReminderKind
import de.todonc.domain.model.TaskStatus
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

class Converters {
    @TypeConverter
    fun instantToString(value: Instant?): String? = value?.toString()

    @TypeConverter
    fun stringToInstant(value: String?): Instant? = value?.let(Instant::parse)

    @TypeConverter
    fun localDateToString(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun stringToLocalDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun localDateTimeToString(value: LocalDateTime?): String? = value?.toString()

    @TypeConverter
    fun stringToLocalDateTime(value: String?): LocalDateTime? = value?.let(LocalDateTime::parse)

    @TypeConverter
    fun dueToString(value: Due?): String? = when (value) {
        null -> null
        is Due.AllDay -> "D:${value.date}"
        is Due.AtTime -> "T:${value.dateTime}|${value.zoneId?.let(::encodeZone).orEmpty()}"
    }

    @TypeConverter
    fun stringToDue(value: String?): Due? = value?.let { encoded ->
        when {
            encoded.startsWith("D:") -> Due.AllDay(LocalDate.parse(encoded.substring(2)))
            encoded.startsWith("T:") -> {
                val parts = encoded.substring(2).split('|', limit = 2)
                require(parts.size == 2) { "Invalid encoded timed due" }
                Due.AtTime(parts[0].let(LocalDateTime::parse), parts[1].takeIf(String::isNotEmpty)?.let(::decodeZone))
            }
            else -> throw IllegalArgumentException("Unknown due encoding")
        }
    }

    @TypeConverter
    fun reminderToString(value: Reminder?): String? = when (value) {
        null -> null
        is Reminder.Absolute -> "A:${value.instant}"
        is Reminder.Relative -> "R:${value.trigger}:${value.relatedToStart}"
    }

    @TypeConverter
    fun stringToReminder(value: String?): Reminder? = value?.let { encoded ->
        when {
            encoded.startsWith("A:") -> Reminder.Absolute(Instant.parse(encoded.substring(2)))
            encoded.startsWith("R:") -> {
                val separator = encoded.lastIndexOf(':')
                require(separator > 2) { "Invalid encoded relative reminder" }
                Reminder.Relative(
                    Duration.parse(encoded.substring(2, separator)),
                    encoded.substring(separator + 1).toBooleanStrict(),
                )
            }
            else -> throw IllegalArgumentException("Unknown reminder encoding")
        }
    }

    @TypeConverter
    fun dueKindToString(value: DueKind?): String? = value?.name

    @TypeConverter
    fun stringToDueKind(value: String?): DueKind? = value?.let(DueKind::valueOf)

    @TypeConverter
    fun reminderKindToString(value: ReminderKind?): String? = value?.name

    @TypeConverter
    fun stringToReminderKind(value: String?): ReminderKind? = value?.let(ReminderKind::valueOf)

    @TypeConverter
    fun taskStatusToString(value: TaskStatus?): String? = value?.name

    @TypeConverter
    fun stringToTaskStatus(value: String?): TaskStatus? = value?.let(TaskStatus::valueOf)

    @TypeConverter
    fun dirtyFieldsToString(value: Set<DirtyField>?): String? =
        value?.sortedBy(DirtyField::ordinal)?.joinToString(",") { it.name }

    @TypeConverter
    fun stringToDirtyFields(value: String?): Set<DirtyField>? = value?.let { encoded ->
        if (encoded.isEmpty()) emptySet() else encoded.split(',').mapTo(linkedSetOf(), DirtyField::valueOf)
    }

    @TypeConverter
    fun pendingOpTypeToString(value: PendingOpType?): String? = value?.name

    @TypeConverter
    fun stringToPendingOpType(value: String?): PendingOpType? = value?.let(PendingOpType::valueOf)

    private fun encodeZone(zoneId: String): String =
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(zoneId.toByteArray(StandardCharsets.UTF_8))

    private fun decodeZone(encoded: String): String =
        String(java.util.Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8)
}
