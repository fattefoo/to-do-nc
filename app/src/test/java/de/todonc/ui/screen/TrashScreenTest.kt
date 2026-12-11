package de.todonc.ui.screen

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.todonc.data.repo.TrashGroup
import de.todonc.domain.model.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class TrashScreenTest {
    @get:Rule val composeRule = createComposeRule()

    private val task = Task(
        uid = "trashed",
        listId = "list",
        title = "Alte Aufgabe",
        deletedAt = Instant.parse("2026-12-10T10:00:00Z"),
    )

    @Test
    fun groupedTaskCanBeRestoredOrPermanentlyDeleted() {
        var restored: Task? = null
        var permanentlyDeleted: Task? = null
        composeRule.setContent {
            TrashScreen(
                state = TrashUiState(groups = listOf(TrashGroup("list", "Einkauf", listOf(task)))),
                retentionDays = 30,
                onBack = {},
                onRestore = { restored = it },
                onDeletePermanently = { permanentlyDeleted = it },
            )
        }

        composeRule.onNodeWithText("Einkauf").assertExists()
        composeRule.onNodeWithText("Alte Aufgabe").assertExists()
        composeRule.onNodeWithText("30 Tage", substring = true).assertExists()

        composeRule.onNodeWithTag("trash-restore-trashed").performClick()
        assertEquals(task.uid, restored?.uid)

        composeRule.onNodeWithTag("trash-delete-trashed").performClick()
        composeRule.onNodeWithText("Endgültig löschen?").assertExists()
        composeRule.onNodeWithText("Endgültig löschen").performClick()
        assertTrue(permanentlyDeleted?.uid == task.uid)
    }

    @Test
    fun trashGroupsCollapseAndExpandTheirTasks() {
        composeRule.setContent {
            TrashScreen(
                state = TrashUiState(groups = listOf(TrashGroup("list", "Einkauf", listOf(task)))),
                retentionDays = 30,
                onBack = {},
                onRestore = {},
                onDeletePermanently = {},
            )
        }

        composeRule.onNodeWithText("Alte Aufgabe").assertExists()
        composeRule.onNodeWithText("Einkauf").performClick()
        composeRule.onAllNodesWithText("Alte Aufgabe").assertCountEquals(0)
        composeRule.onNodeWithText("Einkauf").performClick()
        composeRule.onNodeWithText("Alte Aufgabe").assertExists()
    }

    @Test
    fun sessionToggleAndProfileLabelsAreShownInCombinedMode() {
        var toggleValue: Boolean? = null
        val group = TrashGroup("other-list", "Archiv", listOf(task), profileId = "nextcloud", profileName = "Alice")
        val activeGroup = TrashGroup("local-list", "Lokal", emptyList(), profileId = "local", profileName = "Lokal")
        composeRule.setContent {
            TrashScreen(
                state = TrashUiState(groups = listOf(group, activeGroup), showAllProfiles = true),
                retentionDays = 30,
                onBack = {},
                onRestore = {},
                onDeletePermanently = {},
                onShowAllProfilesChange = { toggleValue = it },
            )
        }

        composeRule.onNodeWithTag("trash-show-all").performClick()
        composeRule.onNodeWithText("Alice").assertExists()
        assertEquals(false, toggleValue)
    }
}
