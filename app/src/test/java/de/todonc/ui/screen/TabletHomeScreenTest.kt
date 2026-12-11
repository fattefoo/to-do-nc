package de.todonc.ui.screen

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.todonc.domain.model.TaskList
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
class TabletHomeScreenTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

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

    @Test
    fun tabletAccountOverlayStartsAtHeaderAndCoversOverviewUntilDismissed() {
        val tabletConfiguration = Configuration().apply {
            screenWidthDp = 1200
            screenHeightDp = 1600
        }
        val list = TaskList("tablet-list", "/tablet-list/", "Einkauf", "#3366FF", 0)
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides tabletConfiguration) {
                MainScreen(
                    state = MainUiState(),
                    lists = listOf(list),
                    accountName = "Tablet-Konto",
                    accountUrl = "cloud.example",
                    onSync = {},
                )
            }
        }

        assertOverviewVisible()
        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithText("Konten verwalten").assertIsDisplayed()
        composeRule.onNodeWithTag("account-menu-settings").assertIsDisplayed()
        composeRule.onAllNodesWithText("Tablet-Konto").assertCountEquals(1)
        val headerBounds = composeRule.onNodeWithTag("account-header").fetchSemanticsNode().boundsInRoot
        val overlayBounds = composeRule.onNodeWithTag("account-menu-overlay").fetchSemanticsNode().boundsInRoot
        val rootBounds = composeRule.onNodeWithTag("main-screen-root").fetchSemanticsNode().boundsInRoot
        val myDayBounds = composeRule.onNodeWithTag("smart-view-MY_DAY").fetchSemanticsNode().boundsInRoot
        assertTrue("Overlay starts exactly at header bottom", abs(overlayBounds.top - headerBounds.bottom) <= 1f)
        assertTrue("Overlay matches the left-pane header width", abs(overlayBounds.width - headerBounds.width) <= 1f)
        assertTrue("Overlay reaches the bottom of the left pane", abs(overlayBounds.bottom - rootBounds.bottom) <= 1f)
        assertTrue("Overlay covers the overview beginning with Mein Tag", overlayBounds.top <= myDayBounds.top && overlayBounds.bottom > myDayBounds.top)

        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Konto hinzufügen").assertDoesNotExist()
        assertOverviewVisible()

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("account-menu-close").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").assertDoesNotExist()
        assertOverviewVisible()
    }

    private fun assertOverviewVisible() {
        composeRule.onNodeWithText("Tablet-Konto").assertIsDisplayed()
        composeRule.onNodeWithTag("smart-view-MY_DAY").assertIsDisplayed()
        composeRule.onNodeWithTag("smart-view-TASKS").assertIsDisplayed()
        composeRule.onNodeWithTag("smart-view-PLANNED").assertIsDisplayed()
        composeRule.onNodeWithTag("smart-view-IMPORTANT").assertIsDisplayed()
        composeRule.onNodeWithTag("list-tree").assertIsDisplayed()
        composeRule.onNodeWithTag("trash-entry").assertIsDisplayed()
        composeRule.onNodeWithText("Noch nicht synchronisiert").assertIsDisplayed()
    }
}
