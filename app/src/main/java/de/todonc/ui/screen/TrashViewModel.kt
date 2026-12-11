package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import de.todonc.data.repo.TrashGroup
import de.todonc.data.repo.ProfileAwareTrashRepository
import de.todonc.data.settings.SettingsStore
import de.todonc.domain.model.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

data class TrashUiState(
    val groups: List<TrashGroup> = emptyList(),
    val showAllProfiles: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

class TrashViewModel(
    private val repository: ProfileAwareTrashRepository,
    private val settingsStore: SettingsStore,
    private val sessionOverride: MutableStateFlow<Boolean?>,
    effectiveShowAllProfiles: kotlinx.coroutines.flow.Flow<Boolean>,
) : ViewModel() {
    private val effective = effectiveShowAllProfiles.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        settingsStore.settings.value.trashShowAllProfiles,
    )

    val state: StateFlow<TrashUiState> = combine(
        repository.observeGroups(effectiveShowAllProfiles),
        effectiveShowAllProfiles,
    ) { groups, showAll -> TrashUiState(groups = groups, showAllProfiles = showAll) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    val retentionDays = settingsStore.settings
        .map { it.trashRetentionDays }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 30)

    private val _events = MutableStateFlow<TrashUiState?>(null)
    val events: StateFlow<TrashUiState?> = _events.asStateFlow()

    init {
        viewModelScope.launch {
            combine(settingsStore.settings, effectiveShowAllProfiles) { settings, showAll ->
                settings.trashRetentionDays to showAll
            }.collectLatest { (days, showAll) -> repository.purgeExpired(days, showAll) }
        }
    }

    fun setSessionShowAllProfiles(enabled: Boolean) {
        sessionOverride.value = enabled
    }

    fun restore(task: Task, profileId: String) {
        viewModelScope.launch {
            try {
                repository.restore(task, profileId)
                _events.value = TrashUiState(message = "Aufgabe wiederhergestellt")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _events.value = TrashUiState(
                    message = failure.message ?: "Aufgabe konnte nicht wiederhergestellt werden",
                    isError = true,
                )
            }
        }
    }

    fun restoreGroup(listId: String, profileId: String) {
        viewModelScope.launch {
            try {
                repository.restoreGroup(listId, profileId)
                _events.value = TrashUiState(message = "Liste wiederhergestellt")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _events.value = TrashUiState(
                    message = failure.message ?: "Liste konnte nicht wiederhergestellt werden",
                    isError = true,
                )
            }
        }
    }

    fun deleteGroupPermanently(listId: String, profileId: String) {
        viewModelScope.launch {
            try {
                repository.deleteGroupPermanently(listId, profileId)
                _events.value = TrashUiState(message = "Liste endgültig gelöscht")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _events.value = TrashUiState(
                    message = failure.message ?: "Liste konnte nicht gelöscht werden",
                    isError = true,
                )
            }
        }
    }

    fun deletePermanently(task: Task, profileId: String) {
        viewModelScope.launch {
            try {
                repository.deletePermanently(task, profileId)
                _events.value = TrashUiState(message = "Aufgabe endgültig gelöscht")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                _events.value = TrashUiState(
                    message = failure.message ?: "Aufgabe konnte nicht gelöscht werden",
                    isError = true,
                )
            }
        }
    }

    fun clearEvents() {
        _events.value = null
    }

    fun purgeExpired() {
        viewModelScope.launch {
            repository.purgeExpired(
                settingsStore.settings.value.trashRetentionDays,
                effective.value,
            )
        }
    }
}

class TrashViewModelFactory(
    private val repository: ProfileAwareTrashRepository,
    private val settingsStore: SettingsStore,
    private val sessionOverride: MutableStateFlow<Boolean?>,
    private val effectiveShowAllProfiles: kotlinx.coroutines.flow.Flow<Boolean>,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        TrashViewModel(repository, settingsStore, sessionOverride, effectiveShowAllProfiles) as T
}
