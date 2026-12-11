package de.todonc.ui.screen

import de.todonc.ui.t
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import de.todonc.ui.AppStrings
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import de.todonc.data.caldav.Principal
import de.todonc.data.security.StoredAccount
import de.todonc.data.transfer.TransferResult
import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Share
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.ui.component.PullToSync
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private enum class ListSort { MANUAL, DUE, PRIORITY, TITLE }
private enum class MoveCopy { MOVE, COPY }
private val DeleteSwipeRed = Color(0xFFD32F2F)

internal fun shouldDeleteSwipe(offsetPx: Float, widthPx: Int): Boolean =
    widthPx > 0 && kotlin.math.abs(offsetPx) >= widthPx * 0.5f

internal fun revealedSwipeWidth(offsetX: Float, width: Int): Float =
    (-offsetX).coerceIn(0f, width.coerceAtLeast(0).toFloat())

@Composable
internal fun SwipeDeleteRevealBackground(
    offsetX: Float,
    rowWidth: Int,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val revealedWidth = revealedSwipeWidth(offsetX, rowWidth)
    Box(
        modifier
            .fillMaxHeight()
            .width(with(LocalDensity.current) { revealedWidth.toDp() })
            .clip(RoundedCornerShape(14.dp))
            .background(DeleteSwipeRed)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        if (revealedWidth >= with(LocalDensity.current) { 40.dp.toPx() }) {
            Icon(Icons.Default.Delete, contentDescription = t("Aufgabe löschen"), tint = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TaskListScreen(
    state: TaskListUiState,
    onBack: () -> Unit,
    showBack: Boolean = true,
    showAddFab: Boolean = true,
    onCreateTask: (String) -> Unit,
    onOpenTask: (Task) -> Unit,
    onComplete: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit,
    onUndoDelete: () -> Unit,
    onReorderAll: (List<String>) -> Unit = {},
    onToggleImportant: (Task) -> Unit = {},
    onSetDue: (List<Task>, Due?) -> Unit = { _, _ -> },
    onSetImportant: (List<Task>) -> Unit = {},
    onMoveTasks: (List<Task>, String) -> Unit = { _, _ -> },
    onCopyTasks: (List<Task>, String) -> Unit = { _, _ -> },
    onDeleteTasks: (List<Task>) -> Unit = {},
    onToggleMyDayMany: (List<Task>, Boolean) -> Unit = { _, _ -> },
    onSearchPrincipals: (String) -> Unit = {},
    onSharePerson: (Principal, Boolean) -> Unit = { _, _ -> },
    onUnsharePerson: (Share) -> Unit = {},
    onLeaveList: () -> Unit = {},
    onRenameList: (String) -> Unit = {},
    onSetColor: (String) -> Unit = {},
    onDeleteList: () -> Unit = {},
    onPrintList: () -> Unit = {},
    onSync: () -> Unit = {},
    onQuickAddTask: suspend (String, Due?, Reminder?, String?) -> Boolean = { _, _, _, _ -> false },
    onQuickAddRequested: (() -> Unit)? = null,
    showQuickAddTimingOptions: Boolean? = null,
    localMode: Boolean = false,
    transferTargets: List<StoredAccount> = emptyList(),
    onTransferList: suspend (String, String, String, Boolean) -> TransferResult = { _, _, _, _ ->
        TransferResult.Failure("Listenübertragung ist nicht verfügbar.")
    },
    onTransferComplete: (Boolean) -> Unit = {},
) {
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var completedExpanded by remember(state.title) { mutableStateOf(true) }
    val listState = rememberLazyListState()
    var listMenu by remember { mutableStateOf(false) }
    var sortSheet by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(ListSort.MANUAL) }
    var sortAscending by remember { mutableStateOf(true) }
    var colorSheet by remember { mutableStateOf(false) }
    var membersSheet by remember { mutableStateOf(false) }
    var moveCopySheet by remember { mutableStateOf<MoveCopy?>(null) }
    var dateMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var datePicker by remember { mutableStateOf(false) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var confirmListDelete by remember { mutableStateOf(false) }
    var composerOpen by remember { mutableStateOf(false) }
    val list = state.list
    var renameListDialog by remember { mutableStateOf(false) }
    var renamedListName by remember(list?.listId, list?.name) { mutableStateOf(list?.name.orEmpty()) }
    var transferDialog by remember { mutableStateOf(false) }
    var duplicateRenameDialog by remember { mutableStateOf(false) }
    var transferTitle by remember(list?.listId, list?.name) { mutableStateOf(list?.name.orEmpty()) }
    var collisionTitle by remember(list?.listId, list?.name) { mutableStateOf(list?.name.orEmpty()) }
    var transferTargetId by remember(list?.listId) {
        mutableStateOf(transferTargets.firstOrNull { !it.credentials.isLocal }?.id.orEmpty())
    }
    var deleteTransferSource by remember { mutableStateOf(true) }
    var targetSelectorExpanded by remember { mutableStateOf(false) }
    var transferBusy by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val transferScope = rememberCoroutineScope()
    val context = LocalContext.current
    var deleteGeneration by remember(list?.listId) { mutableIntStateOf(0) }
    fun showUndoSnackbar(message: String) {
        snackbarScope.launch {
            val result = snackbar.showSnackbar(
                message = AppStrings.translate(message),
                actionLabel = AppStrings.translate("Rückgängig"),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onUndoDelete()
        }
    }
    val allTasks = state.activeTasks + state.completedTasks
    val selectedTasks = allTasks.filter { it.uid in selected }
    val canWriteList = list != null && !list.readOnly
    val availableTransferTargets = transferTargets.filterNot { it.credentials.isLocal }
    val allInMyDay = selectedTasks.isNotEmpty() && selectedTasks.all { it.uid in state.myDayTaskUids }
    val sortedActive = sortTasks(state.activeTasks, sort, sortAscending)
    val sortedCompleted = sortTasks(state.completedTasks, sort, sortAscending)

    fun submitTransfer(title: String) {
        val sourceListId = list?.listId ?: return
        if (transferTargetId.isBlank() || transferBusy) return
        transferScope.launch {
            transferBusy = true
            when (val result = onTransferList(sourceListId, transferTargetId, title.trim(), deleteTransferSource)) {
                is TransferResult.Success -> {
                    transferDialog = false
                    duplicateRenameDialog = false
                    if (deleteTransferSource) {
                        android.widget.Toast.makeText(
                            context,
                            AppStrings.translate("Liste erfolgreich übertragen."),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                        onTransferComplete(true)
                    } else {
                        snackbar.showSnackbar(AppStrings.translate("Liste erfolgreich übertragen."))
                    }
                }
                is TransferResult.DuplicateListTitle -> {
                    transferDialog = false
                    collisionTitle = title.trim()
                    duplicateRenameDialog = true
                }
                is TransferResult.Failure -> {
                    transferDialog = false
                    duplicateRenameDialog = false
                    snackbar.showSnackbar(AppStrings.translate("Übertragung fehlgeschlagen: ${result.message}"))
                }
            }
            transferBusy = false
        }
    }
    var manualOrder by remember(list?.listId) { mutableStateOf<List<Task>>(emptyList()) }
    val reorderableState = rememberReorderableLazyListState(listState) { from, to ->
        if (sort == ListSort.MANUAL) {
            val currentOrder = manualOrder.ifEmpty { sortedActive }
            manualOrder = moveTaskOrder(currentOrder, from.index, to.index)
        }
    }
    LaunchedEffect(sortedActive, reorderableState.isAnyItemDragging) {
        if (!reorderableState.isAnyItemDragging) manualOrder = sortedActive
    }
    val displayActive = displayTaskOrder(sortedActive, manualOrder, sort == ListSort.MANUAL)
    val latestDisplayActive = rememberUpdatedState(displayActive)
    LaunchedEffect(state.myDayError) {
        state.myDayError?.let { snackbar.showSnackbar(AppStrings.translate(it)) }
    }
    LaunchedEffect(state.quickAddError) {
        state.quickAddError?.let { snackbar.showSnackbar(AppStrings.translate(it)) }
    }

    Scaffold(
        topBar = {
            if (selected.isNotEmpty()) {
                SelectionTopBar(
                    count = selected.size,
                    dateMenu = dateMenu,
                    onDateMenu = { dateMenu = it },
                    moreMenu = moreMenu,
                    onMoreMenu = { moreMenu = it },
                    onClear = { selected = emptySet() },
                    onToday = { onSetDue(selectedTasks, Due.AllDay(LocalDate.now())); selected = emptySet() },
                    onTomorrow = { onSetDue(selectedTasks, Due.AllDay(LocalDate.now().plusDays(1))); selected = emptySet() },
                    onNextWeek = { onSetDue(selectedTasks, Due.AllDay(nextWeek())); selected = emptySet() },
                    onNoDue = { onSetDue(selectedTasks, null); selected = emptySet() },
                    onPickDate = { dateMenu = false; datePicker = true },
                    onMyDay = { onToggleMyDayMany(selectedTasks, !allInMyDay); selected = emptySet() },
                    onImportant = { onSetImportant(selectedTasks); selected = emptySet() },
                    onMove = { moreMenu = false; moveCopySheet = MoveCopy.MOVE },
                    onCopy = { moreMenu = false; moveCopySheet = MoveCopy.COPY },
                    onDelete = { moreMenu = false; confirmBulkDelete = true },
                )
            } else {
                ListHeader(
                    title = list?.name ?: state.title,
                    color = list?.color,
                    shareCount = list?.memberCount ?: state.shares.size,
                    hasList = list != null,
                    canManage = canWriteList,
                    canDelete = state.isOwner,
                    menuOpen = listMenu,
                    onMenuOpen = { listMenu = it },
                    onBack = onBack,
                    showBack = showBack,
                    allowSharing = !localMode,
                    onMembers = { membersSheet = true },
                    onRename = { renamedListName = list?.name.orEmpty(); renameListDialog = true },
                    onSort = { listMenu = false; sortSheet = true },
                    onColor = { listMenu = false; colorSheet = true },
                    onPrint = { listMenu = false; onPrintList() },
                    onDelete = { listMenu = false; confirmListDelete = true },
                    allowTransfer = localMode,
                    onTransfer = {
                        transferTitle = list?.name.orEmpty()
                        transferTargetId = availableTransferTargets.firstOrNull()?.id.orEmpty()
                        deleteTransferSource = true
                        transferDialog = true
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (composerOpen && onQuickAddRequested == null) {
                QuickAddTaskComposer(
                    onDismiss = { composerOpen = false },
                    onAdd = onQuickAddTask,
                    modifier = Modifier.imePadding(),
                    showTimingOptions = showQuickAddTimingOptions,
                )
            }
        },
        floatingActionButton = {
            if (showAddFab && !composerOpen && (canWriteList || (list == null && state.lists.any { !it.readOnly }))) {
                AddTaskFab(
                    onClick = {
                        if (onQuickAddRequested != null) onQuickAddRequested()
                        else composerOpen = true
                    },
                )
            }
        },
    ) { padding ->
        PullToSync(onSync = onSync, enabled = !localMode && !reorderableState.isAnyItemDragging) {
            Column(Modifier.fillMaxSize().padding(padding)) {
            if (sort != ListSort.MANUAL) {
                SortBar(
                    sort = sort,
                    ascending = sortAscending,
                    onToggleDirection = { sortAscending = !sortAscending },
                    onClear = { sort = ListSort.MANUAL; sortAscending = true },
                )
            }
            if (state.activeTasks.isEmpty() && state.completedTasks.isEmpty()) {
                EmptyTasks(
                    modifier = Modifier.weight(1f),
                    message = if (state.filter == TaskViewFilter.MY_DAY) "Für heute ist noch nichts geplant" else "Keine offenen Aufgaben",
                    canWrite = canWriteList,
                    onCreate = {
                        if (onQuickAddRequested != null) onQuickAddRequested()
                        else composerOpen = true
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState,
                ) {
                    itemsIndexed(displayActive, key = { _, task -> task.uid }) { index, task ->
                        val taskCanWrite = state.lists.firstOrNull { it.listId == task.listId }
                            ?.let { !it.readOnly && !it.isMyDay } == true
                        val draggable = sort == ListSort.MANUAL && taskCanWrite
                        ReorderableItem(reorderableState, key = task.uid, enabled = draggable) { isDragging ->
                            TaskRowWithOptionalSwipe(
                                task = task,
                                selected = task.uid in selected,
                                canWrite = taskCanWrite,
                                canSwipe = taskCanWrite,
                                stepCount = state.stepCounts[task.uid] ?: 0,
                                stepCompletedCount = state.stepCompletedCounts[task.uid] ?: 0,
                                position = index,
                                dragging = isDragging,
                                modifier = Modifier.longPressDraggableHandle(
                                    enabled = draggable,
                                    onDragStarted = { selected = setOf(task.uid) },
                                    onDragStopped = { onReorderAll(latestDisplayActive.value.map(Task::uid)) },
                                ),
                                onClick = {
                                    if (selected.isNotEmpty()) {
                                        selected = if (task.uid in selected) selected - task.uid else selected + task.uid
                                    } else onOpenTask(task)
                                },
                                onLongClick = if (draggable) null else ({ selected = setOf(task.uid) }),
                                onComplete = { onComplete(task, !task.isCompleted) },
                                onToggleImportant = { if (taskCanWrite) onToggleImportant(task) },
                                onDelete = { onDelete(task); deleteGeneration++ },
                                deleteGeneration = deleteGeneration,
                                onShowUndoSnackbar = ::showUndoSnackbar,
                            )
                        }
                    }
                    if (state.completedTasks.isNotEmpty()) {
                        item {
                            Row(
                                Modifier.fillMaxWidth().clickable { completedExpanded = !completedExpanded }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Erledigt", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                Text("${state.completedTasks.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Icon(
                                    if (completedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (completedExpanded) t("Erledigte ausblenden") else t("Erledigte anzeigen"),
                                )
                            }
                        }
                        if (completedExpanded) {
                            itemsIndexed(sortedCompleted, key = { _, task -> "done-${task.uid}" }) { index, task ->
                                val taskCanWrite = state.lists.firstOrNull { it.listId == task.listId }
                                    ?.let { !it.readOnly && !it.isMyDay } == true
                                TaskRowWithOptionalSwipe(
                                    task = task,
                                    selected = task.uid in selected,
                                    canWrite = taskCanWrite,
                                    canSwipe = taskCanWrite,
                                    stepCount = state.stepCounts[task.uid] ?: 0,
                                    stepCompletedCount = state.stepCompletedCounts[task.uid] ?: 0,
                                    position = index,
                                    onClick = {
                                        if (selected.isNotEmpty()) {
                                            selected = if (task.uid in selected) selected - task.uid else selected + task.uid
                                        } else onOpenTask(task)
                                    },
                                    onLongClick = { selected = setOf(task.uid) },
                                    onComplete = { onComplete(task, !task.isCompleted) },
                                    onToggleImportant = { if (taskCanWrite) onToggleImportant(task) },
                                    onDelete = { onDelete(task); deleteGeneration++ },
                                    deleteGeneration = deleteGeneration,
                                    onShowUndoSnackbar = ::showUndoSnackbar,
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
            }
        }
    }

    if (sortSheet) {
        SimpleBottomSheet(title = "Sortieren", onDismiss = { sortSheet = false }) {
            ListSort.entries.forEach { option ->
                SheetRow(
                    label = when (option) {
                        ListSort.MANUAL -> "Manuell"
                        ListSort.DUE -> "Fälligkeitsdatum"
                        ListSort.PRIORITY -> "Wichtigkeit"
                        ListSort.TITLE -> "Titel A–Z"
                    },
                    selected = sort == option,
                    onClick = { sort = option; sortAscending = true; sortSheet = false },
                )
            }
        }
    }
    if (colorSheet && list != null) {
        val colors = listOf("#3366FF", "#E91E63", "#4CAF50", "#FF9800", "#9C27B0", "#00BCD4", "#795548", "#607D8B")
        SimpleBottomSheet(title = "Listenfarbe", onDismiss = { colorSheet = false }) {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                colors.forEach { hex ->
                    val color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(MaterialTheme.colorScheme.primary)
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(color)
                            .clickable { onSetColor(hex); colorSheet = false }
                            .testTag("list-color-$hex"),
                    )
                }
            }
        }
    }
    if (membersSheet && list != null && !localMode) {
        MembersSheet(
            state = state,
            canManage = canWriteList && state.isOwner,
            onDismiss = { membersSheet = false },
            onSearch = onSearchPrincipals,
            onShare = onSharePerson,
            onUnshare = onUnsharePerson,
            onLeave = { membersSheet = false; onLeaveList() },
        )
    }
    moveCopySheet?.let { mode ->
        val targets = state.lists.filter { !it.readOnly && !it.isMyDay && (mode == MoveCopy.COPY || it.listId != list?.listId) }
        SimpleBottomSheet(title = if (mode == MoveCopy.MOVE) "Liste zum Verschieben" else "Liste zum Kopieren", onDismiss = { moveCopySheet = null }) {
            if (targets.isEmpty()) Text("Keine beschreibbare Liste vorhanden.", Modifier.padding(16.dp))
            targets.forEach { target ->
                SheetRow(label = target.name, selected = false, onClick = {
                    if (mode == MoveCopy.MOVE) onMoveTasks(selectedTasks, target.listId) else onCopyTasks(selectedTasks, target.listId)
                    selected = emptySet()
                    moveCopySheet = null
                })
            }
        }
    }
    if (datePicker) {
        val picker = rememberDatePickerState()
        DatePickerDialog(
            onDismissRequest = { datePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onSetDue(selectedTasks, Due.AllDay(date))
                    }
                    datePicker = false
                    selected = emptySet()
                }) { Text("Übernehmen") }
            },
            dismissButton = { TextButton(onClick = { datePicker = false }) { Text("Abbrechen") } },
        ) { DatePicker(state = picker) }
    }
    if (confirmBulkDelete) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("${selectedTasks.size} Aufgabe(n) löschen?") },
            text = { Text("Die Aufgaben und ihre Schritte werden gelöscht.") },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteTasks(selectedTasks)
                    deleteGeneration++
                    confirmBulkDelete = false
                    selected = emptySet()
                    showUndoSnackbar("Aufgaben gelöscht")
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmBulkDelete = false }) { Text("Abbrechen") } },
        )
    }
    if (confirmListDelete) {
        AlertDialog(
            onDismissRequest = { confirmListDelete = false },
            title = { Text("Liste löschen?") },
            text = { Text("„${list?.name.orEmpty()}“ wird in den Nextcloud-Papierkorb verschoben. Aufgaben in dieser Liste werden ebenfalls entfernt.") },
            confirmButton = { TextButton(onClick = { confirmListDelete = false; onDeleteList() }) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = { confirmListDelete = false }) { Text("Abbrechen") } },
        )
    }
    if (renameListDialog) {
        AlertDialog(
            onDismissRequest = { renameListDialog = false },
            title = { Text("Liste umbenennen") },
            text = {
                OutlinedTextField(
                    modifier = Modifier.testTag("list-header-name-field"),
                    value = renamedListName,
                    onValueChange = { renamedListName = it },
                    label = { Text("Name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
                )
            },
            confirmButton = {
                TextButton(onClick = { renameListDialog = false; onRenameList(renamedListName.trim()) }) { Text("Speichern") }
            },
            dismissButton = { TextButton(onClick = { renameListDialog = false }) { Text("Abbrechen") } },
        )
    }
    if (transferDialog) {
        AlertDialog(
            onDismissRequest = { if (!transferBusy) transferDialog = false },
            title = { Text("In anderes Profil verschieben") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth().testTag("list-transfer-title"),
                        value = transferTitle,
                        onValueChange = { transferTitle = it },
                        label = { Text("Listenname") },
                        singleLine = true,
                        enabled = !transferBusy,
                    )
                    if (availableTransferTargets.isEmpty()) {
                        Text("Kein Nextcloud-Profil vorhanden. Füge zuerst ein Nextcloud-Profil hinzu.")
                    } else {
                        Box {
                            Button(
                                onClick = { targetSelectorExpanded = true },
                                enabled = !transferBusy,
                                modifier = Modifier.fillMaxWidth().testTag("list-transfer-target-selector"),
                            ) {
                                Text(availableTransferTargets.firstOrNull { it.id == transferTargetId }?.credentials?.let {
                                    it.displayName?.takeIf(String::isNotBlank) ?: it.loginName
                                } ?: "Nextcloud-Profil auswählen")
                            }
                            DropdownMenu(
                                expanded = targetSelectorExpanded,
                                onDismissRequest = { targetSelectorExpanded = false },
                            ) {
                                availableTransferTargets.forEach { account ->
                                    DropdownMenuItem(
                                        text = { Text(account.credentials.displayName?.takeIf(String::isNotBlank) ?: account.credentials.loginName) },
                                        onClick = { transferTargetId = account.id; targetSelectorExpanded = false },
                                    )
                                }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Aus Quelle löschen", modifier = Modifier.weight(1f))
                        androidx.compose.material3.Switch(
                            checked = deleteTransferSource,
                            onCheckedChange = { deleteTransferSource = it },
                            enabled = !transferBusy,
                            modifier = Modifier.testTag("list-transfer-delete-source"),
                        )
                    }
                    if (transferBusy) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Text("Liste wird übertragen …")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { submitTransfer(transferTitle) },
                    enabled = !transferBusy && availableTransferTargets.isNotEmpty() && transferTitle.isNotBlank() && transferTargetId.isNotBlank(),
                ) { Text("Verschieben") }
            },
            dismissButton = {
                TextButton(onClick = { transferDialog = false }, enabled = !transferBusy) { Text("Abbrechen") }
            },
        )
    }
    if (duplicateRenameDialog) {
        AlertDialog(
            onDismissRequest = { if (!transferBusy) duplicateRenameDialog = false },
            title = { Text("Liste umbenennen") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Im Zielprofil gibt es bereits eine Liste mit diesem Namen. Bitte wähle einen anderen Namen.")
                    OutlinedTextField(
                        modifier = Modifier.fillMaxWidth().testTag("list-transfer-rename-field"),
                        value = collisionTitle,
                        onValueChange = { collisionTitle = it },
                        label = { Text("Neuer Listenname") },
                        singleLine = true,
                        enabled = !transferBusy,
                    )
                    if (transferBusy) CircularProgressIndicator()
                }
            },
            confirmButton = {
                TextButton(onClick = { submitTransfer(collisionTitle) }, enabled = !transferBusy && collisionTitle.isNotBlank()) {
                    Text("Erneut übertragen")
                }
            },
            dismissButton = { TextButton(onClick = { duplicateRenameDialog = false }, enabled = !transferBusy) { Text("Abbrechen") } },
        )
    }
}

@Composable
private fun SortBar(
    sort: ListSort,
    ascending: Boolean,
    onToggleDirection: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("sort-bar"),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when (sort) {
                    ListSort.MANUAL -> ""
                    ListSort.DUE -> "Sortiert nach Fälligkeitsdatum"
                    ListSort.PRIORITY -> "Sortiert nach Wichtigkeit"
                    ListSort.TITLE -> "Sortiert nach Titel"
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(
                onClick = onToggleDirection,
                modifier = Modifier.testTag("sort-direction"),
            ) {
                Icon(
                    if (ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                    contentDescription = if (ascending) t("Aufsteigend sortieren") else t("Absteigend sortieren"),
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.testTag("clear-sort")) {
                Icon(Icons.Default.Close, contentDescription = t("Sortierung entfernen"))
            }
        }
    }
}

@Composable
private fun AddTaskFab(onClick: () -> Unit) {
    androidx.compose.material3.FloatingActionButton(onClick = onClick, modifier = Modifier.testTag("add-task-fab")) {
        Icon(Icons.Default.Add, contentDescription = t("Neue Aufgabe"))
    }
}

@Composable
internal fun QuickAddTaskComposer(
    onDismiss: () -> Unit,
    onAdd: suspend (String, Due?, Reminder?, String?) -> Boolean,
    modifier: Modifier = Modifier,
    showTimingOptions: Boolean? = null,
) {
    var title by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<Due?>(null) }
    var reminder by remember { mutableStateOf<Reminder?>(null) }
    var rrule by remember { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val timingOptionsVisible = showTimingOptions ?: androidx.compose.foundation.layout.WindowInsets.isImeVisible

    fun dismiss() {
        keyboard?.hide()
        focusManager.clearFocus()
        onDismiss()
    }

    BackHandler {
        when {
            else -> dismiss()
        }
    }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboard?.show()
    }

    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).testTag("quick-add-composer"),
        shape = RoundedCornerShape(14.dp),
        color = quickAddComposerSurfaceColor(MaterialTheme.colorScheme),
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.RadioButtonUnchecked,
                    contentDescription = t("Noch nicht erledigt"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 14.dp).size(24.dp).testTag("quick-add-checkbox"),
                )
                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.weight(1f).focusRequester(focusRequester).testTag("quick-add-title"),
                    singleLine = true,
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (title.isNotBlank()) scope.launch {
                            if (onAdd(title.trim(), due, reminder, rrule)) dismiss()
                        }
                    }),
                    decorationBox = { innerTextField ->
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                            if (title.isEmpty()) {
                                Text("Aufgabe hinzufügen", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                            }
                            innerTextField()
                        }
                    },
                )
                IconButton(
                    onClick = {
                        if (title.isNotBlank()) scope.launch {
                            if (onAdd(title.trim(), due, reminder, rrule)) dismiss()
                        }
                    },
                    enabled = title.isNotBlank(),
                    modifier = Modifier.testTag("quick-add-confirm"),
                ) {
                    Icon(Icons.Default.ArrowUpward, contentDescription = t("Aufgabe hinzufügen"))
                }
                IconButton(onClick = ::dismiss, modifier = Modifier.testTag("quick-add-dismiss")) {
                    Icon(Icons.Default.Close, contentDescription = t("Composer schließen"))
                }
            }
            if (timingOptionsVisible) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(start = 14.dp, top = 2.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TaskTimingOption(
                        TaskTimingKind.DUE, due, reminder, rrule, { due = it }, { reminder = it }, { rrule = it },
                        compact = true, modifier = Modifier.testTag("quick-add-timing-row"), tagOverride = "quick-add-due",
                    )
                    TaskTimingOption(TaskTimingKind.REMINDER, due, reminder, rrule, { due = it }, { reminder = it }, { rrule = it }, compact = true, tagOverride = "quick-add-reminder")
                    TaskTimingOption(TaskTimingKind.REPEAT, due, reminder, rrule, { due = it }, { reminder = it }, { rrule = it }, compact = true, tagOverride = "quick-add-repeat")
                }
            }
        }
    }

}

internal fun quickAddComposerSurfaceColor(colorScheme: ColorScheme): Color = colorScheme.surfaceContainerHigh

internal fun quickAddNextWeek(today: LocalDate): LocalDate = today.plusDays(6)

internal fun laterTodayReminderTime(now: LocalDateTime): LocalDateTime =
    now.withMinute(0).withSecond(0).withNano(0).plusHours(4)

@Composable
private fun ListHeader(
    title: String,
    color: String?,
    shareCount: Int,
    hasList: Boolean,
    canManage: Boolean,
    canDelete: Boolean,
    allowSharing: Boolean,
    menuOpen: Boolean,
    onMenuOpen: (Boolean) -> Unit,
    onBack: () -> Unit,
    showBack: Boolean = true,
    onMembers: () -> Unit,
    onRename: () -> Unit,
    onSort: () -> Unit,
    onColor: () -> Unit,
    onPrint: () -> Unit,
    onDelete: () -> Unit,
    allowTransfer: Boolean = false,
    onTransfer: () -> Unit = {},
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
                if (showBack) {
                    IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = t("Zurück")) }
                } else {
                    Spacer(Modifier.width(12.dp))
                }
                val titleColor = color?.let { hex ->
                    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrNull()
                } ?: MaterialTheme.colorScheme.onSurface
                Text(
                    title,
                    modifier = Modifier.weight(1f).testTag("list-header-title"),
                    color = titleColor,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasList && allowSharing) {
                    IconButton(onClick = onMembers) {
                        if (shareCount >= 2) {
                            BadgedBox(badge = { Badge { Text("$shareCount") } }) {
                                Icon(Icons.Default.People, contentDescription = t("Listenmitglieder"))
                            }
                        } else {
                            Icon(Icons.Default.People, contentDescription = t("Listenmitglieder"))
                        }
                    }
                }
                if (hasList && canManage) {
                    Box {
                        IconButton(onClick = { onMenuOpen(true) }) { Icon(Icons.Default.MoreVert, contentDescription = t("Weitere Optionen")) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuOpen(false) }) {
                            DropdownMenuItem(text = { Text("Sortieren") }, leadingIcon = { Icon(Icons.Default.Sort, null) }, onClick = onSort)
                            DropdownMenuItem(text = { Text("Umbenennen") }, onClick = { onMenuOpen(false); onRename() })
                            DropdownMenuItem(text = { Text("Farbe ändern") }, leadingIcon = { Icon(Icons.Default.Palette, null) }, onClick = onColor)
                            if (allowSharing) DropdownMenuItem(text = { Text("Teilen") }, leadingIcon = { Icon(Icons.Default.People, null) }, onClick = { onMenuOpen(false); onMembers() })
                            if (allowTransfer) DropdownMenuItem(
                                text = { Text("In anderes Profil verschieben") },
                                leadingIcon = { Icon(Icons.Default.DriveFileMove, null) },
                                onClick = { onMenuOpen(false); onTransfer() },
                            )
                            DropdownMenuItem(text = { Text("Liste drucken") }, leadingIcon = { Icon(Icons.Default.Print, null) }, onClick = onPrint)
                            if (canDelete) DropdownMenuItem(text = { Text("Löschen") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = onDelete)
                        }
                    }
                }
        }
    }
}

@Composable
private fun SelectionTopBar(
    count: Int,
    dateMenu: Boolean,
    onDateMenu: (Boolean) -> Unit,
    moreMenu: Boolean,
    onMoreMenu: (Boolean) -> Unit,
    onClear: () -> Unit,
    onToday: () -> Unit,
    onTomorrow: () -> Unit,
    onNextWeek: () -> Unit,
    onNoDue: () -> Unit,
    onPickDate: () -> Unit,
    onMyDay: () -> Unit,
    onImportant: () -> Unit,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    TopAppBar(
        navigationIcon = { IconButton(onClick = onClear) { Icon(Icons.Default.Close, contentDescription = t("Auswahl aufheben")) } },
        title = { Text("$count", fontWeight = FontWeight.SemiBold) },
        actions = {
            Box {
                IconButton(onClick = { onDateMenu(true) }) { Icon(Icons.Default.CalendarMonth, contentDescription = t("Fälligkeitsdatum")) }
                DropdownMenu(expanded = dateMenu, onDismissRequest = { onDateMenu(false) }) {
                    DropdownMenuItem(text = { Text("Kein Fälligkeitsdatum") }, onClick = onNoDue)
                    DropdownMenuItem(text = { Text("Heute (${LocalDate.now().format(dayFormat())})") }, onClick = onToday)
                    DropdownMenuItem(text = { Text("Morgen (${LocalDate.now().plusDays(1).format(dayFormat())})") }, onClick = onTomorrow)
                    DropdownMenuItem(text = { Text("Nächste Woche (${nextWeek().format(dayFormat())})") }, onClick = onNextWeek)
                    DropdownMenuItem(text = { Text("Datum auswählen") }, onClick = onPickDate)
                }
            }
            IconButton(onClick = onMyDay) { Icon(Icons.Default.WbSunny, contentDescription = t("Mein Tag")) }
            Box {
                IconButton(onClick = { onMoreMenu(true) }) { Icon(Icons.Default.MoreVert, contentDescription = t("Weitere Aktionen")) }
                DropdownMenu(expanded = moreMenu, onDismissRequest = { onMoreMenu(false) }) {
                    DropdownMenuItem(text = { Text("Als wichtig markieren") }, leadingIcon = { Icon(Icons.Default.Flag, null) }, onClick = onImportant)
                    DropdownMenuItem(text = { Text("Verschieben") }, leadingIcon = { Icon(Icons.Default.DriveFileMove, null) }, onClick = onMove)
                    DropdownMenuItem(text = { Text("Kopieren") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = onCopy)
                    DropdownMenuItem(text = { Text("Aufgabe löschen") }, leadingIcon = { Icon(Icons.Default.Delete, null) }, onClick = onDelete)
                }
            }
        },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRowWithOptionalSwipe(
    task: Task,
    selected: Boolean,
    canWrite: Boolean,
    canSwipe: Boolean,
    stepCount: Int,
    stepCompletedCount: Int,
    position: Int,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onComplete: () -> Unit,
    onToggleImportant: () -> Unit,
    onDelete: () -> Unit,
    deleteGeneration: Int,
    onShowUndoSnackbar: (String) -> Unit,
) {
    val currentOnDelete by rememberUpdatedState(onDelete)
    val currentOnShowUndoSnackbar by rememberUpdatedState(onShowUndoSnackbar)
    val swipeScope = rememberCoroutineScope()
    val rowContent: @Composable () -> Unit = {
        TaskRow(
            task = task,
            selected = selected,
            canWrite = canWrite,
            stepCount = stepCount,
            stepCompletedCount = stepCompletedCount,
            position = position,
            modifier = modifier,
            dragging = dragging,
            onClick = onClick,
            onLongClick = onLongClick,
            onComplete = onComplete,
            onToggleImportant = onToggleImportant,
        )
    }

    if (canSwipe) {
        val rowWidth = remember(task.uid, deleteGeneration) { mutableIntStateOf(0) }
        val offsetX = remember(task.uid, deleteGeneration) { mutableFloatStateOf(0f) }
        val settling = remember(task.uid, deleteGeneration) { mutableStateOf(false) }
        var deletionDispatched by remember(task.uid, deleteGeneration) { mutableStateOf(false) }

        Box(
            Modifier.fillMaxWidth()
                .testTag("swipe-task-${task.uid}")
                .onSizeChanged { rowWidth.intValue = it.width },
        ) {
            SwipeDeleteRevealBackground(
                offsetX = offsetX.floatValue,
                rowWidth = rowWidth.intValue,
                testTag = "swipe-delete-strip-${task.uid}",
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            Box(
                Modifier.fillMaxWidth()
                    .graphicsLayer { translationX = offsetX.floatValue }
                    .pointerInput(task.uid, rowWidth.intValue) {
                        val width = rowWidth.intValue
                        if (width <= 0) return@pointerInput

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (settling.value) return@awaitEachGesture
                            var dragDistanceAtSlop = 0f
                            val dragStart = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                                dragDistanceAtSlop = change.position.x - down.position.x
                                change.consume()
                            } ?: return@awaitEachGesture

                            offsetX.floatValue = (offsetX.floatValue + dragDistanceAtSlop).coerceIn(-width.toFloat(), 0f)
                            val completed = horizontalDrag(dragStart.id) { change ->
                                offsetX.floatValue = (offsetX.floatValue + change.positionChange().x)
                                    .coerceIn(-width.toFloat(), 0f)
                                change.consume()
                            }

                            val delete = completed && shouldDeleteSwipe(offsetX.floatValue, width) && !deletionDispatched
                            if (delete) deletionDispatched = true
                            settling.value = true
                            swipeScope.launch {
                                animate(
                                    offsetX.floatValue,
                                    if (delete) -width.toFloat() else 0f,
                                    animationSpec = spring(),
                                ) { value, _ ->
                                    offsetX.floatValue = value.coerceIn(-width.toFloat(), 0f)
                                }
                                if (delete) {
                                    offsetX.floatValue = 0f
                                    currentOnDelete()
                                    currentOnShowUndoSnackbar("Aufgabe gelöscht")
                                }
                                settling.value = false
                            }
                        }
                    },
            ) {
                rowContent()
            }
        }
    } else {
        rowContent()
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TaskRow(
    task: Task,
    selected: Boolean,
    canWrite: Boolean,
    stepCount: Int,
    stepCompletedCount: Int,
    position: Int,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onComplete: () -> Unit,
    onToggleImportant: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp).then(modifier)
            .testTag("task-row-${task.uid}-position-$position"),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        tonalElevation = if (dragging) 8.dp else 1.dp,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
        IconButton(onClick = onComplete, enabled = canWrite) {
            Icon(
                if (task.isCompleted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (task.isCompleted) t("Als offen markieren") else t("Erledigen"),
                tint = if (task.isCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(26.dp),
            )
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge,
                textDecoration = if (task.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
            )
            if (task.due != null || stepCount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    task.due?.let {
                        Text(formatDue(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (stepCount > 0) {
                        if (task.due != null) Text("·", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Icon(
                            Icons.Default.Checklist,
                            contentDescription = t("Schritte"),
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "$stepCompletedCount von $stepCount",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (canWrite) {
            IconButton(onClick = onToggleImportant) {
                Icon(
                    if (task.priority in 1..4) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = if (task.priority in 1..4) t("Favorit entfernen") else t("Als Favorit markieren"),
                    tint = if (task.priority in 1..4) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        }
    }
}

@Composable
private fun EmptyTasks(modifier: Modifier = Modifier, message: String, canWrite: Boolean, onCreate: () -> Unit) {
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(message, style = MaterialTheme.typography.titleMedium)
        if (canWrite) TextButton(onClick = onCreate) { Text("Erste Aufgabe anlegen") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MembersSheet(
    state: TaskListUiState,
    canManage: Boolean,
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
    onShare: (Principal, Boolean) -> Unit,
    onUnshare: (Share) -> Unit,
    onLeave: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedPrincipal by remember { mutableStateOf<Principal?>(null) }
    var readOnly by remember { mutableStateOf(true) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Listenmitglieder", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Eigentümer: ${state.list?.ownerName ?: "Du"}", style = MaterialTheme.typography.bodyMedium)
            if (state.shares.isEmpty()) {
                if (state.list?.shared == true) {
                    Text("Du bist Mitglied dieser Liste.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Nextcloud zeigt die vollständige Mitgliederliste nur dem Eigentümer.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("Noch nicht geteilt", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.shares.forEach { share ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(share.displayName, style = MaterialTheme.typography.bodyLarge)
                        Text(if (share.readOnly) "Lesen" else "Bearbeiten", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (canManage) IconButton(onClick = { onUnshare(share) }) { Icon(Icons.Default.Delete, contentDescription = t("Mitglied entfernen")) }
                }
            }
            if (canManage) {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Weitere einladen", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it; selectedPrincipal = null; onSearch(it) },
                    label = { Text("Name suchen") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
                )
                if (state.shareBusy) CircularProgressIndicator(Modifier.size(24.dp))
                state.shareSearchResults.forEach { principal ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedPrincipal = principal }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(principal.displayName, Modifier.weight(1f))
                        if (selectedPrincipal?.href == principal.href) Icon(Icons.Default.CheckCircle, contentDescription = t("Ausgewählt"))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { readOnly = true }, modifier = Modifier.weight(1f)) { Text(if (readOnly) "● Lesen" else "Lesen") }
                    TextButton(onClick = { readOnly = false }, modifier = Modifier.weight(1f)) { Text(if (!readOnly) "● Bearbeiten" else "Bearbeiten") }
                }
                Button(
                    onClick = { selectedPrincipal?.let { onShare(it, readOnly) }; selectedPrincipal = null; query = "" },
                    enabled = selectedPrincipal != null && !state.shareBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Einladen") }
            }
            state.shareError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (!state.isOwner && state.list != null) {
                TextButton(onClick = onLeave, modifier = Modifier.fillMaxWidth()) { Text("Liste verlassen") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SimpleBottomSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            content()
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SheetRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (selected) Icon(Icons.Default.CheckCircle, contentDescription = t("Ausgewählt"))
    }
}

private fun sortTasks(tasks: List<Task>, sort: ListSort, ascending: Boolean): List<Task> {
    if (sort == ListSort.MANUAL) return tasks.sortedWith(compareBy<Task>({ it.sortOrder }, { it.title.lowercase() }))
    if (sort == ListSort.DUE) {
        val dated = tasks.filter { it.due != null }
        val undated = tasks.filter { it.due == null }.sortedBy(Task::sortOrder)
        val byDate = compareBy<Task>({ dueKey(it) }).let { if (ascending) it else it.reversed() }
        return dated.sortedWith(byDate.thenBy(Task::sortOrder)) + undated
    }
    val primary = when (sort) {
        ListSort.PRIORITY -> compareBy<Task> { it.priority.takeIf { priority -> priority in 1..4 } ?: 99 }
        ListSort.TITLE -> compareBy<Task> { it.title.lowercase() }
        else -> error("Manual sort handled above")
    }.let { if (ascending) it else it.reversed() }
    return tasks.sortedWith(primary.thenBy(Task::sortOrder))
}

private fun dueKey(task: Task): String = when (val due = task.due) {
    is Due.AllDay -> due.date.toString()
    is Due.AtTime -> due.dateTime.toString()
    null -> "9999"
}

private fun nextWeek(): LocalDate = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY))

private fun dayFormat(): DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", AppStrings.locale())

private fun formatDue(due: Due): String = when (due) {
    is Due.AllDay -> due.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    is Due.AtTime -> due.dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
}
