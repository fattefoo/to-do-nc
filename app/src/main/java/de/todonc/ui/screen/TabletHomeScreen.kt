package de.todonc.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.todonc.AppContainer
import de.todonc.data.sync.SyncScheduler
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.launch

/** Scope shown in the right pane of the tablet layout. */
private data class TabletScope(
    val listId: String?,
    val filter: TaskViewFilter,
) {
    val key: String
        get() = if (listId != null) "list:$listId" else "filter:${filter.name}"

    companion object {
        fun from(value: String): TabletScope {
            if (value.startsWith("list:")) {
                val id = value.removePrefix("list:").takeIf(String::isNotBlank)
                if (id != null) return TabletScope(id, TaskViewFilter.LIST)
            }
            val filter = value.removePrefix("filter:")
                .let { runCatching { TaskViewFilter.valueOf(it) }.getOrNull() }
                ?: TaskViewFilter.MY_DAY
            return TabletScope(null, filter)
        }

        fun forList(list: TaskList) = TabletScope(list.listId, TaskViewFilter.LIST)
        fun forFilter(filter: TaskViewFilter) = TabletScope(null, filter)
    }
}

@Composable
fun TabletHomeScreen(
    container: AppContainer,
    accountName: String,
    accountUrl: String,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddAccount: () -> Unit,
    onManageAccounts: () -> Unit,
    onCreateTask: (String) -> Unit,
    onOpenTask: (Task) -> Unit,
    onOpenTrash: () -> Unit,
) {
    val mainViewModel: MainViewModel = viewModel(factory = MainViewModelFactory(container))
    val lists by mainViewModel.lists.collectAsState()
    val openTaskCounts by mainViewModel.openTaskCounts.collectAsState()
    val mainState by mainViewModel.state.collectAsState()
    val shareState by mainViewModel.shareState.collectAsState()
    val settings by container.settingsStore.settings.collectAsState()
    var selected by remember { mutableStateOf(TabletScope.from(settings.tabletScope)) }

    LaunchedEffect(lists) {
        if (lists.isEmpty()) return@LaunchedEffect
        val selectedId = selected.listId
        if (selectedId != null && lists.none { it.listId == selectedId }) {
            selected = TabletScope.forFilter(TaskViewFilter.MY_DAY)
        }
    }
    LaunchedEffect(selected) {
        container.settingsStore.setTabletScope(selected.key)
    }

    val detailViewModel: TaskListViewModel = viewModel(
        key = "tablet-detail-${selected.key}",
        factory = TaskListViewModelFactory(
            container.taskRepository,
            selected.listId,
            selected.filter,
            container.myDayRepository,
            container.sharingRepository,
            container.listRepository,
        ),
    )
    var composerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(selected) { composerOpen = false }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val leftWidth = if (maxWidth >= 1000.dp) 380.dp else 340.dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.width(leftWidth).fillMaxHeight()) {
                    MainScreen(
                    state = mainState,
                    shareState = shareState,
                    lists = lists,
                    openTaskCounts = openTaskCounts,
                    accountName = accountName,
                    accountUrl = accountUrl,
                    onSync = mainViewModel::sync,
                    onOpenSearch = onOpenSearch,
                    onOpenSettings = onOpenSettings,
                    onAddAccount = onAddAccount,
                    onManageAccounts = onManageAccounts,
                    onOpenList = { selected = TabletScope.forList(it) },
                    onOpenSmartView = { selected = TabletScope.forFilter(it) },
                    onCreateList = mainViewModel::createList,
                    onRenameList = mainViewModel::renameList,
                    onSetListColor = mainViewModel::setListColor,
                    onMoveList = mainViewModel::moveList,
                    onDeleteList = mainViewModel::deleteList,
                    onSetListOrder = mainViewModel::setListOrder,
                    onShareList = mainViewModel::loadShares,
                    onSearchPrincipals = mainViewModel::searchPrincipals,
                    onShare = mainViewModel::shareList,
                    onUnshare = mainViewModel::unshareList,
                    trashCount = mainViewModel.trashCount.collectAsState().value,
                    onOpenTrash = onOpenTrash,
                    selectedListId = selected.listId,
                    selectedFilter = selected.filter.takeIf { selected.listId == null },
                )
            }
                VerticalDivider(Modifier.fillMaxHeight())
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TabletDetailPane(
                        container = container,
                        scope = selected,
                        viewModel = detailViewModel,
                        onCreateTask = onCreateTask,
                        onOpenTask = onOpenTask,
                        onListGone = { selected = TabletScope.forFilter(TaskViewFilter.MY_DAY) },
                    )
                }
            }
            if (composerOpen) {
                QuickAddTaskComposer(
                    onDismiss = { composerOpen = false },
                    onAdd = detailViewModel::addQuickTask,
                    modifier = Modifier.imePadding(),
                )
            } else {
                TabletAddBar(onClick = { composerOpen = true })
            }
        }
    }
}

@Composable
private fun TabletAddBar(onClick: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(
                "Aufgabe hinzufügen",
                modifier = Modifier.padding(start = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun TabletDetailPane(
    container: AppContainer,
    scope: TabletScope,
    viewModel: TaskListViewModel,
    onCreateTask: (String) -> Unit,
    onOpenTask: (Task) -> Unit,
    onListGone: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val listId = scope.listId.orEmpty()

    TaskListScreen(
        state = state,
        onBack = {},
        showBack = false,
        showAddFab = false,
        onCreateTask = onCreateTask,
        onQuickAddTask = viewModel::addQuickTask,
        onOpenTask = onOpenTask,
        onComplete = viewModel::setCompleted,
        onDelete = viewModel::delete,
        onUndoDelete = viewModel::undoDelete,
        onReorderAll = viewModel::reorderAll,
        onToggleImportant = viewModel::toggleImportant,
        onSetDue = viewModel::setDue,
        onSetImportant = viewModel::setImportant,
        onMoveTasks = viewModel::moveTasks,
        onCopyTasks = viewModel::copyTasks,
        onDeleteTasks = viewModel::deleteMany,
        onToggleMyDayMany = viewModel::toggleMyDayMany,
        onSearchPrincipals = viewModel::searchPrincipals,
        onSharePerson = viewModel::sharePerson,
        onUnsharePerson = viewModel::unsharePerson,
        onLeaveList = {
            viewModel.leaveList(container.sessionManager.credentials.value?.loginName)
            onListGone()
        },
        onRenameList = { name ->
            if (listId.isNotBlank()) coroutineScope.launch {
                runCatching { container.listRepository.renameList(listId, name) }
            }
        },
        onSetColor = { color ->
            if (listId.isNotBlank()) coroutineScope.launch {
                runCatching { container.listRepository.setColor(listId, color) }
            }
        },
        onDeleteList = {
            if (listId.isNotBlank()) coroutineScope.launch {
                runCatching { container.listRepository.deleteList(listId) }
                onListGone()
            }
        },
        onPrintList = { ListPrinter.print(context, state.list, state.activeTasks + state.completedTasks) },
        onSync = { SyncScheduler.enqueueOneTime(context) },
    )
}
