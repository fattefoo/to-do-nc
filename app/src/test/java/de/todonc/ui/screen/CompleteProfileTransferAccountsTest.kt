package de.todonc.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.todonc.data.security.AccountCredentials
import de.todonc.data.transfer.CompleteProfileTransferResult
import de.todonc.data.security.StoredAccount
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CompleteProfileTransferAccountsTest {
    @get:Rule val composeRule = createComposeRule()

    private val local = AccountCredentials.Local
    private val target = AccountCredentials("https://cloud.example", "alice", "test", "Alice")
    private val alternateTarget = AccountCredentials("https://other.example", "bob", "test", "Bob")

    @Test
    fun activeLocalProfileShowsTransferActionAndTargetDialog() {
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(local, target, alternateTarget),
                activeAccountId = local.accountId,
                onBack = {}, onAddAccount = {}, onSwitchAccount = {}, onRemoveAccount = {}, onLogout = {},
            )
        }

        composeRule.onNodeWithTag("account-transfer-local").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Lokales Profil übertragen?").assertIsDisplayed()
        composeRule.onNodeWithText("Alle lokalen Listen, Aufgaben, Unteraufgaben, Anhänge und Erinnerungen werden übertragen. Das lokale Profil und seine Daten werden erst nach einer vollständig erfolgreichen Übertragung entfernt.").assertIsDisplayed()
        composeRule.onNodeWithTag("account-transfer-target-selector").assertIsDisplayed()
    }

    @Test
    fun noTargetDisablesActionAndShowsMessage() {
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(local),
                activeAccountId = local.accountId,
                onBack = {}, onAddAccount = {}, onSwitchAccount = {}, onRemoveAccount = {}, onLogout = {},
            )
        }

        composeRule.onNodeWithTag("account-transfer-local").assertIsNotEnabled()
        composeRule.onNodeWithTag("account-transfer-no-target").assertIsDisplayed()
    }

    @Test
    fun inactiveLocalProfileDoesNotOfferTransferAction() {
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(local, target),
                activeAccountId = target.accountId,
                onBack = {}, onAddAccount = {}, onSwitchAccount = {}, onRemoveAccount = {}, onLogout = {},
            )
        }

        composeRule.onNodeWithTag("account-transfer-local").assertDoesNotExist()
    }

    @Test
    fun cancelDoesNotStartTransfer() {
        var transferCount = 0
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(local, target, alternateTarget),
                activeAccountId = local.accountId,
                onBack = {}, onAddAccount = {}, onSwitchAccount = {}, onRemoveAccount = {}, onLogout = {},
                onTransferLocalProfile = {
                    transferCount++
                    CompleteProfileTransferResult.Success(StoredAccount(target.accountId, target), 1)
                },
            )
        }

        composeRule.onNodeWithTag("account-transfer-local").performClick()
        composeRule.onNodeWithText("Abbrechen").performClick()
        assertEquals(0, transferCount)
    }

    @Test
    fun successfulFakeTransferRemovesLocalProfileOnlyAfterCallbackSucceeds() {
        var targetId: String? = null
        var removedAccountId: String? = null
        composeRule.setContent {
            AccountsScreen(
                accounts = listOf(local, target, alternateTarget),
                activeAccountId = local.accountId,
                onBack = {}, onAddAccount = {}, onSwitchAccount = {},
                onRemoveAccount = { removedAccountId = it }, onLogout = {},
                onTransferLocalProfile = { selectedId ->
                    targetId = selectedId
                    CompleteProfileTransferResult.Success(StoredAccount(alternateTarget.accountId, alternateTarget), 2)
                },
            )
        }

        composeRule.onNodeWithTag("account-transfer-local").performClick()
        composeRule.onNodeWithTag("account-transfer-target-selector").performClick()
        composeRule.onNodeWithTag("account-transfer-target-option-${alternateTarget.accountId}").performClick()
        composeRule.onNodeWithTag("account-transfer-confirm").performClick()
        composeRule.waitUntil(5_000) { removedAccountId != null }
        assertEquals(alternateTarget.accountId, targetId)
        assertEquals(AccountCredentials.LOCAL_ACCOUNT_ID, removedAccountId)
    }
}
