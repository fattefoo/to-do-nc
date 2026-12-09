package de.todonc.ui.screen

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.todonc.domain.model.Task
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(org.robolectric.RobolectricTestRunner::class)
class SearchScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun searchResultOpensItsTask() {
        val task = Task(uid = "task-1", listId = "list-1", title = "Milch kaufen")
        var opened: Task? = null
        composeRule.setContent {
            SearchScreen(
                state = SearchUiState(query = "Milch", results = listOf(TaskSearchResult(task, "Einkauf"))),
                onQueryChange = {},
                onBack = {},
                onOpenTask = { opened = it },
            )
        }

        composeRule.onNodeWithText("Milch kaufen").performClick()
        assertEquals(task, opened)
        composeRule.onNodeWithContentDescription("Zurück").assertExists()
    }
}
