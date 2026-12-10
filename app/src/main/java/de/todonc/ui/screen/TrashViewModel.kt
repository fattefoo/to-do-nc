package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import de.todonc.data.repo.TrashGroup
import de.todonc.data.repo.TrashRepository
import de.todonc.data.settings.SettingsStore
import de.todonc.domain.model.Task
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TrashUiState(
    val groups: List<TrashGroup> = emptyList(),
    val message: String? = null,
    val isError: Boolean = false,
)

class TrashViewModel(
    private val repository: TrashRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    val state: StateFlow<TrashUiState> = repository.observeGroups()
        .map { TrashUiState(groups = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    val retentionDays = settingsStore.settings
        .map { it.trashRetentionDays }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 30)

    private val _events = MutableStateFlow<TrashUiState?>(null)
    val events: StateFlow<TrashUiState?> = _events.asStateFlow()

    init {
        viewModelScope.launch {
            repository.purgeExpired(settingsStore.settings.value.trashRetentionDays)
        }
    }

    fun restore(task: Task) {
        viewModelScope.launch {
            try {
                repository.restore(task)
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

    fun restoreGroup(listId: String) {
        viewModelScope.launch {
            try {
                repository.restoreGroup(listId)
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

    fun deleteGroupPermanently(listId: String) {
        viewModelScope.launch {
            try {
                repository.deleteGroupPermanently(listId)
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

    fun deletePermanently(task: Task) {
        viewModelScope.launch {
            try {
                repository.deletePermanently(task)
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
            repository.purgeExpired(settingsStore.settings.value.trashRetentionDays)
        }
    }
}

class TrashViewModelFactory(
    private val repository: TrashRepository,
    private val settingsStore: SettingsStore,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        TrashViewModel(repository, settingsStore) as T
}
