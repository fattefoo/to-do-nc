package de.todonc.ui.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import de.todonc.AppContainer
import de.todonc.data.sync.SyncScheduler
import de.todonc.domain.model.Due
import de.todonc.domain.model.Reminder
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
    localMode: Boolean = false,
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
            container.sessionManager.credentials.value?.loginName,
        ),
    )
    var composerOpen by remember { mutableStateOf(false) }
    LaunchedEffect(selected) {
        composerOpen = false
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val leftWidth = if (maxWidth >= 1000.dp) 380.dp else 340.dp
        TabletHomeLayout(
            leftWidth = leftWidth,
            composerOpen = composerOpen,
            onQuickAddRequested = { composerOpen = true },
            onDismissComposer = { composerOpen = false },
            onAddTask = detailViewModel::addQuickTask,
            leftContent = {
                MainScreen(
                    state = mainState,
                    shareState = shareState,
                    lists = lists,
                    openTaskCounts = openTaskCounts,
                    accountName = accountName,
                    accountUrl = accountUrl,
                    localMode = localMode,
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
            },
            detailContent = { showAddFab, onQuickAddRequested ->
                TabletDetailPane(
                    container = container,
                    localMode = localMode,
                    scope = selected,
                    viewModel = detailViewModel,
                    showAddFab = showAddFab,
                    onQuickAddRequested = onQuickAddRequested,
                    onCreateTask = onCreateTask,
                    onOpenTask = onOpenTask,
                    onListGone = { selected = TabletScope.forFilter(TaskViewFilter.MY_DAY) },
                )
            },
        )
    }
}

@Composable
internal fun TabletHomeLayout(
    leftWidth: androidx.compose.ui.unit.Dp,
    composerOpen: Boolean,
    onQuickAddRequested: () -> Unit,
    onDismissComposer: () -> Unit,
    onAddTask: suspend (String, Due?, Reminder?, String?) -> Boolean,
    leftContent: @Composable () -> Unit,
    detailContent: @Composable (showAddFab: Boolean, onQuickAddRequested: () -> Unit) -> Unit,
) {
    Box(Modifier.fillMaxSize().testTag("tablet-home-layout")) {
        TabletTwoPaneLayout(
            leftWidth = leftWidth,
            modifier = Modifier.fillMaxSize(),
            leftContent = leftContent,
            detailContent = { showAddFab ->
                detailContent(showAddFab && !composerOpen, onQuickAddRequested)
            },
        )
        if (composerOpen) {
            QuickAddTaskComposer(
                onDismiss = onDismissComposer,
                onAdd = onAddTask,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding(),
            )
        }
    }
}

@Composable
internal fun TabletTwoPaneLayout(
    leftWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    leftContent: @Composable () -> Unit,
    detailContent: @Composable (showAddFab: Boolean) -> Unit,
) {
    Row(modifier) {
        Box(Modifier.width(leftWidth).fillMaxHeight()) { leftContent() }
        VerticalDivider(Modifier.fillMaxHeight())
        Box(Modifier.weight(1f).fillMaxHeight()) { detailContent(true) }
    }
}

@Composable
private fun TabletDetailPane(
    container: AppContainer,
    localMode: Boolean,
    scope: TabletScope,
    viewModel: TaskListViewModel,
    showAddFab: Boolean,
    onQuickAddRequested: () -> Unit,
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
        localMode = localMode,
        onBack = {},
        showBack = false,
        showAddFab = showAddFab,
        onQuickAddRequested = onQuickAddRequested,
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
        onSync = { if (!localMode) SyncScheduler.enqueueOneTime(context) },
    )
}
