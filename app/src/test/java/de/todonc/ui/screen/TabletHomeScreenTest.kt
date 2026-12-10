package de.todonc.ui.screen

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import de.todonc.domain.model.TaskList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TabletHomeScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun tabletDetailPaneUsesFabInsteadOfBottomAddBar() {
        val list = TaskList("tablet-list", "/list/", "Einkauf", "#3366FF", 0)
        composeRule.setContent {
            TabletTwoPaneLayout(
                leftWidth = 180.dp,
                leftContent = { Text("Listenbereich") },
                detailContent = { showAddFab ->
                    TaskListScreen(
                        state = TaskListUiState(list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                        onBack = {},
                        showBack = false,
                        showAddFab = showAddFab,
                        onCreateTask = {},
                        onOpenTask = {},
                        onComplete = { _, _ -> },
                        onDelete = {},
                        onUndoDelete = {},
                    )
                },
            )
        }

        composeRule.onNodeWithText("Listenbereich").assertIsDisplayed()
        composeRule.onNodeWithTag("add-task-fab").assertIsDisplayed()
        composeRule.onAllNodesWithText("Aufgabe hinzufügen").assertCountEquals(0)
    }
}
