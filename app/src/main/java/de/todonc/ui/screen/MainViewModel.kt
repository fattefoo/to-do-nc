package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import de.todonc.AppContainer
import de.todonc.data.caldav.DavException
import de.todonc.data.caldav.Principal
import de.todonc.data.sync.SyncScheduler
import de.todonc.data.share.SharingException
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

data class ShareDialogState(
    val shares: List<Share> = emptyList(),
    val searchResults: List<Principal> = emptyList(),
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val isSaving: Boolean = false,
    val error: String? = null,
)

class MainViewModel(private val container: AppContainer) : ViewModel() {
    init {
        viewModelScope.launch { container.sessionManager.refreshProfile() }
    }

    val lists = container.taskRepository.observeLists()
        .map { discovered -> discovered.filterNot { it.isMyDay || it.readOnly } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val openTaskCounts = container.taskRepository.observeAllTasks()
        .map(::openTaskCountsByList)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val trashCount = container.trashRepository.observeCount(container.effectiveTrashShowAllProfiles)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val mutableState = MutableStateFlow(MainUiState())
    private val mutableShareState = MutableStateFlow(ShareDialogState())
    val shareState = mutableShareState.asStateFlow()
    val state = combine(mutableState, container.syncStatusStore.status) { uiState, syncStatus ->
        uiState.copy(
            isSyncing = syncStatus.isRunning,
            lastSyncAt = syncStatus.lastSuccessAt,
            lastError = syncStatus.lastError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun sync() {
        if (container.sessionManager.credentials.value?.isLocal != true) {
            SyncScheduler.enqueueOneTime(container.applicationContext)
        }
    }

    fun createList(name: String, color: String, parentListId: String?) = runListAction {
        container.listRepository.createList(name, color, parentListId)
    }

    fun renameList(listId: String, name: String) = runListAction {
        container.listRepository.renameList(listId, name)
    }

    fun setListColor(listId: String, color: String) = runListAction {
        container.listRepository.setColor(listId, color)
    }

    fun moveList(listId: String, parentListId: String?) = runListAction {
        container.listRepository.moveList(listId, parentListId)
    }

    fun deleteList(listId: String) = runListAction {
        container.listRepository.deleteList(listId)
    }

    fun setListOrder(listId: String, targetOrder: Int) = runListAction {
        val current = lists.value.firstOrNull { it.listId == listId } ?: error("Die Liste wurde nicht gefunden.")
        val siblings = lists.value.filter { it.parentListId == current.parentListId }
            .sortedWith(compareBy<TaskList>({ it.order }, { it.name.lowercase() }, { it.listId })).toMutableList()
        val currentIndex = siblings.indexOfFirst { it.listId == listId }
        if (targetOrder !in siblings.indices || currentIndex < 0 || targetOrder == currentIndex) return@runListAction
        val moved = siblings.removeAt(currentIndex)
        siblings.add(targetOrder, moved)
        siblings.forEachIndexed { index, sibling ->
            if (sibling.order != index) container.listRepository.setOrder(sibling.listId, index)
        }
    }

    private var principalSearch: Job? = null

    fun loadShares(list: TaskList) {
        viewModelScope.launch {
            mutableShareState.value = mutableShareState.value.copy(isLoading = true, error = null)
            try {
                val shares = container.sharingRepository.loadShares(list)
                mutableShareState.value = mutableShareState.value.copy(shares = shares, isLoading = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableShareState.value = mutableShareState.value.copy(isLoading = false, error = failure.message ?: "Freigaben konnten nicht geladen werden.")
            }
        }
    }

    fun searchPrincipals(query: String) {
        principalSearch?.cancel()
        if (query.trim().length < 2) {
            mutableShareState.value = mutableShareState.value.copy(searchResults = emptyList(), isSearching = false)
            return
        }
        principalSearch = viewModelScope.launch {
            delay(300)
            mutableShareState.value = mutableShareState.value.copy(isSearching = true, error = null)
            try {
                val results = container.sharingRepository.search(query)
                mutableShareState.value = mutableShareState.value.copy(searchResults = results, isSearching = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableShareState.value = mutableShareState.value.copy(isSearching = false, error = failure.message ?: "Benutzersuche fehlgeschlagen.")
            }
        }
    }

    fun shareList(list: TaskList, principal: Principal, readOnly: Boolean, recursive: Boolean) {
        runSharingAction("Freigabe erstellt") {
            container.sharingRepository.share(list, principal.href, readOnly, recursive)
            loadShares(list)
        }
    }

    fun unshareList(list: TaskList, share: Share, recursive: Boolean) {
        runSharingAction("Freigabe entfernt") {
            container.sharingRepository.unshare(list, share.principalHref, recursive)
            loadShares(list)
        }
    }

    private fun runSharingAction(successMessage: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            mutableShareState.value = mutableShareState.value.copy(isSaving = true, error = null)
            try {
                action()
                mutableShareState.value = mutableShareState.value.copy(isSaving = false)
                mutableState.value = mutableState.value.copy(message = successMessage, isError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = when (failure) {
                    is SharingException -> failure.message
                    is DavException -> when (failure.status) {
                        403 -> "Nur der Eigentümer darf teilen."
                        404 -> "Benutzer nicht gefunden."
                        429 -> "Nextcloud begrenzt gerade Freigaben."
                        else -> "Freigabe fehlgeschlagen."
                    }
                    else -> failure.message
                } ?: "Freigabe fehlgeschlagen."
                mutableShareState.value = mutableShareState.value.copy(isSaving = false, error = message)
            }
        }
    }

    private fun runListAction(action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
                mutableState.value = mutableState.value.copy(message = null, isError = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val message = if (failure is DavException && failure.status == 429) {
                    "Nextcloud erlaubt gerade keine neue Liste; später erneut versuchen."
                } else failure.message?.takeIf(String::isNotBlank) ?: "Listenänderung fehlgeschlagen."
                mutableState.value = mutableState.value.copy(message = message, isError = true)
            }
        }
    }
}

internal fun openTaskCountsByList(tasks: List<Task>): Map<String, Int> =
    tasks.asSequence()
        .filter { !it.isCompleted && it.status != TaskStatus.CANCELLED }
        .groupingBy(Task::listId)
        .eachCount()

class MainViewModelFactory(private val container: AppContainer) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(container) as T
}
