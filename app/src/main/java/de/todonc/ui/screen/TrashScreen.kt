package de.todonc.ui.screen

import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.todonc.data.repo.TrashGroup
import de.todonc.domain.model.Task
import de.todonc.ui.t
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun TrashScreen(
    state: TrashUiState,
    retentionDays: Int,
    events: TrashUiState? = null,
    onEventsShown: () -> Unit = {},
    onBack: () -> Unit,
    onRestore: (Task) -> Unit,
    onDeletePermanently: (Task) -> Unit,
    onRestoreGroup: (String) -> Unit = {},
    onDeleteGroupPermanently: (String) -> Unit = {},
    showAllProfiles: Boolean = state.showAllProfiles,
    onShowAllProfilesChange: (Boolean) -> Unit = {},
    onRestoreFromProfile: (Task, String) -> Unit = { _, _ -> },
    onDeleteFromProfile: (Task, String) -> Unit = { _, _ -> },
    onRestoreGroupFromProfile: (String, String) -> Unit = { _, _ -> },
    onDeleteGroupFromProfile: (String, String) -> Unit = { _, _ -> },
) {
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf<Task?>(null) }
    var pendingDeleteProfileId by remember { mutableStateOf("") }
    var confirmDeleteGroup by remember { mutableStateOf<TrashGroup?>(null) }
    var expandedGroups by rememberSaveable { mutableStateOf<Map<String, Boolean>>(emptyMap()) }

    LaunchedEffect(events?.message) {
        events?.message?.let {
            snackbar.showSnackbar(it)
            onEventsShown()
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(it) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { de.todonc.ui.Text("Papierkorb") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Zurück"))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag("trash-list"),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
        ) {
            item("trash-intro") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            de.todonc.ui.Text("Alle Profile anzeigen", style = MaterialTheme.typography.bodyLarge)
                            de.todonc.ui.Text(
                                "Diese Auswahl gilt nur für die aktuelle Sitzung.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = showAllProfiles,
                            onCheckedChange = onShowAllProfilesChange,
                            modifier = Modifier.testTag("trash-show-all"),
                        )
                    }
                    de.todonc.ui.Text(
                        "Gelöschte Aufgaben bleiben hier ${if (retentionDays == 1) "1 Tag" else "$retentionDays Tage"} lang gruppiert nach Liste erhalten.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    de.todonc.ui.Text(
                        "Nach links wischen oder das Papierkorb-Symbol verwenden, um endgültig zu löschen.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (state.groups.isEmpty()) {
                item("trash-empty") {
                    Column(
                        Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        de.todonc.ui.Text("Der Papierkorb ist leer.")
                    }
                }
            } else {
                state.groups.forEach { group ->
                    item("trash-group-${group.profileId}-${group.listId}") {
                        TrashGroupHeader(
                            group = group,
                            showProfile = showAllProfiles && state.groups.map { it.profileId }.distinct().size > 1,
                            expanded = expandedGroups["${group.profileId}:${group.listId}"] ?: true,
                            onToggleExpanded = {
                                val key = "${group.profileId}:${group.listId}"
                                expandedGroups = expandedGroups + (key to !(expandedGroups[key] ?: true))
                            },
                            onRestoreGroup = {
                                if (group.profileId.isBlank()) onRestoreGroup(group.listId)
                                else onRestoreGroupFromProfile(group.listId, group.profileId)
                            },
                            onRequestDeleteGroup = { confirmDeleteGroup = group },
                        )
                    }
                    if (expandedGroups["${group.profileId}:${group.listId}"] ?: true) {
                        items(group.tasks, key = { "${group.profileId}:${it.uid}" }) { task ->
                            TrashTaskRow(
                                task = task,
                                profileId = group.profileId,
                                onRestore = {
                                    if (group.profileId.isBlank()) onRestore(task)
                                    else onRestoreFromProfile(task, group.profileId)
                                },
                                onRequestDelete = {
                                    confirmDelete = task
                                    pendingDeleteProfileId = group.profileId
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    confirmDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { de.todonc.ui.Text("Endgültig löschen?") },
            text = { de.todonc.ui.Text("„${task.title}“ wird dauerhaft aus dem Papierkorb entfernt. Das kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    if (pendingDeleteProfileId.isBlank()) onDeletePermanently(task)
                    else onDeleteFromProfile(task, pendingDeleteProfileId)
                }) { de.todonc.ui.Text("Endgültig löschen") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { de.todonc.ui.Text("Abbrechen") }
            },
        )
    }

    confirmDeleteGroup?.let { group ->
        AlertDialog(
            onDismissRequest = { confirmDeleteGroup = null },
            title = { de.todonc.ui.Text("Liste endgültig löschen?") },
            text = { de.todonc.ui.Text("„${group.listName}“ und alle Aufgaben im Papierkorb werden dauerhaft entfernt. Das kann nicht rückgängig gemacht werden.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteGroup = null
                    if (group.profileId.isBlank()) onDeleteGroupPermanently(group.listId)
                    else onDeleteGroupFromProfile(group.listId, group.profileId)
                }) { de.todonc.ui.Text("Endgültig löschen") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteGroup = null }) { de.todonc.ui.Text("Abbrechen") }
            },
        )
    }
}

@Composable
private fun TrashGroupHeader(
    group: TrashGroup,
    showProfile: Boolean,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onRestoreGroup: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onToggleExpanded)
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowRight,
            contentDescription = if (expanded) "Gruppe einklappen" else "Gruppe ausklappen",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            de.todonc.ui.Text(
                group.listName,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            if (showProfile && group.profileName.isNotBlank()) {
                de.todonc.ui.Text(
                    group.profileName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        de.todonc.ui.Text(
            "${group.tasks.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (group.isDeletedList) {
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag("trash-group-actions-${group.listId}"),
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Aktionen für ${group.listName}")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { de.todonc.ui.Text("Liste wiederherstellen") },
                        onClick = { menuExpanded = false; onRestoreGroup() },
                    )
                    DropdownMenuItem(
                        text = { de.todonc.ui.Text("Endgültig löschen") },
                        onClick = { menuExpanded = false; onRequestDeleteGroup() },
                    )
                }
            }
        }
    }
}

@Composable
private fun TrashTaskRow(
    task: Task,
    profileId: String,
    onRestore: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val currentOnRequestDelete by rememberUpdatedState(onRequestDelete)
    val scope = rememberCoroutineScope()
    val rowWidth = remember(task.uid) { mutableIntStateOf(0) }
    var offsetX by remember(task.uid) { mutableFloatStateOf(0f) }
    var settling by remember(task.uid) { mutableStateOf(false) }

    Box(
        Modifier.fillMaxWidth()
            .testTag("trash-task-${task.uid}${profileId.takeIf(String::isNotBlank)?.let { "-$it" }.orEmpty()}")
            .onSizeChanged { rowWidth.intValue = it.width },
    ) {
        SwipeDeleteRevealBackground(
            offsetX = offsetX,
            rowWidth = rowWidth.intValue,
            testTag = "trash-delete-strip-${task.uid}${profileId.takeIf(String::isNotBlank)?.let { "-$it" }.orEmpty()}",
            modifier = Modifier.align(Alignment.CenterEnd),
        )
        Row(
            Modifier.fillMaxWidth()
                .offset { IntOffset(offsetX.roundToInt(), 0) }
                .background(MaterialTheme.colorScheme.surface)
                .heightIn(min = 64.dp)
                .pointerInput(task.uid, rowWidth.intValue) {
                    val width = rowWidth.intValue
                    if (width <= 0) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (settling) return@awaitEachGesture
                        var slop = 0f
                        val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                            slop = change.position.x - down.position.x
                            change.consume()
                        } ?: return@awaitEachGesture
                        offsetX = (offsetX + slop).coerceIn(-width.toFloat(), 0f)
                        val completed = horizontalDrag(dragStart.id) { change ->
                            offsetX = (offsetX + change.positionChange().x).coerceIn(-width.toFloat(), 0f)
                            change.consume()
                        }
                        if (completed && shouldDeleteSwipe(offsetX, width)) {
                            settling = true
                            scope.launch {
                                animate(offsetX, 0f) { value, _ -> offsetX = value }
                                settling = false
                                currentOnRequestDelete()
                            }
                        } else {
                            settling = true
                            scope.launch {
                                animate(offsetX, 0f) { value, _ -> offsetX = value }
                                settling = false
                            }
                        }
                    }
                }
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f)) {
                de.todonc.ui.Text(
                    task.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                )
                task.deletedAt?.let {
                    de.todonc.ui.Text(
                        "Gelöscht: ${it.formatTrashDate()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            IconButton(
                onClick = onRestore,
                modifier = Modifier.testTag("trash-restore-${task.uid}${profileId.takeIf(String::isNotBlank)?.let { "-$it" }.orEmpty()}"),
            ) {
                Icon(Icons.Default.Restore, contentDescription = t("Wiederherstellen"))
            }
            IconButton(
                onClick = onRequestDelete,
                modifier = Modifier.testTag("trash-delete-${task.uid}${profileId.takeIf(String::isNotBlank)?.let { "-$it" }.orEmpty()}"),
            ) {
                Icon(Icons.Default.Delete, contentDescription = t("Endgültig löschen"))
            }
        }
    }
}

private fun java.time.Instant.formatTrashDate(): String =
    java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
        .withZone(java.time.ZoneId.systemDefault())
        .format(this)
