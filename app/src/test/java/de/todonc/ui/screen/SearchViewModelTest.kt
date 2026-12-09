package de.todonc.ui.screen

import androidx.lifecycle.ViewModelStore
import de.todonc.data.local.dao.TaskSearchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    @Test
    fun debouncesInputAndClearsResultsForAnEmptyQuery() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModelStore = ViewModelStore()
        val searchedQueries = mutableListOf<String>()
        try {
            val viewModel = SearchViewModel(
                searchTasks = { query -> searchedQueries += query; flowOf(emptyList()) },
                debounceMillis = 300,
            )
            viewModelStore.put("search", viewModel)
            assertEquals(SearchUiState(), viewModel.state.value)

            viewModel.setQuery("M")
            advanceTimeBy(150)
            viewModel.setQuery("Milch")
            advanceTimeBy(299)
            runCurrent()
            assertTrue(searchedQueries.isEmpty())

            advanceTimeBy(1)
            runCurrent()
            assertEquals(listOf("Milch"), searchedQueries)
            assertEquals(false, viewModel.state.value.isSearching)

            viewModel.setQuery("")
            assertEquals(SearchUiState(), viewModel.state.value)
            advanceTimeBy(300)
            runCurrent()
            assertEquals(listOf("Milch"), searchedQueries)
        } finally {
            viewModelStore.clear()
            Dispatchers.resetMain()
        }
    }
}
