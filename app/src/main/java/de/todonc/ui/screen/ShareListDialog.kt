package de.todonc.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import de.todonc.data.caldav.Principal
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ShareListDialog(
    list: TaskList,
    shares: List<Share>,
    searchResults: List<Principal>,
    hasDescendants: Boolean,
    isLoading: Boolean = false,
    isSearching: Boolean = false,
    isSaving: Boolean = false,
    error: String? = null,
    onSearch: (String) -> Unit,
    onShare: (Principal, Boolean, Boolean) -> Unit,
    onUnshare: (Share, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember(list.listId) { mutableStateOf("") }
    var selectedPrincipal by remember(list.listId) { mutableStateOf<Principal?>(null) }
    var readOnly by remember(list.listId) { mutableStateOf(true) }
    var recursive by remember(list.listId) { mutableStateOf(hasDescendants) }
    var pendingRemoval by remember(list.listId) { mutableStateOf<Share?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${list.name} teilen") },
        text = {
            Column(
                Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Freigaben", style = MaterialTheme.typography.titleSmall)
                when {
                    isLoading -> CircularProgressIndicator()
                    shares.isEmpty() -> Text("Noch nicht geteilt")
                    else -> LazyColumn(Modifier.heightIn(max = 140.dp)) {
                        items(shares, key = { it.principalHref }) { share ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(share.displayName, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        (if (share.readOnly) "Lesen" else "Bearbeiten") + if (share.accepted) " · angenommen" else " · ausstehend",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = { pendingRemoval = share }, enabled = !isSaving) { Text("Entfernen") }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth().testTag("share-search-field"),
                    value = query,
                    onValueChange = { query = it; selectedPrincipal = null; onSearch(it) },
                    label = { Text("Nextcloud-Benutzer suchen") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
                )
                if (isSearching) CircularProgressIndicator()
                if (query.trim().length >= 2 && searchResults.isEmpty() && !isSearching) {
                    Text("Keine Benutzer gefunden", style = MaterialTheme.typography.bodySmall)
                }
                if (searchResults.isNotEmpty()) {
                    LazyColumn(Modifier.heightIn(max = 130.dp)) {
                        items(searchResults, key = { it.href }) { principal ->
                            val selected = selectedPrincipal?.href == principal.href
                            Column(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .clickable { selectedPrincipal = principal }
                                    .padding(vertical = 7.dp, horizontal = 4.dp)
                                    .then(if (selected) Modifier.testTag("selected-principal") else Modifier),
                            ) {
                                Text(principal.displayName, style = MaterialTheme.typography.bodyMedium)
                                Text(principal.href.substringAfterLast('/').ifBlank { principal.href }, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    listOf("Lesen" to true, "Bearbeiten" to false).forEach { (label, permissionReadOnly) ->
                        val selected = readOnly == permissionReadOnly
                        Text(
                            text = label,
                            modifier = Modifier.weight(1f).padding(vertical = 12.dp).heightIn(min = 48.dp)
                                .testTag(if (permissionReadOnly) "share-read-access" else "share-write-access")
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { readOnly = permissionReadOnly },
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
                if (hasDescendants) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = recursive, onCheckedChange = { recursive = it }, enabled = !isSaving)
                        Text("Auch Unterlisten teilen")
                    }
                }
                Text(
                    "Der Empfänger muss die Einladung in Nextcloud annehmen. Bis dahin ist keine Bearbeitung möglich.",
                    style = MaterialTheme.typography.bodySmall,
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("share-error")) }
                if (isSaving) CircularProgressIndicator()
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selectedPrincipal?.let { onShare(it, readOnly, recursive) } },
                enabled = selectedPrincipal != null && !isSaving,
                modifier = Modifier.testTag("share-submit"),
            ) { Text("Teilen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )

    pendingRemoval?.let { share ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("Freigabe entfernen?") },
            text = { Text("Der Zugriff von ${share.displayName} auf „${list.name}“ wird entzogen.") },
            confirmButton = {
                TextButton(
                    onClick = { onUnshare(share, recursive); pendingRemoval = null },
                    enabled = !isSaving,
                    modifier = Modifier.testTag("confirm-remove-share"),
                ) { Text("Entfernen") }
            },
            dismissButton = { TextButton(onClick = { pendingRemoval = null }) { Text("Abbrechen") } },
        )
    }
}
