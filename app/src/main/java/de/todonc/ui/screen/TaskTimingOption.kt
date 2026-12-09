package de.todonc.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import de.todonc.ui.AppStrings
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal enum class TaskTimingKind { DUE, REMINDER, REPEAT }
internal val TaskActionColor = Color(0xFF009C95)

@Composable
internal fun TaskTimingOption(
    kind: TaskTimingKind,
    due: Due?,
    reminder: Reminder?,
    rrule: String?,
    onDueChange: (Due?) -> Unit,
    onReminderChange: (Reminder?) -> Unit,
    onRruleChange: (String?) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    tagOverride: String? = null,
    enabled: Boolean = true,
) {
    var expanded by remember(kind) { mutableStateOf(false) }
    var customRepeatDialog by remember { mutableStateOf(false) }
    var customRepeat by remember(rrule) { mutableStateOf(rrule.orEmpty()) }
    val context = LocalContext.current
    val today = LocalDate.now()
    val tomorrow = today.plusDays(1)
    val nextWeek = today.plusDays(6)
    val icon = when (kind) {
        TaskTimingKind.DUE -> Icons.Default.CalendarMonth
        TaskTimingKind.REMINDER -> Icons.Default.Notifications
        TaskTimingKind.REPEAT -> Icons.Default.Repeat
    }
    val label = when (kind) {
        TaskTimingKind.DUE -> due?.let { value ->
            val date = when (value) {
                is Due.AllDay -> value.date
                is Due.AtTime -> value.dateTime.toLocalDate()
            }
            val dateLabel = when (date) {
                today -> "Heute"
                tomorrow -> "Morgen"
                nextWeek -> "Nächste Woche"
                else -> date.format(DateTimeFormatter.ofPattern("EEE dd.MM.yyyy", AppStrings.locale()))
            }
            if (value is Due.AtTime) "$dateLabel, ${value.dateTime.format(DateTimeFormatter.ofPattern("H:mm", AppStrings.locale()))}" else dateLabel
        } ?: "Fälligkeitsdatum hinzufügen"
        TaskTimingKind.REMINDER -> reminder?.let(::formatReminder) ?: "Erinnerung"
        TaskTimingKind.REPEAT -> rrule?.let(::repeatLabel) ?: "Wiederholen"
    }
    val tag = tagOverride ?: when (kind) {
        TaskTimingKind.DUE -> "task-option-due"
        TaskTimingKind.REMINDER -> "task-option-reminder"
        TaskTimingKind.REPEAT -> "task-option-repeat"
    }

    androidx.compose.foundation.layout.Box(modifier) {
        if (compact) {
            Surface(
                modifier = Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(enabled = enabled) { expanded = true }.testTag(tag),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.size(6.dp))
                    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).clickable(enabled = enabled) { expanded = true }.padding(horizontal = 8.dp).testTag(tag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = TaskActionColor)
                Text(label, Modifier.padding(start = 16.dp), color = TaskActionColor, style = MaterialTheme.typography.bodyLarge)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            when (kind) {
                TaskTimingKind.DUE -> {
                    listOf(today to "Heute", tomorrow to "Morgen", nextWeek to "Nächste Woche").forEach { (date, title) ->
                        DropdownMenuItem(text = { Text("$title (${date.format(DateTimeFormatter.ofPattern("EEEE", AppStrings.locale()))})") }, onClick = {
                            onDueChange(Due.AllDay(date)); expanded = false
                        })
                    }
                    DropdownMenuItem(text = { Text("Datum auswählen") }, onClick = {
                        expanded = false
                        android.app.DatePickerDialog(context, { _, year, month, day ->
                            onDueChange(Due.AllDay(LocalDate.of(year, month + 1, day)))
                        }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                    })
                    if (due != null) DropdownMenuItem(text = { Text("Fälligkeit entfernen") }, onClick = { onDueChange(null); expanded = false })
                }
                TaskTimingKind.REMINDER -> {
                    val later = LocalDateTime.now().withMinute(0).withSecond(0).withNano(0).plusHours(4)
                    val tomorrowAtNine = LocalDateTime.of(tomorrow, LocalTime.of(9, 0))
                    val nextWeekAtNine = LocalDateTime.of(nextWeek, LocalTime.of(9, 0))
                    DropdownMenuItem(text = { Text("Später am Tag (${later.format(DateTimeFormatter.ofPattern("H:mm", AppStrings.locale()))})") }, onClick = {
                        onReminderChange(absoluteReminder(later)); expanded = false
                    })
                    DropdownMenuItem(text = { Text("Morgen 9:00") }, onClick = { onReminderChange(absoluteReminder(tomorrowAtNine)); expanded = false })
                    DropdownMenuItem(text = { Text("Nächste Woche 9:00") }, onClick = { onReminderChange(absoluteReminder(nextWeekAtNine)); expanded = false })
                    DropdownMenuItem(text = { Text("Datum und Uhrzeit auswählen") }, onClick = {
                        expanded = false
                        android.app.DatePickerDialog(context, { _, year, month, day ->
                            val date = LocalDate.of(year, month + 1, day)
                            android.app.TimePickerDialog(context, { _, hour, minute ->
                                onReminderChange(absoluteReminder(LocalDateTime.of(date, LocalTime.of(hour, minute))))
                            }, 9, 0, true).show()
                        }, today.year, today.monthValue - 1, today.dayOfMonth).show()
                    })
                    if (reminder != null) DropdownMenuItem(text = { Text("Erinnerung entfernen") }, onClick = { onReminderChange(null); expanded = false })
                }
                TaskTimingKind.REPEAT -> {
                    listOf(
                        "Täglich" to "FREQ=DAILY",
                        "Wochentage" to "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR",
                        "Wöchentlich" to "FREQ=WEEKLY",
                        "Monatlich" to "FREQ=MONTHLY",
                        "Jährlich" to "FREQ=YEARLY",
                    ).forEach { (title, rule) -> DropdownMenuItem(text = { Text(title) }, onClick = { onRruleChange(rule); expanded = false }) }
                    DropdownMenuItem(text = { Text("Benutzerdefiniert") }, onClick = { customRepeat = rrule.orEmpty(); expanded = false; customRepeatDialog = true })
                    if (rrule != null) DropdownMenuItem(text = { Text("Wiederholung entfernen") }, onClick = { onRruleChange(null); expanded = false })
                }
            }
        }
    }
    if (customRepeatDialog) AlertDialog(
        onDismissRequest = { customRepeatDialog = false },
        title = { Text("Benutzerdefinierte Wiederholung") },
        text = {
            androidx.compose.material3.OutlinedTextField(
                value = customRepeat, onValueChange = { customRepeat = it }, label = { Text("RRULE") },
                placeholder = { Text("FREQ=WEEKLY;INTERVAL=2") }, singleLine = true,
                modifier = Modifier.testTag("quick-add-custom-rrule"),
                colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
            )
        },
        confirmButton = { TextButton(onClick = { onRruleChange(customRepeat.trim().ifEmpty { null }); customRepeatDialog = false }) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = { customRepeatDialog = false }) { Text("Abbrechen") } },
    )
}

private fun absoluteReminder(dateTime: LocalDateTime) =
    Reminder.Absolute(dateTime.atZone(ZoneId.systemDefault()).toInstant())

private fun formatReminder(reminder: Reminder): String = when (reminder) {
    is Reminder.Absolute -> reminder.instant.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy H:mm", AppStrings.locale()))
    is Reminder.Relative -> when (reminder.trigger) {
        Duration.ZERO -> "Zur Fälligkeit"
        Duration.ofMinutes(-5) -> "5 Minuten vorher"
        Duration.ofMinutes(-15) -> "15 Minuten vorher"
        Duration.ofMinutes(-60) -> "1 Stunde vorher"
        else -> "Erinnerung gesetzt"
    }
}

private fun repeatLabel(rrule: String): String = when (rrule) {
    "FREQ=DAILY" -> "Täglich"
    "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR" -> "Wochentage"
    "FREQ=WEEKLY" -> "Wöchentlich"
    "FREQ=MONTHLY" -> "Monatlich"
    "FREQ=YEARLY" -> "Jährlich"
    else -> "Benutzerdefiniert"
}
