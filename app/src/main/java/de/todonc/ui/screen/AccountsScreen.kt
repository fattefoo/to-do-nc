package de.todonc.ui.screen

import de.todonc.ui.t
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import de.todonc.data.security.AccountCredentials
import de.todonc.data.transfer.CompleteProfileTransferResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.widget.Toast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
    accounts: List<AccountCredentials>,
    activeAccountId: String?,
    onBack: () -> Unit,
    onAddAccount: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onLogout: () -> Unit,
    onTransferLocalProfile: suspend (String) -> CompleteProfileTransferResult = {
        CompleteProfileTransferResult.Failure(null, 0, "Die Übertragung ist nicht verfügbar.")
    },
    modifier: Modifier = Modifier,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    var accountToRemove by remember { mutableStateOf<AccountCredentials?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var selectedTargetId by remember { mutableStateOf<String?>(null) }
    var targetMenuExpanded by remember { mutableStateOf(false) }
    var transferBusy by remember { mutableStateOf(false) }
    var transferError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val targets = accounts.filterNot(AccountCredentials::isLocal)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Konten") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = t("Zurück"))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Gespeicherte Konten", style = MaterialTheme.typography.titleMedium)
            accounts.forEach { account ->
                val id = account.accountId
                val isActive = id == activeAccountId
                val name = if (account.isLocal) account.displayName ?: "Lokales Profil"
                    else account.displayName?.takeIf(String::isNotBlank) ?: account.loginName
                Row(
                    Modifier
                        .fillMaxWidth()
                        .testTag("account-row-$id")
                        .clickable(enabled = !isActive) { onSwitchAccount(id) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AccountBadge(name, size = 48.dp)
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleMedium)
                        Text(if (account.isLocal) "Lokal" else account.loginName, style = MaterialTheme.typography.bodySmall)
                        Text(
                            if (account.isLocal) "Nur auf diesem Gerät gespeichert" else account.serverUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isActive) Text(
                            "Aktiv",
                            modifier = Modifier.testTag("account-active-$id"),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(
                        onClick = { accountToRemove = account },
                        modifier = Modifier.testTag("account-remove-$id"),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = t("Konto ${if (account.isLocal) "Lokal" else account.loginName} entfernen"))
                    }
                }
                if (account.isLocal && isActive) {
                    Button(
                        onClick = {
                            selectedTargetId = targets.firstOrNull()?.accountId
                            transferError = null
                            showTransferDialog = true
                        },
                        enabled = targets.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().testTag("account-transfer-local"),
                    ) {
                        Text("In Nextcloud überführen")
                    }
                    if (targets.isEmpty()) {
                        Text(
                            "Kein Nextcloud-Profil gespeichert. Füge zuerst ein Nextcloud-Konto hinzu.",
                            modifier = Modifier.testTag("account-transfer-no-target"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            HorizontalDivider()
            Button(onClick = onAddAccount, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.PersonAdd, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Konto hinzufügen")
            }
            OutlinedButton(
                onClick = { confirmLogout = true },
                modifier = Modifier.fillMaxWidth().testTag("accounts-logout-open"),
            ) {
                Icon(Icons.Default.Logout, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Alle Konten abmelden")
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text("Alle Konten abmelden?") },
            text = { Text("Alle gespeicherten Konten werden entfernt. Die Daten des aktiven Kontos auf diesem Gerät werden gelöscht.") },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("logout-confirm"),
                    onClick = { confirmLogout = false; onLogout() },
                ) { Text("Alle abmelden") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) { Text("Abbrechen") }
            },
        )
    }

    accountToRemove?.let { account ->
        AlertDialog(
            onDismissRequest = { accountToRemove = null },
            title = { Text("Konto entfernen?") },
            text = { Text("Lokale Daten dieses Kontos werden gelöscht.") },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("account-remove-confirm-${account.accountId}"),
                    onClick = {
                        accountToRemove = null
                        onRemoveAccount(account.accountId)
                    },
                ) { Text("Entfernen") }
            },
            dismissButton = {
                TextButton(onClick = { accountToRemove = null }) { Text("Abbrechen") }
            },
        )
    }

    if (showTransferDialog) {
        val selectedTarget = targets.firstOrNull { it.accountId == selectedTargetId }
        fun targetName(account: AccountCredentials): String =
            account.displayName?.takeIf(String::isNotBlank) ?: account.loginName

        AlertDialog(
            onDismissRequest = { if (!transferBusy) showTransferDialog = false },
            title = { Text("Lokales Profil übertragen?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Alle lokalen Listen, Aufgaben, Unteraufgaben, Anhänge und Erinnerungen werden übertragen. Das lokale Profil und seine Daten werden erst nach einer vollständig erfolgreichen Übertragung entfernt.")
                    Text("Zielprofil", style = MaterialTheme.typography.labelLarge)
                    Box {
                        OutlinedButton(
                            onClick = { targetMenuExpanded = true },
                            enabled = targets.isNotEmpty() && !transferBusy,
                            modifier = Modifier.fillMaxWidth().testTag("account-transfer-target-selector"),
                        ) {
                            Text(selectedTarget?.let(::targetName) ?: "Nextcloud-Profil auswählen")
                        }
                        DropdownMenu(
                            expanded = targetMenuExpanded,
                            onDismissRequest = { targetMenuExpanded = false },
                        ) {
                            targets.forEach { target ->
                                DropdownMenuItem(
                                    modifier = Modifier.testTag("account-transfer-target-option-${target.accountId}"),
                                    text = { Text(targetName(target)) },
                                    onClick = {
                                        selectedTargetId = target.accountId
                                        targetMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                    if (targets.isEmpty()) Text("Kein Nextcloud-Profil gespeichert. Füge zuerst ein Nextcloud-Konto hinzu.")
                    transferError?.let { error ->
                        Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("account-transfer-error"))
                    }
                    if (transferBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text("Übertragung läuft …")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("account-transfer-confirm"),
                    enabled = !transferBusy && selectedTarget != null,
                    onClick = {
                        val targetId = selectedTarget?.accountId ?: return@TextButton
                        transferBusy = true
                        transferError = null
                        scope.launch {
                            try {
                                when (val result = onTransferLocalProfile(targetId)) {
                                    is CompleteProfileTransferResult.Success -> {
                                        showTransferDialog = false
                                        onRemoveAccount(AccountCredentials.LOCAL_ACCOUNT_ID)
                                        Toast.makeText(context, "Lokales Profil vollständig übertragen.", Toast.LENGTH_LONG).show()
                                    }
                                    is CompleteProfileTransferResult.DuplicateListTitle -> {
                                        transferError = "Die Liste „${result.list.name}“ existiert bereits im Zielprofil. Das lokale Profil und alle Daten bleiben erhalten."
                                    }
                                    is CompleteProfileTransferResult.Failure -> {
                                        val listInfo = result.list?.let { "Die Liste „${it.name}“ konnte nicht übertragen werden: " }.orEmpty()
                                        transferError = "$listInfo${result.message} Das lokale Profil und alle Daten bleiben erhalten."
                                    }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                transferError = "Die Übertragung ist fehlgeschlagen: ${failure.message ?: "Unbekannter Fehler"} Das lokale Profil und alle Daten bleiben erhalten."
                            } finally {
                                transferBusy = false
                            }
                        }
                    },
                ) { Text("Übertragen") }
            },
            dismissButton = {
                TextButton(onClick = { showTransferDialog = false }, enabled = !transferBusy) { Text("Abbrechen") }
            },
        )
    }
}
