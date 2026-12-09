package de.todonc.ui.screen

import de.todonc.ui.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import de.todonc.ui.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import de.todonc.domain.model.Due
import de.todonc.domain.model.Task
import java.time.format.DateTimeFormatter

data class TaskSearchResult(val task: Task, val listName: String)

data class SearchUiState(
    val query: String = "",
    val results: List<TaskSearchResult> = emptyList(),
    val isSearching: Boolean = false,
)

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onBack: () -> Unit,
    onOpenTask: (Task) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusReady by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focusReady = true }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Suche") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = t("Zurück"))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = state.query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("search-field")
                    .then(if (focusReady) Modifier.focusRequester(focusRequester) else Modifier),
                singleLine = true,
                label = { Text("Aufgaben suchen") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                colors = OutlinedTextFieldDefaults.colors(cursorColor = MaterialTheme.colorScheme.primary),
            )
            LaunchedEffect(focusReady) {
                if (focusReady) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                }
            }
            when {
                state.query.isBlank() -> Text("Suche nach Aufgaben…", Modifier.padding(top = 24.dp))
                state.isSearching -> CircularProgressIndicator(Modifier.padding(24.dp))
                state.results.isEmpty() -> Text("Keine Treffer", Modifier.padding(top = 24.dp))
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(state.results, key = { it.task.uid }) { result ->
                        Column(
                            Modifier.fillMaxWidth().clickable { onOpenTask(result.task) }
                                .padding(vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(result.task.title, style = MaterialTheme.typography.titleMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(result.listName, style = MaterialTheme.typography.bodyMedium)
                                result.task.due?.let { Text(it.searchLabel(), style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Due.searchLabel(): String = when (this) {
    is Due.AllDay -> DateTimeFormatter.ofPattern("dd.MM.yyyy").format(date)
    is Due.AtTime -> DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").format(dateTime)
}
