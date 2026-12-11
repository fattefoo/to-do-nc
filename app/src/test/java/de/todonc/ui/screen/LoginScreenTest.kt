package de.todonc.ui.screen

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.robolectric.RobolectricTestRunner
import org.junit.runner.RunWith
import de.todonc.data.settings.AppLanguage
import de.todonc.ui.LocalLanguage

@RunWith(RobolectricTestRunner::class)
class LoginScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun showsEmptyServerFieldWithExample() {
        composeRule.setContent { LoginScreen(onConnect = {}) }
        composeRule.onNodeWithText("Nextcloud-Server").assertIsDisplayed()
        composeRule.onNodeWithTag(SERVER_URL_TAG).assertIsDisplayed()
        composeRule.onNodeWithText("https:// wird automatisch ergänzt").assertIsDisplayed()
        composeRule.onNodeWithText("Mit Nextcloud verbinden").assertIsEnabled()
    }

    @Test
    fun englishLabelsAreRenderedWhenEnglishIsActive() {
        composeRule.setContent {
            CompositionLocalProvider(LocalLanguage provides AppLanguage.ENGLISH) {
                LoginScreen(onConnect = {})
            }
        }
        composeRule.onNodeWithText("Connect to Nextcloud").assertIsDisplayed()
        composeRule.onNodeWithText("https:// is added automatically").assertIsDisplayed()
    }

    @Test
    fun prependsHttpsWhenSchemeIsMissing() {
        var submitted: String? = null
        composeRule.setContent { LoginScreen(onConnect = { submitted = it }) }
        composeRule.onNodeWithTag(SERVER_URL_TAG).performTextReplacement("cloud.example.com")
        composeRule.onNodeWithText("Mit Nextcloud verbinden").performClick()
        composeRule.runOnIdle { assertEquals("https://cloud.example.com", submitted) }
    }

    @Test
    fun connectReturnsEnteredServerAndShowsErrorState() {
        var submitted: String? = null
        composeRule.setContent {
            LoginScreen(
                state = LoginUiState(message = "Anmeldung fehlgeschlagen", isError = true),
                onConnect = { submitted = it },
            )
        }
        composeRule.onNodeWithTag(SERVER_URL_TAG).performTextReplacement("https://example.test")
        composeRule.onNodeWithText("Mit Nextcloud verbinden").performClick()
        composeRule.runOnIdle { assertEquals("https://example.test", submitted) }
        composeRule.onNodeWithText("Anmeldung fehlgeschlagen").assertIsDisplayed()
    }

    @Test
    fun localSkipShowsNoticeAndOnlyConfirmsAfterAcceptance() {
        var confirmed = 0
        composeRule.setContent { LoginScreen(onConnect = {}, onLocalProfileConfirmed = { confirmed++ }) }
        composeRule.onNodeWithTag("local-mode-skip").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Deine Daten werden nur auf diesem Gerät gespeichert. Du kannst sie später in ein Nextcloud-Konto übertragen.").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(0, confirmed) }
        composeRule.onNodeWithText("Abbrechen").performClick()
        composeRule.runOnIdle { assertEquals(0, confirmed) }
        composeRule.onNodeWithTag("local-mode-skip").performClick()
        composeRule.onNodeWithTag("local-mode-confirm").performClick()
        composeRule.runOnIdle { assertEquals(1, confirmed) }
    }

    @Test
    fun addAccountOffersLocalAndNextcloudWithoutSkip() {
        composeRule.setContent {
            AddAccountScreen(
                state = LoginUiState(),
                language = AppLanguage.SYSTEM,
                hasLocalProfile = false,
                onLanguageChange = {},
                onLocalProfileSelected = {},
                onConnect = {},
                onBack = {},
            )
        }
        composeRule.onNodeWithText("Lokales Profil").assertIsDisplayed()
        composeRule.onNodeWithText("Nextcloud-Profil").assertIsDisplayed()
        composeRule.onNodeWithTag("local-mode-skip").assertDoesNotExist()

        composeRule.onNodeWithTag("add-account-nextcloud").performClick()
        composeRule.onNodeWithText("Nextcloud-Server").assertIsDisplayed()
        composeRule.onNodeWithTag("local-mode-skip").assertDoesNotExist()
    }
}
