package de.todonc.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import de.todonc.data.caldav.Principal
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(org.robolectric.RobolectricTestRunner::class)
class ShareListDialogTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun showsExistingShareSearchesPrincipalAndCallsShareAction() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val existing = Share("list", "/principals/users/berta/", "Berta", true, true)
        val found = Principal("/principals/users/anna/", "Anna")
        var shared: Triple<Principal, Boolean, Boolean>? = null
        var searched: String? = null
        composeRule.setContent {
            ShareListDialog(
                list = list,
                shares = listOf(existing),
                searchResults = listOf(found),
                hasDescendants = true,
                onSearch = { searched = it },
                onShare = { principal, readOnly, recursive -> shared = Triple(principal, readOnly, recursive) },
                onUnshare = { _, _ -> },
                onDismiss = {},
            )
        }

        composeRule.onNodeWithText("Berta").assertIsDisplayed()
        composeRule.onNodeWithText("Lesen · angenommen").assertIsDisplayed()
        composeRule.onNodeWithTag("share-search-field").performTextInput("an")
        composeRule.onNodeWithText("Anna").performClick()
        composeRule.onNodeWithTag("share-write-access").performScrollTo().performClick()
        composeRule.onNodeWithText("Teilen").performClick()

        composeRule.runOnIdle {
            assertEquals("an", searched)
            assertEquals(Triple(found, false, true), shared)
        }
    }

    @Test
    fun showsEmptyStateWhenThereAreNoShares() {
        composeRule.setContent {
            ShareListDialog(
                list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0),
                shares = emptyList(),
                searchResults = emptyList(),
                hasDescendants = false,
                onSearch = {},
                onShare = { _, _, _ -> },
                onUnshare = { _, _ -> },
                onDismiss = {},
            )
        }
        composeRule.onNodeWithText("Noch nicht geteilt").assertIsDisplayed()
        composeRule.onAllNodesWithText("Auch Unterlisten teilen").assertCountEquals(0)
    }

    @Test
    fun confirmsBeforeRemovingAnExistingShare() {
        val share = Share("list", "/principals/users/berta/", "Berta", true, true)
        var removed: Pair<Share, Boolean>? = null
        composeRule.setContent {
            ShareListDialog(
                list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0),
                shares = listOf(share),
                searchResults = emptyList(),
                hasDescendants = true,
                onSearch = {},
                onShare = { _, _, _ -> },
                onUnshare = { target, recursive -> removed = target to recursive },
                onDismiss = {},
            )
        }

        composeRule.onNodeWithText("Entfernen").performClick()
        composeRule.onNodeWithText("Freigabe entfernen?").assertIsDisplayed()
        composeRule.onNodeWithTag("confirm-remove-share").performClick()

        composeRule.runOnIdle { assertEquals(share to true, removed) }
    }
}
