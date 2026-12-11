package de.todonc.ui.screen

import de.todonc.ui.t
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import de.todonc.ui.AppStrings
import de.todonc.ui.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.TaskStatus
import de.todonc.data.caldav.Principal
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegacyTaskListScreen(
    state: TaskListUiState,
    onBack: () -> Unit,
    onCreateTask: (String) -> Unit,
    onOpenTask: (Task) -> Unit,
    onComplete: (Task, Boolean) -> Unit,
    onDelete: (Task) -> Unit,
    onUndoDelete: () -> Unit,
    onReorder: (Task, Int) -> Unit,
    onToggleMyDay: (Task, Boolean) -> Unit = { _, _ -> },
    onRefreshMyDay: () -> Unit = {},
) {
    var completedExpanded by remember(state.title) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.myDayError) {
        state.myDayError?.let { snackbar.showSnackbar(AppStrings.translate(it)) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, state.filter) {
        if (state.filter != TaskViewFilter.MY_DAY) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefreshMyDay()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val canWrite = state.filter != TaskViewFilter.MY_DAY && (state.list?.readOnly != true)
    Scaffold(
        topBar = { TopAppBar(title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                state.list?.let { list ->
                    val color = runCatching { Color(android.graphics.Color.parseColor(list.color)) }.getOrDefault(MaterialTheme.colorScheme.primary)
                    Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                }
                Text(state.title)
            }
        }, navigationIcon = {
            TextButton(onClick = onBack) { Text("Zurück") }
        }) },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (canWrite && state.lists.any { !it.readOnly }) {
                FloatingActionButton(onClick = { onCreateTask(state.list?.listId ?: state.lists.first { !it.readOnly }.listId) }) {
                    Icon(Icons.Default.Add, contentDescription = t("Neue Aufgabe"))
                }
            }
        },
    ) { padding ->
        if (state.filter == TaskViewFilter.MY_DAY && state.activeTasks.isEmpty() && state.completedTasks.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mein Tag", style = MaterialTheme.typography.headlineSmall)
                Text("Für heute ist noch nichts geplant")
            }
        } else if (state.activeTasks.isEmpty() && state.completedTasks.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("Keine offenen Aufgaben", style = MaterialTheme.typography.titleMedium)
                if (canWrite && state.lists.any { !it.readOnly }) {
                    TextButton(onClick = { onCreateTask(state.list?.listId ?: state.lists.first { !it.readOnly }.listId) }) {
                        Text("Erste Aufgabe anlegen")
                    }
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(state.activeTasks, key = Task::uid) { task ->
                    val index = state.activeTasks.indexOfFirst { it.uid == task.uid }
                    val taskCanWrite = canWrite && state.lists.any { it.listId == task.listId && !it.readOnly }
                    val dismissState = rememberSwipeToDismissBoxState(confirmValueChange = { value ->
                        when (value) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                if (!taskCanWrite) return@rememberSwipeToDismissBoxState false
                                onComplete(task, true)
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                if (!taskCanWrite) return@rememberSwipeToDismissBoxState false
                                onDelete(task)
                                scope.launch {
                                    val result = snackbar.showSnackbar(AppStrings.translate("Aufgabe gelöscht"), AppStrings.translate("Rückgängig"))
                                    if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) onUndoDelete()
                                }
                            }
                            else -> Unit
                        }
                        value != SwipeToDismissBoxValue.Settled
                    })
                    SwipeToDismissBox(
                        state = dismissState,
                        backgroundContent = {
                            val deleteSwipe = dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart
                            Box(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentAlignment = if (deleteSwipe) Alignment.CenterEnd else Alignment.CenterStart) {
                                Text(if (deleteSwipe) "Löschen" else "Erledigen", color = if (deleteSwipe) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                            }
                        },
                    ) {
                        TaskRow(
                            task = task,
                            stepCount = state.stepCounts[task.uid] ?: 0,
                            stepCompletedCount = state.stepCompletedCounts[task.uid] ?: 0,
                            canWrite = taskCanWrite,
                            onClick = { onOpenTask(task) },
                            onComplete = { onComplete(task, true) },
                            onReorder = { delta -> onReorder(task, (index + delta).coerceIn(0, state.activeTasks.lastIndex)) },
                            isInMyDay = task.uid in state.myDayTaskUids,
                            onToggleMyDay = { onToggleMyDay(task, task.uid !in state.myDayTaskUids) },
                        )
                    }
                }
                if (state.completedTasks.isNotEmpty()) {
                    item {
                        TextButton(onClick = { completedExpanded = !completedExpanded }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (completedExpanded) "Erledigt ausblenden (${state.completedTasks.size})" else "Erledigt (${state.completedTasks.size})")
                        }
                    }
                    if (completedExpanded) items(state.completedTasks, key = { "done-${it.uid}" }) { task ->
                        TaskRow(
                            task = task,
                            stepCount = state.stepCounts[task.uid] ?: 0,
                            stepCompletedCount = state.stepCompletedCounts[task.uid] ?: 0,
                            canWrite = state.lists.any { it.listId == task.listId && !it.readOnly },
                            onClick = { onOpenTask(task) },
                            onComplete = { onComplete(task, false) },
                            onReorder = {},
                            isInMyDay = task.uid in state.myDayTaskUids,
                            onToggleMyDay = { onToggleMyDay(task, task.uid !in state.myDayTaskUids) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskRow(
    task: Task,
    stepCount: Int,
    stepCompletedCount: Int,
    canWrite: Boolean,
    onClick: () -> Unit,
    onComplete: () -> Unit,
    onReorder: (Int) -> Unit,
    isInMyDay: Boolean = false,
    onToggleMyDay: () -> Unit = {},
) {
    val dragThreshold = with(LocalDensity.current) { 40.dp.toPx() }
    val currentOnReorder by rememberUpdatedState(onReorder)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = task.isCompleted, onCheckedChange = { onComplete() }, enabled = canWrite)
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
                        Icon(Icons.Default.Checklist, contentDescription = t("Schritte"), modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("$stepCompletedCount von $stepCount", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (task.priority in 1..4) Icon(Icons.Default.Star, contentDescription = t("Wichtig"), tint = MaterialTheme.colorScheme.primary)
        TextButton(onClick = onToggleMyDay) {
            Text(if (isInMyDay) "Aus Mein Tag entfernen" else "Zu Mein Tag")
        }
        if (canWrite && !task.isCompleted) {
            Icon(Icons.Default.DragHandle, contentDescription = t("Aufgabe sortieren"), modifier = Modifier
                .size(44.dp)
                .pointerInput(task.uid) {
                    var dragDistance = 0f
                    detectDragGesturesAfterLongPress(
                        onDrag = { change, amount ->
                            change.consume()
                            dragDistance += amount.y
                            if (dragDistance > dragThreshold) { currentOnReorder(1); dragDistance = 0f }
                            if (dragDistance < -dragThreshold) { currentOnReorder(-1); dragDistance = 0f }
                        },
                    )
                })
        }
    }
}

private fun formatDue(due: Due): String = when (due) {
    is Due.AllDay -> due.date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
    is Due.AtTime -> due.dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
}

@Composable
fun TaskDetailScreen(
    state: TaskDetailUiState,
    onBack: () -> Unit,
    onEdit: ((Task) -> Task) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onAddStep: (String) -> Unit,
    onToggleStep: (Task) -> Unit,
    onDeleteStep: (Task) -> Unit,
    onPromoteStep: (Task) -> Unit = {},
    onToggleMyDay: (Task, Boolean) -> Unit = { _, _ -> },
    onSearchPrincipals: (String) -> Unit = {},
    onAssign: (Principal?) -> Unit = {},
    onAddAttachment: (Uri) -> Unit = {},
    onRemoveAttachment: (Attachment) -> Unit = {},
    onOpenAttachment: (Attachment) -> Unit = {},
    onClearOpenedAttachment: () -> Unit = {},
    onAttachmentOpenFailure: () -> Unit = {},
    localMode: Boolean = false,
) {
    val task = state.task
    val isNew = state.original == null
    var title by remember(task.uid) { mutableStateOf(task.title) }
    LaunchedEffect(task.uid, task.title) {
        if (title.isBlank() && task.title.isNotBlank()) {
            title = task.title
        }
    }
    var stepTitle by remember { mutableStateOf("") }
    var stepInputOpen by remember { mutableStateOf(false) }
    var stepInputHasFocus by remember { mutableStateOf(false) }
    var hasAddedStep by remember { mutableStateOf(state.children.isNotEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showNote by remember { mutableStateOf(false) }
    var noteQuery by remember { mutableStateOf("") }
    var noteEditing by remember { mutableStateOf(false) }
    var showAssigneePicker by remember { mutableStateOf(false) }
    var assigneeQuery by remember { mutableStateOf("") }
    val selectedList = state.lists.firstOrNull { it.listId == task.listId }
    val canWrite = selectedList?.readOnly == false
    val focusRequester = remember { FocusRequester() }
    val stepFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current
    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(onAddAttachment)
    }
    LaunchedEffect(state.openedAttachmentFile) {
        val file = state.openedAttachmentFile ?: return@LaunchedEffect
        try {
            val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(contentUri, state.openedAttachmentMimeType ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        } catch (_: Exception) {
            onAttachmentOpenFailure()
        } finally {
            onClearOpenedAttachment()
        }
    }
    fun addStep() {
        if (stepTitle.isNotBlank()) {
            onAddStep(stepTitle.trim())
            hasAddedStep = true
            stepTitle = ""
            stepFocusRequester.requestFocus()
            keyboard?.show()
        }
    }
    LaunchedEffect(showNote, noteEditing) { if (showNote && noteEditing) { focusRequester.requestFocus(); keyboard?.show() } }
    LaunchedEffect(stepInputOpen) { if (stepInputOpen) { stepFocusRequester.requestFocus(); keyboard?.show() } }
    LaunchedEffect(assigneeQuery) { if (assigneeQuery.isNotBlank()) { kotlinx.coroutines.delay(300); onSearchPrincipals(assigneeQuery) } }
    BackHandler {
        if (showNote) {
            showNote = false
            keyboard?.hide()
            focusManager.clearFocus()
        } else onSave()
    }
    LaunchedEffect(state.saved, state.deleted) { if (state.saved || state.deleted) onBack() }

    if (showNote) {
        Scaffold(topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showNote = false; keyboard?.hide(); focusManager.clearFocus() }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = t("Zurück"))
                }
                Text(title.ifBlank { "Notiz" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            }
        }) { padding ->
            if (noteEditing) {
                BasicTextField(
                    value = noteQuery,
                    onValueChange = { noteQuery = it; onEdit { current -> current.copy(notes = it.ifBlank { null }) } },
                    modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp).focusRequester(focusRequester).testTag("task-note-editor"),
                    enabled = canWrite,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                            if (noteQuery.isEmpty()) Text("Notiz hinzufügen", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            inner()
                        }
                    },
                )
            } else {
                Text(task.notes.orEmpty(), Modifier.fillMaxSize().clickable(enabled = canWrite) { noteQuery = task.notes.orEmpty(); noteEditing = true }.padding(padding).padding(20.dp).testTag("task-note-read-only"))
            }
        }
    } else Scaffold(topBar = {
        Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onSave) { Icon(Icons.Default.ArrowBack, contentDescription = t("Zurück")) }
            val listColor = selectedList?.color?.let { value -> runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrNull() }
                ?: MaterialTheme.colorScheme.onSurface
            Text(selectedList?.name ?: "Aufgaben", color = listColor, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (!isNew && canWrite) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = t("Aufgabe löschen")) }
        }
    }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).testTag("task-detail-list"),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            state.myDayError?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
            if (selectedList?.readOnly == true) item { Text("Diese Liste ist schreibgeschützt.", color = MaterialTheme.colorScheme.error) }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = task.isCompleted,
                        onCheckedChange = { checked ->
                            val completedAt = if (checked) java.time.Instant.now() else null
                            onEdit { it.copy(status = if (checked) TaskStatus.COMPLETED else TaskStatus.NEEDS_ACTION, percentComplete = if (checked) 100 else 0, completedAt = completedAt) }
                        },
                        enabled = canWrite,
                    )
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it; onEdit { taskValue -> taskValue.copy(title = it) } },
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp).testTag("task-detail-title"),
                        enabled = canWrite,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Default),
                        decorationBox = { inner ->
                            androidx.compose.foundation.layout.Box {
                                if (title.isEmpty()) Text("Aufgabe", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                inner()
                            }
                        },
                    )
                    IconButton(onClick = { if (canWrite) onEdit { it.copy(priority = if (it.priority in 1..4) 0 else 1) } }, enabled = canWrite) {
                        Icon(if (task.priority in 1..4) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = if (task.priority in 1..4) t("Als unwichtig markieren") else t("Als wichtig markieren"), tint = if (task.priority in 1..4) TaskActionColor else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (state.validationMessage != null) Text(state.validationMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (!stepInputOpen) {
                item(key = "add-step-action") {
                    TextButton(onClick = { stepInputOpen = true }, enabled = canWrite, modifier = Modifier.testTag("add-step-action")) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = TaskActionColor)
                        Text("Schritt hinzufügen", color = TaskActionColor)
                    }
                }
            }
            items(state.children, key = { "step-${it.uid}" }) { step ->
                var menuExpanded by remember(step.uid) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(step.isCompleted, onCheckedChange = { onToggleStep(step) }, enabled = canWrite)
                    Text(step.title, Modifier.weight(1f).clickable { }.padding(vertical = 8.dp), textDecoration = if (step.isCompleted) TextDecoration.LineThrough else TextDecoration.None)
                    Box {
                        IconButton(onClick = { menuExpanded = true }, enabled = canWrite) { Icon(Icons.Default.MoreVert, contentDescription = t("Schrittoptionen")) }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("Zur Aufgabe höherstufen") }, onClick = { menuExpanded = false; onPromoteStep(step) })
                            DropdownMenuItem(text = { Text("Schritt löschen") }, onClick = { menuExpanded = false; onDeleteStep(step) })
                        }
                    }
                }
            }
            if (stepInputOpen) item(key = "step-input") {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = false, onCheckedChange = null, enabled = false)
                    BasicTextField(
                        value = stepTitle,
                        onValueChange = { stepTitle = it },
                        modifier = Modifier.weight(1f).padding(start = 8.dp).focusRequester(stepFocusRequester)
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    stepInputHasFocus = true
                                } else if (stepInputHasFocus) {
                                    stepInputHasFocus = false
                                    if (stepTitle.isBlank()) {
                                        stepInputOpen = false
                                        keyboard?.hide()
                                    }
                                }
                            }
                            .testTag("step-title-input"),
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { addStep() }),
                        decorationBox = { inner ->
                            androidx.compose.foundation.layout.Box {
                                if (stepTitle.isEmpty()) Text(
                                    if (state.children.isNotEmpty() || hasAddedStep) "Nächster Schritt" else "Schritt hinzufügen",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                inner()
                            }
                        },
                    )
                    IconButton(onClick = { addStep() }, enabled = stepTitle.isNotBlank()) {
                        Icon(Icons.Default.Check, contentDescription = t("Schritt hinzufügen"))
                    }
                }
            }
            item { androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                DetailActionRow(Icons.Default.WbSunny, if (state.isInMyDay) "Von Mein Tag entfernen" else "Zu Mein Tag hinzufügen", "task-my-day") {
                    if (!isNew) onToggleMyDay(task, !state.isInMyDay)
                }
            }
            item {
                TaskTimingOption(
                    TaskTimingKind.REMINDER, task.due, task.reminder, task.rrule,
                    onDueChange = { value -> onEdit { it.copy(due = value) } },
                    onReminderChange = { value -> onEdit { it.copy(reminder = value) } },
                    onRruleChange = { value -> onEdit { it.copy(rrule = value) } },
                    compact = false,
                    enabled = canWrite,
                )
            }
            item {
                TaskTimingOption(
                    TaskTimingKind.DUE, task.due, task.reminder, task.rrule,
                    onDueChange = { value -> onEdit { it.copy(due = value) } },
                    onReminderChange = { value -> onEdit { it.copy(reminder = value) } },
                    onRruleChange = { value -> onEdit { it.copy(rrule = value) } },
                    compact = false,
                    enabled = canWrite,
                )
            }
            item {
                TaskTimingOption(
                    TaskTimingKind.REPEAT, task.due, task.reminder, task.rrule,
                    onDueChange = { value -> onEdit { it.copy(due = value) } },
                    onReminderChange = { value -> onEdit { it.copy(reminder = value) } },
                    onRruleChange = { value -> onEdit { it.copy(rrule = value) } },
                    compact = false,
                    enabled = canWrite,
                )
            }
            if (!localMode) item {
                DetailActionRow(Icons.Default.Person, "Zuweisen an", "task-assign", enabled = canWrite) { showAssigneePicker = true }
                if (showAssigneePicker) {
                    androidx.compose.material3.OutlinedTextField(
                        value = assigneeQuery, onValueChange = { assigneeQuery = it },
                        modifier = Modifier.fillMaxWidth().testTag("assignee-search"),
                        placeholder = { Text("Person suchen") }, singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
                    )
                    if (state.principalSearchError != null) Text(state.principalSearchError, color = MaterialTheme.colorScheme.error)
                    state.principalResults.forEach { principal ->
                        Text(principal.displayName, Modifier.fillMaxWidth().clickable {
                            onAssign(principal); showAssigneePicker = false; assigneeQuery = ""
                        }.padding(start = 52.dp, top = 10.dp, bottom = 10.dp), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                val assignee = task.assigneeName ?: task.assigneeEmail
                if (assignee != null) {
                    val selfAssigned = task.assigneeEmail.equals(state.currentUserEmail, ignoreCase = true) ||
                        task.assigneeName.equals(state.currentUserName, ignoreCase = true)
                    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.padding(start = 48.dp, top = 4.dp)) {
                        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (selfAssigned) "Mir zugewiesen" else initials(assignee), style = MaterialTheme.typography.labelLarge)
                            Text(if (selfAssigned) "" else "  $assignee", style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { onAssign(null) }, enabled = canWrite) { Icon(Icons.Default.Close, contentDescription = t("Zuweisung entfernen")) }
                        }
                    }
                }
            }
            if (!isNew && canWrite) {
                item {
                    DetailActionRow(
                        Icons.Default.AttachFile,
                        if (state.attachmentBusy) "Datei wird verarbeitet …" else "Datei hinzufügen",
                        "task-add-file",
                        enabled = !state.attachmentBusy,
                    ) { openDocument.launch(arrayOf("*/*")) }
                }
            }
            if (state.attachmentBusy) item {
                Row(Modifier.fillMaxWidth().padding(start = 48.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Bitte warten …", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            state.attachmentError?.let { message ->
                item { Text(message, Modifier.padding(start = 48.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            items(task.attachments, key = { "attachment-${it.url}" }) { attachment ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Column(
                        Modifier.weight(1f).clickable(enabled = !state.attachmentBusy) { onOpenAttachment(attachment) }
                            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                    ) {
                        Text(attachment.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        attachment.size?.let { Text(formatAttachmentSize(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    IconButton(onClick = { onOpenAttachment(attachment) }, enabled = !state.attachmentBusy) {
                        Icon(Icons.Default.OpenInNew, contentDescription = t("${attachment.name} öffnen"))
                    }
                    if (!isNew && canWrite) IconButton(onClick = { onRemoveAttachment(attachment) }) {
                        Icon(Icons.Default.Close, contentDescription = t("${attachment.name} entfernen"))
                    }
                }
            }
            item {
                if (task.notes == null) {
                    DetailActionRow(Icons.Default.Notes, "Notiz hinzufügen", "task-add-note", enabled = canWrite) { noteQuery = ""; noteEditing = true; showNote = true }
                } else {
                    Text(task.notes.orEmpty(), Modifier.fillMaxWidth().clickable { noteQuery = task.notes.orEmpty(); noteEditing = false; showNote = true }.padding(start = 48.dp, top = 12.dp, bottom = 16.dp).testTag("task-note-preview"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item { Spacer(Modifier.size(24.dp)) }
        }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Aufgabe löschen?") },
        text = { Text("Die Aufgabe und ihre Schritte werden gelöscht.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Löschen") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
    )
}

private fun formatAttachmentSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} kB"
    else -> "${"%.1f".format(java.util.Locale.ROOT, bytes.toDouble() / (1024 * 1024))} MB"
}

@Composable
private fun DetailActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tag: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick).testTag(tag).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = if (enabled) TaskActionColor else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.padding(start = 16.dp), color = if (enabled) TaskActionColor else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun initials(name: String): String = name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("")
