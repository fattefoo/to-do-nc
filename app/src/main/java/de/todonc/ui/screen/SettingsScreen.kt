package de.todonc.ui.screen

import de.todonc.ui.t
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.todonc.data.reminder.ReminderScheduler
import de.todonc.data.security.AccountCredentials
import de.todonc.data.settings.AppLanguage
import de.todonc.ui.languageName
import de.todonc.data.settings.AppSettings
import de.todonc.data.settings.ThemeMode
import de.todonc.data.sync.SyncStatus
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun SettingsScreen(
    settings: AppSettings,
    syncStatus: SyncStatus,
    onBack: () -> Unit,
    onSync: () -> Unit,
    onThemeChange: (ThemeMode) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onLanguageChange: (AppLanguage) -> Unit = {},
    onTrashRetentionChange: (Int) -> Unit = {},
    onTrashShowAllProfilesChange: (Boolean) -> Unit = {},
    localMode: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var notificationAllowed by remember { mutableStateOf(ReminderScheduler.hasNotificationPermission(context)) }
    var exactAlarmAllowed by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAllowed = ReminderScheduler.hasNotificationPermission(context)
                exactAlarmAllowed = ReminderScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Einstellungen") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Zurück"))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(if (localMode) "Lokaler Modus" else "Synchronisierung", style = MaterialTheme.typography.titleLarge)
            if (localMode) {
                Text("Deine Daten werden nur auf diesem Gerät gespeichert. Es wird nicht mit Nextcloud synchronisiert.")
            } else {
                val syncText = when {
                    syncStatus.isRunning -> "Synchronisierung läuft …"
                    syncStatus.lastError != null -> "Fehler: ${syncStatus.lastError}"
                    syncStatus.lastSuccessAt != null -> "Zuletzt erfolgreich: ${formatInstant(syncStatus.lastSuccessAt)}"
                    else -> "Noch nicht synchronisiert"
                }
                Text(syncText)
                Text("Intervall: alle 15 Minuten", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onSync, enabled = !syncStatus.isRunning) { Text("Jetzt synchronisieren") }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Benachrichtigungen", style = MaterialTheme.typography.titleLarge)
            PermissionLine("Aufgabenbenachrichtigungen", notificationAllowed)
            if (!notificationAllowed && Build.VERSION.SDK_INT >= 33) {
                TextButton(onClick = { notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                    Text("Benachrichtigungen erlauben")
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionLine("Exakte Alarme", exactAlarmAllowed)
                if (!exactAlarmAllowed) {
                    TextButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            data = Uri.parse("package:${context.packageName}")
                        })
                    }) { Text("Exakte Alarme einstellen") }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Papierkorb", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Alle Profile anzeigen", Modifier.weight(1f))
                Switch(
                    checked = settings.trashShowAllProfiles,
                    onCheckedChange = onTrashShowAllProfilesChange,
                    modifier = Modifier.testTag("settings-trash-show-all"),
                )
            }
            Text(
                "Aufbewahrung gelöschter Aufgaben",
                style = MaterialTheme.typography.bodyLarge,
            )
            listOf(1, 7, 14, 30).forEach { days ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = settings.trashRetentionDays == days,
                        onClick = { onTrashRetentionChange(days) },
                    )
                    Text(if (days == 1) "1 Tag" else "$days Tage")
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Darstellung", style = MaterialTheme.typography.titleLarge)
            ThemeMode.entries.forEach { mode ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.themeMode == mode, onClick = { onThemeChange(mode) })
                    Text(when (mode) {
                        ThemeMode.SYSTEM -> "System"
                        ThemeMode.LIGHT -> "Hell"
                        ThemeMode.DARK -> "Dunkel"
                    })
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Dynamische Farben", Modifier.weight(1f))
                Switch(checked = settings.dynamicColor, onCheckedChange = onDynamicColorChange)
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Sprache", style = MaterialTheme.typography.titleLarge)
            AppLanguage.entries.forEach { language ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = settings.language == language, onClick = { onLanguageChange(language) })
                    Text(languageName(language))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Über", style = MaterialTheme.typography.titleLarge)
            SettingLine("To Do NC", "Version ${context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "–"}")
            SettingLine("Verbindung", "Nextcloud CalDAV (VTODO)")
            Text("Anhänge und Widgets sind enthalten.", style = MaterialTheme.typography.bodyMedium)
            Text("Lizenz: Apache-2.0", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SettingLine(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PermissionLine(label: String, granted: Boolean) {
    Text("$label: ${if (granted) "Erlaubt" else "Nicht erlaubt"}", style = MaterialTheme.typography.bodyLarge)
}

private fun formatInstant(instant: java.time.Instant): String =
    DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.systemDefault()).format(instant)
