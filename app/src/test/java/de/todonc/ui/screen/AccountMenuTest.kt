package de.todonc.ui.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountMenuTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun allOptionsArePresentAndPixelAndTabletSpacingSharesItsInterItemValue() {
        assertEquals(24.dp, accountMenuSpacing(tablet = false))
        assertEquals(32.dp, accountMenuSpacing(tablet = true))
        composeRule.setContent {
            AccountMenu(Modifier.fillMaxSize(), onAddAccount = {}, onManageAccounts = {}, onOpenSettings = {})
        }
        composeRule.onNodeWithText("Konto hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithText("Konten verwalten").assertIsDisplayed()
        composeRule.onNodeWithText("Einstellungen").assertIsDisplayed()
    }

    @Test
    fun tabletItemsAreLargerThanPixelItems() {
        assertTrue(accountMenuItemVerticalPadding(true) > accountMenuItemVerticalPadding(false))
        assertTrue(accountMenuIconSize(true) > accountMenuIconSize(false))
    }
}
