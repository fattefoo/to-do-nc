package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.todonc.data.local.dao.TaskDao
import de.todonc.data.local.dao.TaskSearchRow
import de.todonc.data.local.toDomain
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@OptIn(FlowPreview::class)
class SearchViewModel internal constructor(
    private val searchTasks: (String) -> Flow<List<TaskSearchRow>>,
    private val debounceMillis: Long,
) : ViewModel() {
    constructor(taskDao: TaskDao) : this(taskDao::search, 300L)

    private val mutableQuery = MutableStateFlow("")
    private val mutableState = MutableStateFlow(SearchUiState())
    val state = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            mutableQuery.debounce(debounceMillis).distinctUntilChanged().collectLatest { query ->
                if (query.isBlank()) {
                    mutableState.value = SearchUiState(query = query)
                    return@collectLatest
                }
                mutableState.value = mutableState.value.copy(query = query, isSearching = true)
                searchTasks(query.trim()).collectLatest { rows ->
                    mutableState.value = SearchUiState(
                        query = query,
                        results = rows.map { TaskSearchResult(it.task.toDomain(), it.listName) },
                    )
                }
            }
        }
    }

    fun setQuery(query: String) {
        mutableQuery.value = query
        mutableState.value = if (query.isBlank()) SearchUiState() else mutableState.value.copy(query = query)
    }
}
