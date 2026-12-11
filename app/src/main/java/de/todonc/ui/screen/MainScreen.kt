package de.todonc.ui.screen

import de.todonc.ui.t
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PeopleAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import de.todonc.ui.AppStrings
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.todonc.data.reminder.ReminderScheduler
import de.todonc.data.caldav.Principal
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import de.todonc.ui.component.PullToSync
import de.todonc.ui.list.ListTreeBuilder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class MainUiState(
    val isSyncing: Boolean = false,
    val lastSyncAt: Instant? = null,
    val lastError: String? = null,
    val message: String? = null,
    val isError: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: MainUiState = MainUiState(),
    shareState: ShareDialogState = ShareDialogState(),
    lists: List<TaskList>,
    openTaskCounts: Map<String, Int> = emptyMap(),
    accountName: String,
    accountUrl: String = "",
    onSync: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onAddAccount: () -> Unit = {},
    onManageAccounts: () -> Unit = {},
    onOpenList: (TaskList) -> Unit = {},
    onOpenSmartView: (TaskViewFilter) -> Unit = {},
    onCreateList: (String, String, String?) -> Unit = { _, _, _ -> },
    onRenameList: (String, String) -> Unit = { _, _ -> },
    onSetListColor: (String, String) -> Unit = { _, _ -> },
    onMoveList: (String, String?) -> Unit = { _, _ -> },
    onDeleteList: (String) -> Unit = {},
    onSetListOrder: (String, Int) -> Unit = { _, _ -> },
    onShareList: (TaskList) -> Unit = {},
    onSearchPrincipals: (String) -> Unit = {},
    onShare: (TaskList, Principal, Boolean, Boolean) -> Unit = { _, _, _, _ -> },
    onUnshare: (TaskList, Share, Boolean) -> Unit = { _, _, _ -> },
    selectedListId: String? = null,
    selectedFilter: TaskViewFilter? = null,
    trashCount: Int = 0,
    onOpenTrash: () -> Unit = {},
    localMode: Boolean = false,
) {
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val editableLists = lists.filterNot(TaskList::readOnly)
    var exactAlarmAllowed by remember { mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context)) }
    var accountMenuOpen by remember { mutableStateOf(false) }
    var rootBounds by remember { mutableStateOf(Rect.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    var accountHeaderBounds by remember { mutableStateOf(Rect.Zero) }
    var dialog by remember { mutableStateOf<ListDialog?>(null) }
    var shareDialogList by remember { mutableStateOf<TaskList?>(null) }
    val smartViews = listOf(
        Triple("Mein Tag", Icons.Default.Today, TaskViewFilter.MY_DAY),
        Triple("Aufgaben", Icons.Default.Checklist, TaskViewFilter.TASKS),
        Triple("Geplant", Icons.Default.CalendarMonth, TaskViewFilter.PLANNED),
        Triple("Wichtig", Icons.Default.Star, TaskViewFilter.IMPORTANT),
    )
    LaunchedEffect(state.message) {
        state.message?.let { snackbar.showSnackbar(AppStrings.translate(it)) }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAlarmAllowed = ReminderScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    BackHandler(enabled = accountMenuOpen) { accountMenuOpen = false }

    val tree = ListTreeBuilder.build(editableLists)
    val lastSync = state.lastSyncAt ?: lists.mapNotNull(TaskList::lastSyncAt).maxOrNull()
    Box(
        Modifier.fillMaxSize().testTag("main-screen-root")
            .onGloballyPositioned {
                rootBounds = it.boundsInWindow()
                rootSize = it.size
            },
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).navigationBarsPadding()) {
                PullToSync(onSync = onSync, modifier = Modifier.weight(1f), enabled = !localMode) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("list-tree"),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                    item(key = "account-header") {
                        AccountHeader(
                            name = accountName,
                            url = accountUrl,
                            expanded = accountMenuOpen,
                            onToggleAccountMenu = { accountMenuOpen = !accountMenuOpen },
                            onCloseAccountMenu = { accountMenuOpen = false },
                            onOpenSearch = onOpenSearch,
                            onBoundsChanged = { accountHeaderBounds = it },
                        )
                    }
                    items(smartViews, key = { it.third.name }) { (label, icon, filter) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .background(
                                    if (selectedFilter == filter) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                    } else {
                                        Color.Transparent
                                    },
                                )
                                .clickable { onOpenSmartView(filter) }
                                .padding(horizontal = 16.dp)
                                .testTag("smart-view-${filter.name}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Icon(icon, contentDescription = t(label), tint = MaterialTheme.colorScheme.primary)
                            de.todonc.ui.Text(label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    if (!exactAlarmAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        item(key = "alarm-warning") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                de.todonc.ui.Text("Erinnerungen können sich ohne exakte Alarme verzögern.", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = {
                                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                    context.startActivity(intent)
                                }) { de.todonc.ui.Text("Einstellungen") }
                            }
                        }
                    }
                    item(key = "lists-header") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            de.todonc.ui.Text("Listen", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            TextButton(onClick = { dialog = ListDialog.Create }) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                de.todonc.ui.Text("Neue Liste")
                            }
                        }
                    }
                    if (editableLists.isEmpty()) {
                        item(key = "no-lists") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                de.todonc.ui.Text("Noch keine Listen", style = MaterialTheme.typography.titleMedium)
                                de.todonc.ui.Text(if (localMode) "Erstelle eine Liste, um lokal gespeicherte Aufgaben anzulegen." else "Deine Nextcloud-Listen erscheinen hier nach der Synchronisierung.")
                            }
                        }
                    } else {
                        items(tree, key = { it.list.listId }) { item ->
                            ListTreeItemRow(
                                item = item,
                                openTaskCounts = openTaskCounts,
                                selectedListId = selectedListId,
                                onOpenList = onOpenList,
                            )
                        }
                    }
                    }
                }
                TrashEntryRow(
                    count = trashCount,
                    onClick = onOpenTrash,
                )
                if (localMode) {
                    de.todonc.ui.Text("Nur lokal gespeichert · keine Synchronisierung", modifier = Modifier.fillMaxWidth().padding(12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else SyncStatus(state.copy(lastSyncAt = lastSync))
            }
        }
        if (rootSize.height > 0 && accountHeaderBounds.height > 0f) {
            val density = LocalDensity.current
            val overlayLeft = (accountHeaderBounds.left - rootBounds.left).toInt()
            val overlayTop = (accountHeaderBounds.bottom - rootBounds.top).toInt()
            val overlayHeight = (rootSize.height - overlayTop).coerceAtLeast(0)
            val overlayWidth = accountHeaderBounds.width.toInt().coerceAtLeast(0)
            AccountMenuOverlay(
                visible = accountMenuOpen,
                modifier = Modifier.offset { IntOffset(overlayLeft, overlayTop) }
                    .size(
                        with(density) { overlayWidth.toDp() },
                        with(density) { overlayHeight.toDp() },
                    ),
                onAddAccount = { accountMenuOpen = false; onAddAccount() },
                onManageAccounts = { accountMenuOpen = false; onManageAccounts() },
                onOpenSettings = { accountMenuOpen = false; onOpenSettings() },
            )
        }
    }

    dialog?.let { active ->
        ListManagementDialog(
            dialog = active,
            lists = lists,
            onDismiss = { dialog = null },
            onCreate = { name, color, parent -> dialog = null; onCreateList(name, color, parent) },
            onRename = { list, name -> dialog = null; onRenameList(list.listId, name) },
            onColor = { list, color -> dialog = null; onSetListColor(list.listId, color) },
            onMove = { list, parent -> dialog = null; onMoveList(list.listId, parent) },
            onDelete = { list -> dialog = null; onDeleteList(list.listId) },
            localMode = localMode,
        )
    }
    shareDialogList?.let { list ->
        ShareListDialog(
            list = list,
            shares = shareState.shares,
            searchResults = shareState.searchResults,
            hasDescendants = lists.hasDescendants(list),
            isLoading = shareState.isLoading,
            isSearching = shareState.isSearching,
            isSaving = shareState.isSaving,
            error = shareState.error,
            onSearch = onSearchPrincipals,
            onShare = { principal, readOnly, recursive -> onShare(list, principal, readOnly, recursive) },
            onUnshare = { share, recursive -> onUnshare(list, share, recursive) },
            onDismiss = { shareDialogList = null },
        )
    }
}

@Composable
private fun AccountMenuOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.testTag("account-menu-overlay"),
        enter = expandVertically(expandFrom = Alignment.Top, animationSpec = tween(250)) +
            slideInVertically(animationSpec = tween(250)) { -it },
        exit = shrinkVertically(shrinkTowards = Alignment.Top, animationSpec = tween(220)) +
            slideOutVertically(animationSpec = tween(220)) { -it },
    ) {
        AccountMenu(
            modifier = Modifier.fillMaxSize(),
            onAddAccount = onAddAccount,
            onManageAccounts = onManageAccounts,
            onOpenSettings = onOpenSettings,
        )
    }
}

private fun List<TaskList>.hasDescendants(list: TaskList): Boolean {
    val ancestors = mutableSetOf(list.listId)
    var changed: Boolean
    do {
        changed = filter { it.parentListId in ancestors }.map(TaskList::listId).any(ancestors::add)
    } while (changed)
    return ancestors.size > 1
}

@Composable
private fun ListTreeItemRow(
    item: de.todonc.ui.list.ListTreeItem,
    openTaskCounts: Map<String, Int>,
    selectedListId: String?,
    onOpenList: (TaskList) -> Unit,
) {
    val color = runCatching { Color(android.graphics.Color.parseColor(item.list.color)) }
        .getOrDefault(MaterialTheme.colorScheme.primary)
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 60.dp)
            .background(
                if (selectedListId == item.list.listId) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    Color.Transparent
                },
            )
            .clickable { onOpenList(item.list) }
            .padding(start = (16 + item.depth * 20).dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Default.Checklist, contentDescription = null, tint = color)
        de.todonc.ui.Text(item.list.name, modifier = Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyLarge)
        if (item.list.shared) {
            Icon(Icons.Default.PeopleAlt, contentDescription = t("Geteilt"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        openTaskCounts[item.list.listId]?.takeIf { it > 0 }?.let { count ->
            de.todonc.ui.Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TrashEntryRow(count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp)
            .testTag("trash-entry"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        de.todonc.ui.Text("Papierkorb", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (count > 0) {
            de.todonc.ui.Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal sealed interface ListDialog {
    data object Create : ListDialog
    data class Rename(val list: TaskList) : ListDialog
    data class Color(val list: TaskList) : ListDialog
    data class Move(val list: TaskList) : ListDialog
    data class Delete(val list: TaskList) : ListDialog
}

@Composable
internal fun ListManagementDialog(
    dialog: ListDialog,
    lists: List<TaskList>,
    onDismiss: () -> Unit,
    onCreate: (String, String, String?) -> Unit,
    onRename: (TaskList, String) -> Unit,
    onColor: (TaskList, String) -> Unit,
    onMove: (TaskList, String?) -> Unit,
    onDelete: (TaskList) -> Unit,
    localMode: Boolean = false,
) {
    if (dialog is ListDialog.Delete) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Liste löschen?") },
            text = { Text(if (localMode) "„${dialog.list.name}“ wird lokal gelöscht und in den Papierkorb verschoben. Aufgaben in dieser Liste werden ebenfalls entfernt." else "„${dialog.list.name}“ wird aus Nextcloud gelöscht und in den Nextcloud-Papierkorb verschoben. Aufgaben in dieser Liste werden ebenfalls entfernt.") },
            confirmButton = { TextButton(onClick = { onDelete(dialog.list) }) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
        )
        return
    }

    val list = when (dialog) {
        is ListDialog.Rename -> dialog.list
        is ListDialog.Color -> dialog.list
        is ListDialog.Move -> dialog.list
        else -> null
    }
    var name by remember(dialog) { mutableStateOf((dialog as? ListDialog.Rename)?.list?.name.orEmpty()) }
    var color by remember(dialog) { mutableStateOf(when (dialog) { is ListDialog.Color -> dialog.list.color; else -> "#3366FF" }) }
    var parentId by remember(dialog) { mutableStateOf((dialog as? ListDialog.Move)?.list?.parentListId) }
    var parentMenu by remember { mutableStateOf(false) }
    val choosingParent = dialog is ListDialog.Move
    val availableParents = lists.filter { it.listId != list?.listId && !it.readOnly }
    val title = when (dialog) {
        ListDialog.Create -> "Neue Liste"
        is ListDialog.Rename -> "Liste umbenennen"
        is ListDialog.Color -> "Listenfarbe ändern"
        is ListDialog.Move -> "Liste verschieben"
        is ListDialog.Delete -> "Liste löschen"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dialog == ListDialog.Create || dialog is ListDialog.Rename) {
                    OutlinedTextField(
                        modifier = Modifier.testTag("list-name-field"),
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
                    )
                }
                if (dialog == ListDialog.Create || dialog is ListDialog.Color) {
                    ListColorPicker(selected = color, onSelect = { color = it })
                }
                if (choosingParent) {
                    Box {
                        TextButton(onClick = { parentMenu = true }) {
                            Text("Elternliste: ${lists.firstOrNull { it.listId == parentId }?.name ?: "Keine"} ▾")
                        }
                        DropdownMenu(expanded = parentMenu, onDismissRequest = { parentMenu = false }) {
                            DropdownMenuItem(text = { Text("Keine (oberste Ebene)") }, onClick = { parentId = null; parentMenu = false })
                            availableParents.forEach { parent ->
                                DropdownMenuItem(text = { Text(parent.name) }, onClick = { parentId = parent.listId; parentMenu = false })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (dialog) {
                    ListDialog.Create -> onCreate(name, color, null)
                    is ListDialog.Rename -> onRename(dialog.list, name)
                    is ListDialog.Color -> onColor(dialog.list, color)
                    is ListDialog.Move -> onMove(dialog.list, parentId)
                    is ListDialog.Delete -> Unit
                }
            }) { Text(if (dialog == ListDialog.Create) "Anlegen" else "Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
fun ListColorPicker(selected: String, onSelect: (String) -> Unit) {
    val palette = listOf("#3366FF", "#E91E63", "#4CAF50", "#FF9800", "#9C27B0", "#00BCD4", "#795548", "#607D8B")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Farbe", style = MaterialTheme.typography.labelLarge)
        palette.chunked(4).forEach { rowColors ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                rowColors.forEach { hex ->
                    val swatch = Color(android.graphics.Color.parseColor(hex))
                    val isSelected = selected.equals(hex, ignoreCase = true)
                    val checkColor = if (swatch.luminance() > 0.5f) Color.Black else Color.White
                    val colorDescription = AppStrings.translate("Farbe $hex")
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.7f),
                                shape = CircleShape,
                            )
                            .semantics {
                                contentDescription = colorDescription
                                role = Role.RadioButton
                                this.selected = isSelected
                            }
                            .clickable(role = Role.RadioButton) { onSelect(hex) }
                            .testTag("list-color-$hex"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(Icons.Default.Check, contentDescription = null, tint = checkColor, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatus(state: MainUiState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        if (state.isSyncing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Synchronisierung läuft …")
            }
        }
        state.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.lastSyncAt?.let { Text("Zuletzt synchronisiert: ${it.formatForUi()}", style = MaterialTheme.typography.bodySmall) }
        if (!state.isSyncing && state.lastError == null && state.lastSyncAt == null && state.message == null) {
            Text("Noch nicht synchronisiert", style = MaterialTheme.typography.bodySmall)
        }
        state.message?.let {
            Text(it, color = if (state.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun Instant.formatForUi(): String = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    .withZone(ZoneId.systemDefault()).format(this)
