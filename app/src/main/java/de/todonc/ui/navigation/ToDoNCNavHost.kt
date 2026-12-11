package de.todonc.ui.navigation

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import de.todonc.AppContainer
import de.todonc.LoginWebViewActivity
import de.todonc.WidgetTarget
import de.todonc.data.sync.SyncScheduler
import de.todonc.ui.screen.LoginScreen
import de.todonc.ui.screen.AddAccountScreen
import de.todonc.ui.screen.LoginViewModel
import de.todonc.ui.screen.LoginViewModelFactory
import de.todonc.ui.screen.ListPrinter
import de.todonc.ui.screen.MainScreen
import de.todonc.ui.screen.MainViewModel
import de.todonc.ui.screen.MainViewModelFactory
import de.todonc.ui.screen.SearchScreen
import de.todonc.ui.screen.SearchViewModel
import de.todonc.ui.screen.AccountsScreen
import de.todonc.ui.screen.SettingsScreen
import de.todonc.ui.screen.SettingsViewModel
import de.todonc.ui.screen.TaskDetailScreen
import de.todonc.ui.screen.TaskDetailViewModel
import de.todonc.ui.screen.TaskDetailViewModelFactory
import de.todonc.ui.screen.TaskListScreen
import de.todonc.ui.screen.TaskListViewModel
import de.todonc.ui.screen.TaskListViewModelFactory
import de.todonc.ui.screen.TabletHomeScreen
import de.todonc.ui.screen.TrashScreen
import de.todonc.ui.screen.TrashViewModel
import de.todonc.ui.screen.TrashViewModelFactory
import de.todonc.ui.screen.TaskViewFilter
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private const val LOGIN = "login"
private const val ADD_ACCOUNT = "add-account"
private const val MAIN = "main"
private const val ACCOUNTS = "accounts"
private const val TASK_LIST = "task-list/{listId}"
private const val SMART_VIEW = "smart-view/{filter}"
private const val TASK_DETAIL = "task-detail/{listId}?taskUid={taskUid}"
private const val SEARCH = "search"
private const val SETTINGS = "settings"
private const val TRASH = "trash"

@Composable
fun ToDoNCNavHost(container: AppContainer, widgetTarget: WidgetTarget? = null) {
    val navController = rememberNavController()
    val credentials by container.sessionManager.credentials.collectAsState()
    val accounts by container.sessionManager.accounts.collectAsState()
    val startDestination = if (credentials == null) LOGIN else MAIN
    var handledWidgetTarget by remember { mutableStateOf<WidgetTarget?>(null) }

    LaunchedEffect(credentials) {
        if (container.isClosed) return@LaunchedEffect
        val currentRoute = navController.currentBackStackEntry?.destination?.route
        if (credentials == null) {
            navController.navigate(LOGIN) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        } else if (widgetTarget == null && (currentRoute == LOGIN || currentRoute == ADD_ACCOUNT)) {
            navController.navigate(MAIN) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(widgetTarget, credentials) {
        if (container.isClosed) return@LaunchedEffect
        val target = widgetTarget ?: return@LaunchedEffect
        if (credentials == null || target == handledWidgetTarget) return@LaunchedEffect
        handledWidgetTarget = target
        val route = when {
            target.listId == "__my_day__" -> "smart-view/${TaskViewFilter.MY_DAY.name}"
            target.taskUid != null -> "task-detail/${Uri.encode(target.listId)}?taskUid=${Uri.encode(target.taskUid)}"
            else -> "task-list/${Uri.encode(target.listId)}"
        }
        navController.navigate(route) { launchSingleTop = true }
    }

    Box(Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = startDestination) {
            composable(LOGIN) {
                val loginViewModel: LoginViewModel = viewModel(
                    factory = LoginViewModelFactory(container.sessionManager),
                )
                val context = LocalContext.current
                val settings by container.settingsStore.settings.collectAsState()
                LoginScreen(
                    state = loginViewModel.state.collectAsState().value,
                    language = settings.language,
                    onLanguageChange = container.settingsStore::setLanguage,
                    showSkip = accounts.isEmpty(),
                    onLocalProfileConfirmed = {
                        container.sessionManager.createOrActivateLocalProfile()
                    },
                    onConnect = { serverUrl ->
                        loginViewModel.connect(serverUrl) { url ->
                            context.startActivity(
                                Intent(context, LoginWebViewActivity::class.java)
                                    .putExtra(LoginWebViewActivity.EXTRA_LOGIN_URL, url),
                            )
                        }
                    },
                )
            }
            composable(ADD_ACCOUNT) {
                val loginViewModel: LoginViewModel = viewModel(
                    factory = LoginViewModelFactory(container.sessionManager),
                )
                val context = LocalContext.current
                val settings by container.settingsStore.settings.collectAsState()
                AddAccountScreen(
                    state = loginViewModel.state.collectAsState().value,
                    language = settings.language,
                    hasLocalProfile = accounts.any { it.credentials.isLocal },
                    onLanguageChange = container.settingsStore::setLanguage,
                    onLocalProfileSelected = {
                        container.sessionManager.createOrActivateLocalProfile()
                        navController.navigate(MAIN) {
                            popUpTo(navController.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onConnect = { serverUrl ->
                        loginViewModel.connect(serverUrl) { url ->
                            context.startActivity(
                                Intent(context, LoginWebViewActivity::class.java)
                                    .putExtra(LoginWebViewActivity.EXTRA_LOGIN_URL, url),
                            )
                        }
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(MAIN) {
                val tablet = LocalConfiguration.current.screenWidthDp >= 720
                if (tablet) {
                    TabletHomeScreen(
                        container = container,
                        localMode = credentials?.isLocal == true,
                        accountName = accountDisplayName(credentials),
                        accountUrl = if (credentials?.isLocal == true) "Lokal gespeichert" else credentials?.serverUrl.orEmpty(),
                        onOpenSearch = { navController.navigate(SEARCH) },
                        onOpenSettings = { navController.navigate(SETTINGS) },
                        onAddAccount = { navController.navigate(ADD_ACCOUNT) },
                        onManageAccounts = { navController.navigate(ACCOUNTS) },
                        onOpenTrash = { navController.navigate(TRASH) },
                        onCreateTask = { listId -> navController.navigate("task-detail/$listId") },
                        onOpenTask = { task -> navController.navigate("task-detail/${task.listId}?taskUid=${task.uid}") },
                    )
                } else {
                    val mainViewModel: MainViewModel = viewModel(
                        factory = MainViewModelFactory(container),
                    )
                    MainScreen(
                        state = mainViewModel.state.collectAsState().value,
                        shareState = mainViewModel.shareState.collectAsState().value,
                        lists = mainViewModel.lists.collectAsState().value,
                        openTaskCounts = mainViewModel.openTaskCounts.collectAsState().value,
                        accountName = accountDisplayName(credentials),
                        accountUrl = if (credentials?.isLocal == true) "Lokal gespeichert" else credentials?.serverUrl.orEmpty(),
                        localMode = credentials?.isLocal == true,
                        onSync = mainViewModel::sync,
                        onOpenSearch = { navController.navigate(SEARCH) },
                        onOpenSettings = { navController.navigate(SETTINGS) },
                        onAddAccount = { navController.navigate(ADD_ACCOUNT) },
                        onManageAccounts = { navController.navigate(ACCOUNTS) },
                        onOpenList = { list -> navController.navigate("task-list/${list.listId}") },
                        onOpenSmartView = { filter -> navController.navigate("smart-view/${filter.name}") },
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
                        onOpenTrash = { navController.navigate(TRASH) },
                    )
                }
            }
            composable(SEARCH) {
                val searchViewModel: SearchViewModel = viewModel(factory = SearchViewModelFactory(container.database.taskDao()))
                SearchScreen(
                    state = searchViewModel.state.collectAsState().value,
                    onQueryChange = searchViewModel::setQuery,
                    onBack = { navController.popBackStack() },
                    onOpenTask = { task -> navController.navigate("task-detail/${task.listId}?taskUid=${task.uid}") },
                )
            }
            composable(ACCOUNTS) {
                if (credentials == null) return@composable
                val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(container))
                AccountsScreen(
                    accounts = accounts.map { it.credentials },
                    activeAccountId = container.credentialStore.activeAccountId(),
                    onBack = { navController.popBackStack() },
                    onAddAccount = { navController.navigate(ADD_ACCOUNT) },
                    onSwitchAccount = container.sessionManager::switchAccount,
                    onRemoveAccount = container.sessionManager::removeAccount,
                    onLogout = settingsViewModel::logout,
                    onTransferLocalProfile = container.completeProfileTransferService::transfer,
                )
            }
            composable(SETTINGS) {
                val settingsViewModel: SettingsViewModel = viewModel(factory = SettingsViewModelFactory(container))
                val settingsScope = rememberCoroutineScope()
                SettingsScreen(
                    settings = container.settingsStore.settings.collectAsState().value,
                    syncStatus = container.syncStatusStore.status.collectAsState().value,
                    localMode = credentials?.isLocal == true,
                    onBack = { navController.popBackStack() },
                    onSync = settingsViewModel::sync,
                    onThemeChange = container.settingsStore::setThemeMode,
                    onDynamicColorChange = container.settingsStore::setDynamicColor,
                    onLanguageChange = container.settingsStore::setLanguage,
                    onTrashRetentionChange = { days ->
                        container.settingsStore.setTrashRetentionDays(days)
                        settingsScope.launch {
                            container.trashRepository.purgeExpired(
                                days,
                                container.effectiveTrashShowAllProfiles.first(),
                            )
                        }
                    },
                    onTrashShowAllProfilesChange = container.settingsStore::setTrashShowAllProfiles,
                )
            }
            composable(TRASH) {
                val trashViewModel: TrashViewModel = viewModel(
                    factory = TrashViewModelFactory(
                        container.trashRepository,
                        container.settingsStore,
                        container.trashShowAllProfilesOverride,
                        container.effectiveTrashShowAllProfiles,
                    ),
                )
                TrashScreen(
                    state = trashViewModel.state.collectAsState().value,
                    retentionDays = trashViewModel.retentionDays.collectAsState().value,
                    events = trashViewModel.events.collectAsState().value,
                    onEventsShown = trashViewModel::clearEvents,
                    onBack = { navController.popBackStack() },
                    onRestore = {},
                    onDeletePermanently = {},
                    onRestoreFromProfile = trashViewModel::restore,
                    onDeleteFromProfile = trashViewModel::deletePermanently,
                    onRestoreGroupFromProfile = trashViewModel::restoreGroup,
                    onDeleteGroupFromProfile = trashViewModel::deleteGroupPermanently,
                    onShowAllProfilesChange = trashViewModel::setSessionShowAllProfiles,
                )
            }
            composable(TASK_LIST, arguments = listOf(navArgument("listId") { type = NavType.StringType })) { entry ->
                val listId = entry.arguments?.getString("listId").orEmpty()
                val viewModel: TaskListViewModel = viewModel(
                    factory = TaskListViewModelFactory(
                        container.taskRepository, listId, TaskViewFilter.LIST, container.myDayRepository,
                        container.sharingRepository, container.listRepository, credentials?.loginName,
                    ),
                )
                val routeState = viewModel.state.collectAsState().value
                val coroutineScope = rememberCoroutineScope()
                val context = LocalContext.current
                TaskListScreen(
                    state = routeState,
                    localMode = credentials?.isLocal == true,
                    onBack = { navController.popBackStack() },
                    onCreateTask = { targetListId -> navController.navigate("task-detail/$targetListId") },
                    onQuickAddTask = viewModel::addQuickTask,
                    onOpenTask = { task -> navController.navigate("task-detail/${task.listId}?taskUid=${task.uid}") },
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
                        viewModel.leaveList(credentials?.loginName)
                        navController.popBackStack()
                    },
                    onRenameList = { name -> coroutineScope.launch { runCatching { container.listRepository.renameList(listId, name) } } },
                    onSetColor = { color -> coroutineScope.launch { runCatching { container.listRepository.setColor(listId, color) } } },
                    onDeleteList = {
                        coroutineScope.launch {
                            runCatching { container.listRepository.deleteList(listId) }
                            navController.popBackStack()
                        }
                    },
                    onPrintList = { ListPrinter.print(context, routeState.list, routeState.activeTasks + routeState.completedTasks) },
                    onSync = { if (credentials?.isLocal != true) SyncScheduler.enqueueOneTime(context) },
                    transferTargets = accounts.filterNot { it.credentials.isLocal },
                    onTransferList = container.listTransferService::transfer,
                    onTransferComplete = { deleteSource -> if (deleteSource) navController.popBackStack() },
                )
            }
            composable(SMART_VIEW, arguments = listOf(navArgument("filter") { type = NavType.StringType })) { entry ->
                val filter = runCatching { TaskViewFilter.valueOf(entry.arguments?.getString("filter").orEmpty()) }.getOrDefault(TaskViewFilter.TASKS)
                val viewModel: TaskListViewModel = viewModel(
                    factory = TaskListViewModelFactory(
                        container.taskRepository, null, filter, container.myDayRepository,
                        container.sharingRepository, container.listRepository, credentials?.loginName,
                    ),
                )
                val routeState = viewModel.state.collectAsState().value
                val context = LocalContext.current
                TaskListScreen(
                    state = routeState,
                    localMode = credentials?.isLocal == true,
                    onBack = { navController.popBackStack() },
                    onCreateTask = { targetListId -> navController.navigate("task-detail/$targetListId") },
                    onQuickAddTask = viewModel::addQuickTask,
                    onOpenTask = { task -> navController.navigate("task-detail/${task.listId}?taskUid=${task.uid}") },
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
                    onSharePerson = { _, _ -> },
                    onUnsharePerson = {},
                    onLeaveList = {},
                    onSetColor = {},
                    onDeleteList = {},
                    onSync = { if (credentials?.isLocal != true) SyncScheduler.enqueueOneTime(context) },
                )
            }
            composable(
                TASK_DETAIL,
                arguments = listOf(
                    navArgument("listId") { type = NavType.StringType },
                    navArgument("taskUid") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { entry ->
                val listId = entry.arguments?.getString("listId").orEmpty()
                val taskUid = entry.arguments?.getString("taskUid")
                val credentials = container.sessionManager.credentials.collectAsState().value
                val viewModel: TaskDetailViewModel = viewModel(factory = TaskDetailViewModelFactory(
                    container.taskRepository,
                    listId,
                    taskUid,
                    container.myDayRepository,
                    container.sessionManager,
                    credentials?.displayName ?: credentials?.loginName,
                    credentials?.loginName,
                    container.attachmentRepository,
                ))
                TaskDetailScreen(
                    state = viewModel.state.collectAsState().value,
                    onBack = { navController.popBackStack() },
                    onEdit = viewModel::edit,
                    onSave = { viewModel.save() },
                    onDelete = viewModel::delete,
                    onAddStep = viewModel::addStep,
                    onToggleStep = viewModel::toggleStep,
                    onDeleteStep = viewModel::deleteStep,
                    onPromoteStep = viewModel::promoteStep,
                    onToggleMyDay = viewModel::toggleMyDay,
                    onSearchPrincipals = viewModel::searchPrincipals,
                    onAssign = viewModel::assign,
                    onAddAttachment = viewModel::addAttachment,
                    onRemoveAttachment = viewModel::removeAttachment,
                    onOpenAttachment = viewModel::openAttachment,
                    onClearOpenedAttachment = viewModel::clearOpenedAttachment,
                    onAttachmentOpenFailure = viewModel::reportAttachmentOpenFailure,
                    localMode = credentials?.isLocal == true,
                )
            }
        }
    }
}

private fun accountDisplayName(credentials: de.todonc.data.security.AccountCredentials?): String =
    if (credentials?.isLocal == true) credentials.displayName ?: "Lokales Profil"
    else credentials?.displayName?.takeIf(String::isNotBlank) ?: credentials?.loginName.orEmpty()

private class SearchViewModelFactory(private val taskDao: de.todonc.data.local.dao.TaskDao) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = SearchViewModel(taskDao) as T
}

private class SettingsViewModelFactory(private val container: AppContainer) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
}
