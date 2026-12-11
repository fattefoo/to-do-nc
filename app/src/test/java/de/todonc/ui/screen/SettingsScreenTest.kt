package de.todonc.ui.screen

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.todonc.data.security.AccountCredentials
import de.todonc.data.settings.AppSettings
import de.todonc.data.sync.SyncStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(org.robolectric.RobolectricTestRunner::class)
class SettingsScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun showsGeneralSettingsWithoutAccountSection() {
        composeRule.setContent {
            SettingsScreen(
                settings = AppSettings(),
                syncStatus = SyncStatus(),
                onBack = {},
                onSync = {},
                onThemeChange = {},
                onDynamicColorChange = {},
            )
        }

        composeRule.onNodeWithText("Synchronisierung").assertExists()
        composeRule.onNodeWithText("Darstellung").assertExists()
    }

    @Test
    fun permanentTrashProfilesSwitchCallsSettingsHandler() {
        var changed: Boolean? = null
        composeRule.setContent {
            SettingsScreen(
                settings = AppSettings(),
                syncStatus = SyncStatus(),
                onBack = {},
                onSync = {},
                onThemeChange = {},
                onDynamicColorChange = {},
                onTrashShowAllProfilesChange = { changed = it },
            )
        }

        composeRule.onNodeWithTag("settings-trash-show-all").performScrollTo().performClick()
        assertEquals(true, changed)
    }

    @Test
    fun accountsScreenShowsAccountsAndConfirmsSwitchAndRemoval() {
        val first = AccountCredentials("https://cloud.example", "alice", "test", "Alice")
        val second = AccountCredentials("https://other.example", "bob", "test", "Bob")
        var switchedTo: String? = null
        var removed: String? = null
        var logoutCount = 0
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(first, second),
                activeAccountId = first.accountId,
                onBack = {},
                onAddAccount = {},
                onSwitchAccount = { switchedTo = it },
                onRemoveAccount = { removed = it },
                onLogout = { logoutCount++ },
            )
        }

        composeRule.onNodeWithText("https://cloud.example").assertExists()
        composeRule.onNodeWithText("Alice").assertExists()
        composeRule.onNodeWithTag("account-active-${first.accountId}", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("account-row-${second.accountId}").performClick()
        assertEquals(second.accountId, switchedTo)
        composeRule.onNodeWithTag("account-remove-${second.accountId}").performClick()
        composeRule.onNodeWithText("Lokale Daten dieses Kontos werden gelöscht.").assertExists()
        composeRule.onNodeWithTag("account-remove-confirm-${second.accountId}").performClick()
        assertEquals(second.accountId, removed)
        composeRule.onNodeWithText("Alle Konten abmelden").performScrollTo().performClick()
        composeRule.onNodeWithText("Alle Konten abmelden?").assertExists()
        composeRule.onNodeWithText("Abbrechen").performClick()
        assertEquals(0, logoutCount)
        composeRule.onNodeWithText("Alle Konten abmelden").performScrollTo().performClick()
        composeRule.onNodeWithTag("logout-confirm").performClick()
        assertEquals(1, logoutCount)
    }
}
