package de.todonc.ui.screen

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountMenuTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun allOptionsUseOverviewAlignedFortyEightDpRowsWithEqualPitch() {
        composeRule.setContent {
            AccountMenu(Modifier.fillMaxSize(), onAddAccount = {}, onManageAccounts = {}, onOpenSettings = {})
        }
        composeRule.onNodeWithText("Konto hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithText("Konten verwalten").assertIsDisplayed()
        composeRule.onNodeWithText("Einstellungen").assertIsDisplayed()

        val rows = listOf("account-menu-add", "account-menu-manage", "account-menu-settings")
            .map { composeRule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val density = composeRule.density.density
        rows.forEach { row -> assertEquals(48f, row.height / density, 0.1f) }
        assertEquals(48f, (rows[1].top - rows[0].top) / density, 0.1f)
        assertEquals(48f, (rows[2].top - rows[1].top) / density, 0.1f)
    }
}
