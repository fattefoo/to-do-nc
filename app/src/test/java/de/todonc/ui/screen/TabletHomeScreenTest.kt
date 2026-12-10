package de.todonc.ui.screen

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.todonc.domain.model.TaskList
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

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

    @Test
    fun tabletQuickAddComposerSpansBothPanesAndRestoresFabWhenClosed() {
        val list = TaskList("tablet-list", "/list/", "Einkauf", "#3366FF", 0)
        var composerOpen by mutableStateOf(false)
        composeRule.setContent {
            TabletHomeLayout(
                leftWidth = 180.dp,
                composerOpen = composerOpen,
                onQuickAddRequested = { composerOpen = true },
                onDismissComposer = { composerOpen = false },
                onAddTask = { _, _, _, _ -> true },
                leftContent = { Text("Listenbereich") },
                detailContent = { showAddFab, onQuickAddRequested ->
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
                        onQuickAddRequested = onQuickAddRequested,
                    )
                },
            )
        }

        composeRule.onNodeWithTag("add-task-fab").performClick()
        composeRule.onAllNodesWithTag("quick-add-composer").assertCountEquals(1)
        composeRule.onAllNodesWithText("Aufgabe hinzufügen").assertCountEquals(1)
        composeRule.onNodeWithTag("add-task-fab").assertDoesNotExist()
        composeRule.onNodeWithTag("quick-add-title").assertIsDisplayed()

        val rootBounds = composeRule.onNodeWithTag("tablet-home-layout").fetchSemanticsNode().boundsInRoot
        val composerBounds = composeRule.onNodeWithTag("quick-add-composer").fetchSemanticsNode().boundsInRoot
        val density = composeRule.density
        val leftMargin = composerBounds.left - rootBounds.left
        val expectedMargin = with(density) { 10.dp.toPx() }
        assertTrue("Composer should start at its 10dp root margin", abs(leftMargin - expectedMargin) <= with(density) { 2.dp.toPx() })
        assertTrue("Composer should span wider than the left pane", composerBounds.width > with(density) { 180.dp.toPx() })

        composeRule.onNodeWithTag("quick-add-dismiss").performClick()
        composeRule.onNodeWithTag("quick-add-composer").assertDoesNotExist()
        composeRule.onNodeWithTag("add-task-fab").assertIsDisplayed()
    }
}
