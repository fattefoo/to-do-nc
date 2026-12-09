package de.todonc.data.ical

import de.todonc.domain.model.Due
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import java.io.StringReader
import java.io.StringWriter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.data.CalendarOutputter
import net.fortuna.ical4j.model.Component
import net.fortuna.ical4j.model.ComponentList
import net.fortuna.ical4j.model.Parameter
import net.fortuna.ical4j.model.Property
import net.fortuna.ical4j.model.PropertyList
import net.fortuna.ical4j.model.component.VAlarm
import net.fortuna.ical4j.model.component.VToDo
import net.fortuna.ical4j.model.property.Trigger

data class ParsedVTodo(val task: Task, val rawIcs: String)

object VTodoCodec {
    private val dateFormatter = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT)
    private val utcDateTimeFormatter = dateTimeFormatter.withZone(ZoneOffset.UTC)

    fun parse(ics: String, listId: String): Result<ParsedVTodo> = runCatching {
        require(ics.isNotBlank()) { "iCalendar-Inhalt ist leer" }
        val calendar = readCalendar(ics)
        val todos = calendar.getComponents<VToDo>(Component.VTODO)
        require(todos.size == 1) { "Erwartet genau eine VTODO-Komponente" }
        val todo = todos.single()
        val uid = value(todo, Property.UID)?.takeIf(String::isNotBlank)
            ?: error("VTODO enthält keine UID")

        val status = when (value(todo, Property.STATUS)?.uppercase(Locale.ROOT)) {
            "IN-PROCESS" -> TaskStatus.IN_PROCESS
            "COMPLETED" -> TaskStatus.COMPLETED
            "CANCELLED" -> TaskStatus.CANCELLED
            else -> TaskStatus.NEEDS_ACTION
        }
        val dueProperty = todo.propertyList
            .getFirst<net.fortuna.ical4j.model.property.Due<*>>(Property.DUE).orElse(null)
        val due = dueProperty?.date?.toDue(
            dueProperty.getParameter<Parameter>(Parameter.TZID).orElse(null)?.value,
        )
        val completedAt = todo.getPropertyList()
            .getFirst<net.fortuna.ical4j.model.property.Completed>(Property.COMPLETED)
            .orElse(null)?.date?.toInstantOrNull()
        val alarms = todo.alarms
        val reminder = alarms.firstNotNullOfOrNull { alarm -> alarm.getPropertyList()
            .getFirst<Trigger>(Property.TRIGGER).orElse(null)?.toReminder() }

        val related = todo.propertyList.get<Property>(Property.RELATED_TO).firstOrNull { property ->
            property.getParameter<Parameter>(Parameter.RELTYPE)
                .map { it.value.equals("PARENT", ignoreCase = true) }.orElse(false)
        }
        val attendee = todo.propertyList.get<Property>(Property.ATTENDEE).firstOrNull()
        val email = attendee?.value?.let {
            if (it.startsWith("mailto:", ignoreCase = true)) it.substringAfter(':') else it
        }?.takeIf(String::isNotBlank)
        val assigneeName = attendee?.getParameter<Parameter>(Parameter.CN)
            ?.orElse(null)?.value
        val attachments = todo.propertyList.get<Property>(Property.ATTACH).map { property ->
            val url = property.value
            require(isHttpUrl(url)) { "Nur HTTP- und HTTPS-Anhänge werden unterstützt" }
            val name = property.getParameter<Parameter>("X-TODONC-NAME").orElse(null)?.value
                ?.takeIf(String::isNotBlank) ?: url.substringBefore('?').substringBefore('#').substringAfterLast('/').ifBlank { url }
            Attachment(
                url = url,
                name = name,
                mimeType = property.getParameter<Parameter>("FMTTYPE").orElse(null)?.value?.takeIf(String::isNotBlank),
                size = property.getParameter<Parameter>("X-TODONC-SIZE").orElse(null)?.value?.toLongOrNull()?.takeIf { it >= 0 },
            )
        }

        val task = Task(
            uid = uid,
            listId = listId,
            title = value(todo, Property.SUMMARY).orEmpty(),
            notes = value(todo, Property.DESCRIPTION),
            due = due,
            reminder = reminder,
            rrule = value(todo, Property.RRULE),
            priority = value(todo, Property.PRIORITY)?.toIntOrNull()?.coerceIn(0, 9) ?: 0,
            status = if (completedAt != null) TaskStatus.COMPLETED else status,
            percentComplete = value(todo, Property.PERCENT_COMPLETE)?.toIntOrNull() ?: 0,
            completedAt = completedAt,
            createdAt = todo.getPropertyList()
                .getFirst<net.fortuna.ical4j.model.property.Created>(Property.CREATED)
                .orElse(null)?.date?.toInstantOrNull(),
            updatedAt = todo.getPropertyList()
                .getFirst<net.fortuna.ical4j.model.property.LastModified>(Property.LAST_MODIFIED)
                .orElse(null)?.date?.toInstantOrNull(),
            sequence = value(todo, Property.SEQUENCE)?.toIntOrNull() ?: 0,
            parentTaskId = related?.value,
            assigneeEmail = email,
            assigneeName = assigneeName,
            sortOrder = value(todo, "X-TODONC-SORT")?.toIntOrNull() ?: 0,
            attachments = attachments,
            rawIcs = ics,
        )
        ParsedVTodo(task = task, rawIcs = ics)
    }

    fun render(task: Task, now: Instant = Instant.now()): String {
        val calendar = task.rawIcs?.let(::readCalendar) ?: readCalendar(newCalendar(task))
        val todo = calendar.getComponents<VToDo>(Component.VTODO).singleOrNull()
            ?: error("rawIcs muss genau eine VTODO-Komponente enthalten")

        replace(todo, Property.UID, "UID:${escapeText(task.uid)}")
        replace(todo, Property.SUMMARY, "SUMMARY:${escapeText(task.title)}")
        replace(todo, Property.DESCRIPTION, task.notes?.let { "DESCRIPTION:${escapeText(it)}" })
        replace(todo, Property.DUE, task.due?.toPropertyLine())
        replace(todo, Property.STATUS, "STATUS:${task.status.toICalValue()}")
        replace(todo, Property.PERCENT_COMPLETE, "PERCENT-COMPLETE:${task.percentComplete}")
        replace(todo, Property.PRIORITY, "PRIORITY:${task.priority}")
        replace(todo, Property.COMPLETED, task.completedAt?.let { "COMPLETED:${formatUtc(it)}" })
        replace(todo, Property.CREATED, task.createdAt?.let { "CREATED:${formatUtc(it)}" })
        replace(todo, Property.LAST_MODIFIED, "LAST-MODIFIED:${formatUtc(now)}")
        replace(todo, Property.DTSTAMP, "DTSTAMP:${formatUtc(now)}")
        replace(todo, Property.SEQUENCE, "SEQUENCE:${task.sequence}")
        replace(todo, Property.RRULE, task.rrule?.let { "RRULE:${it.removePrefixIgnoreCase("RRULE:")}" })
        replaceMatching(todo, Property.RELATED_TO, ::isParentRelation, task.parentTaskId?.let {
            "RELATED-TO;RELTYPE=PARENT:${escapeText(it)}"
        })
        replaceFirst(todo, Property.ATTENDEE, task.assigneeEmail?.let { email ->
            val name = task.assigneeName?.let { ";CN=\"${escapeParameter(it)}\"" }.orEmpty()
            val address = if (email.startsWith("mailto:", ignoreCase = true)) email else "mailto:$email"
            "ATTENDEE$name:${escapeText(address)}"
        })
        replace(todo, "X-TODONC-SORT", "X-TODONC-SORT:${task.sortOrder}")
        replace(todo, Property.ATTACH, null)
        task.attachments.forEach { attachment ->
            require(isHttpUrl(attachment.url)) { "Nur HTTP- und HTTPS-Anhänge werden unterstützt" }
            require(attachment.size == null || attachment.size >= 0) { "Ungültige Anhangsgröße" }
            val params = buildString {
                attachment.mimeType?.takeIf(String::isNotBlank)?.let { append(";FMTTYPE=${escapeParameter(it)}") }
                append(";X-TODONC-NAME=\"${escapeParameter(attachment.name)}\"")
                attachment.size?.let { append(";X-TODONC-SIZE=$it") }
            }
            todo.setPropertyList(todo.propertyList.add(parseProperty("ATTACH$params:${attachment.url}")))
        }
        replaceAlarm(todo, task)

        val writer = StringWriter()
        CalendarOutputter(false).output(calendar, writer)
        return writer.toString()
    }

    private fun newCalendar(task: Task): String = buildString {
        append("BEGIN:VCALENDAR\r\n")
        append("VERSION:2.0\r\n")
        append("PRODID:-//ToDoNC//ToDoNC Todo//DE\r\n")
        append("BEGIN:VTODO\r\n")
        append(foldContentLine("UID:${escapeText(task.uid)}"))
        append("\r\n")
        append("END:VTODO\r\n")
        append("END:VCALENDAR\r\n")
    }

    private fun readCalendar(ics: String) = ics.replace("\r\n", "\n").replace('\r', '\n')
        .replace("\n", "\r\n").let { normalized ->
        require(Regex("(?m)^BEGIN:VCALENDAR\\s*$").findAll(normalized).count() == 1) {
            "Erwartet genau einen VCALENDAR-Block"
        }
        CalendarBuilder().build(StringReader(normalized))
    }

    private fun value(todo: VToDo, name: String): String? = todo.getPropertyList()
        .getFirst<Property>(name).orElse(null)?.value

    private fun String.removePrefixIgnoreCase(prefix: String): String =
        if (startsWith(prefix, ignoreCase = true)) drop(prefix.length) else this

    private fun replace(todo: VToDo, name: String, line: String?) {
        var properties = todo.propertyList.removeAll(name)
        if (line != null) properties = properties.add(parseProperty(line))
        todo.setPropertyList(properties)
    }

    private fun replaceMatching(todo: VToDo, name: String, predicate: (Property) -> Boolean, line: String?) {
        val retained = todo.propertyList.getAll().filterNot { it.name.equals(name, ignoreCase = true) && predicate(it) }
        var properties = PropertyList(retained)
        if (line != null) properties = properties.add(parseProperty(line))
        todo.setPropertyList(properties)
    }

    private fun replaceFirst(todo: VToDo, name: String, line: String?) {
        val properties = todo.propertyList.getAll().toMutableList()
        val index = properties.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        if (index >= 0) properties.removeAt(index)
        if (line != null) {
            val replacement = parseProperty(line)
            properties.add(if (index < 0) properties.size else index, replacement)
        }
        todo.setPropertyList(PropertyList(properties))
    }

    private fun isParentRelation(property: Property): Boolean = property
        .getParameter<Parameter>(Parameter.RELTYPE)
        .map { it.value.equals("PARENT", ignoreCase = true) }
        .orElse(false)

    private fun parseProperty(line: String): Property {
        val calendar = readCalendar(
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//ToDoNC//Codec//DE\r\n" +
                "BEGIN:VTODO\r\n${foldContentLine(line)}\r\nEND:VTODO\r\nEND:VCALENDAR\r\n",
        )
        val todo = calendar.getComponents<VToDo>(Component.VTODO).single()
        val name = line.substringBefore(':').substringBefore(';')
        return todo.getPropertyList().getFirst<Property>(name).orElseThrow()
    }

    private fun replaceAlarm(todo: VToDo, task: Task) {
        val alarms = todo.alarms.toMutableList()
        if (task.reminder == null) {
            if (alarms.isNotEmpty()) alarms.removeAt(0)
        } else if (alarms.isEmpty()) {
            alarms += newAlarm(task)
        } else {
            val alarm = alarms[0]
            alarm.setPropertyList(
                alarm.propertyList.removeAll(Property.TRIGGER).add(parseProperty(task.reminder.toTriggerLine())),
            )
        }
        todo.setComponentList(ComponentList<Component>(alarms))
    }

    private fun newAlarm(task: Task): VAlarm {
        val calendar = readCalendar(
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//ToDoNC//Codec//DE\r\n" +
                "BEGIN:VTODO\r\nUID:alarm-probe\r\nBEGIN:VALARM\r\n" +
                "ACTION:DISPLAY\r\n${foldContentLine("DESCRIPTION:${escapeText(task.title)}")}\r\n" +
                "${task.reminder!!.toTriggerLine()}\r\nEND:VALARM\r\nEND:VTODO\r\nEND:VCALENDAR\r\n",
        )
        return calendar.getComponents<VToDo>(Component.VTODO).single().alarms.single()
    }

    private fun Due.toPropertyLine(): String = when (this) {
        is Due.AllDay -> "DUE;VALUE=DATE:${date.format(dateFormatter)}"
        is Due.AtTime -> {
            val local = dateTime.format(dateTimeFormatter)
            when (zoneId) {
                null -> "DUE:$local"
                "UTC", "Etc/UTC", "Z" -> "DUE:${formatUtc(dateTime.toInstant(ZoneOffset.UTC))}"
                else -> "DUE;TZID=${escapeParameter(zoneId)}:$local"
            }
        }
    }

    private fun Reminder.toTriggerLine(): String = when (this) {
        is Reminder.Absolute -> "TRIGGER;VALUE=DATE-TIME:${formatUtc(instant)}"
        is Reminder.Relative -> "TRIGGER${if (relatedToStart) ";RELATED=START" else ""}:${trigger.toICalDuration()}"
    }

    private fun TaskStatus.toICalValue(): String = when (this) {
        TaskStatus.NEEDS_ACTION -> "NEEDS-ACTION"
        TaskStatus.IN_PROCESS -> "IN-PROCESS"
        TaskStatus.COMPLETED -> "COMPLETED"
        TaskStatus.CANCELLED -> "CANCELLED"
    }

    private fun java.time.temporal.Temporal.toDue(tzid: String?): Due = when (this) {
        is LocalDate -> Due.AllDay(this)
        is ZonedDateTime -> Due.AtTime(toLocalDateTime(), tzid ?: zone.id)
        is OffsetDateTime -> Due.AtTime(toLocalDateTime(), if (offset == ZoneOffset.UTC) "UTC" else offset.id)
        is LocalDateTime -> Due.AtTime(this, null)
        else -> error("Nicht unterstützter DUE-Wert: $this")
    }

    private fun Trigger.toReminder(): Reminder? = if (isAbsolute) {
        Reminder.Absolute(date)
    } else {
        val duration = getDuration() ?: return null
        val relativeToStart = getParameter<Parameter>(Parameter.RELATED)
            .map { it.value.equals("START", ignoreCase = true) }.orElse(false)
        Reminder.Relative(Duration.from(duration), relatedToStart = relativeToStart)
    }

    private fun java.time.temporal.Temporal.toInstantOrNull(): Instant? = when (this) {
        is Instant -> this
        is ZonedDateTime -> toInstant()
        is OffsetDateTime -> toInstant()
        is LocalDateTime -> toInstant(ZoneOffset.UTC)
        else -> null
    }

    private fun formatUtc(instant: Instant): String = "${utcDateTimeFormatter.format(instant)}Z"

    private fun foldContentLine(line: String): String {
        val result = StringBuilder()
        var octetsOnLine = 0
        line.codePoints().toArray().forEach { codePoint ->
            val character = String(Character.toChars(codePoint))
            val octets = character.toByteArray(Charsets.UTF_8).size
            if (octetsOnLine + octets > 75) {
                result.append("\r\n ")
                octetsOnLine = 1
            }
            result.append(character)
            octetsOnLine += octets
        }
        return result.toString()
    }

    private fun Duration.toICalDuration(): String {
        if (isZero) return "PT0S"
        val negative = isNegative
        val absolute = abs()
        val seconds = absolute.seconds
        val days = seconds / 86_400
        val hours = seconds % 86_400 / 3_600
        val minutes = seconds % 3_600 / 60
        val remainingSeconds = seconds % 60
        return buildString {
            if (negative) append('-')
            append('P')
            if (days > 0) append(days).append('D')
            if (hours > 0 || minutes > 0 || remainingSeconds > 0 || days == 0L) {
                append('T')
                if (hours > 0) append(hours).append('H')
                if (minutes > 0) append(minutes).append('M')
                if (remainingSeconds > 0) append(remainingSeconds).append('S')
                if (hours == 0L && minutes == 0L && remainingSeconds == 0L) append("0S")
            }
        }
    }

    private fun escapeText(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace("\n", "\\n")
        .replace(";", "\\;")
        .replace(",", "\\,")

    private fun escapeParameter(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\r", " ")
        .replace("\n", " ")
        .replace("\"", "\\\"")

    private fun isHttpUrl(value: String): Boolean = runCatching {
        val uri = java.net.URI(value)
        uri.isAbsolute && !uri.host.isNullOrBlank() &&
            (uri.scheme.equals("http", true) || uri.scheme.equals("https", true))
    }.getOrDefault(false)
}
