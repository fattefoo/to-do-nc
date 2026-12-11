package de.todonc

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.settings.AppLanguage
import de.todonc.ui.navigation.ToDoNCNavHost
import de.todonc.ui.theme.ToDoNCTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountAddNavigationTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var container: AppContainer
    private lateinit var credentialStore: InMemoryCredentialStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        credentialStore = InMemoryCredentialStore()
        container = newContainer(credentialStore)
        container.settingsStore.setLanguage(AppLanguage.GERMAN)
    }

    @After
    fun tearDown() {
        container.close()
    }

    @Test
    fun localOnlyAccountCanNavigateToNextcloudLoginFromAddAccount() {
        container.sessionManager.createOrActivateLocalProfile()
        showApp()

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").performClick()
        composeRule.onNodeWithTag("add-account-local").assertDoesNotExist()
        composeRule.onNodeWithText("Nextcloud-Profil").assertIsDisplayed()
        composeRule.onNodeWithTag("local-mode-skip").assertDoesNotExist()

        composeRule.onNodeWithTag("add-account-nextcloud").performClick()
        composeRule.onNodeWithText("Nextcloud-Server").assertIsDisplayed()
        composeRule.onNodeWithText("Mit Nextcloud verbinden").assertIsDisplayed()
        composeRule.onNodeWithTag("local-mode-skip").assertDoesNotExist()
        assertEquals(1, container.sessionManager.accounts.value.size)
        assertEquals(true, container.sessionManager.credentials.value?.isLocal)
    }

    @Test
    fun existingLocalProfileHidesLocalCreationActionAndOffersOnlyNextcloud() {
        container.sessionManager.createOrActivateLocalProfile()
        showApp()

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").performClick()
        composeRule.onNodeWithTag("add-account-local").assertDoesNotExist()
        composeRule.onNodeWithTag("add-account-nextcloud").assertIsDisplayed()
        composeRule.onNodeWithTag("add-account-cancel").assertIsDisplayed()

        assertEquals(1, container.sessionManager.accounts.value.size)
        assertEquals(AccountCredentials.LOCAL_ACCOUNT_ID, container.sessionManager.credentials.value?.accountId)
    }

    @Test
    fun firstRunWithoutProfilesStillShowsSkipAndCanCreateOneLocalProfile() {
        showApp()

        composeRule.onNodeWithTag("local-mode-skip").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("local-mode-confirm").performClick()
        composeRule.waitForIdle()

        assertEquals(1, container.sessionManager.accounts.value.size)
        assertEquals(true, container.sessionManager.credentials.value?.isLocal)
    }

    private fun showApp() {
        composeRule.setContent {
            ToDoNCTheme(container.settingsStore) {
                Surface(modifier = Modifier) {
                    ToDoNCNavHost(container)
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun newContainer(store: InMemoryCredentialStore): AppContainer {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return AppContainer(context, "account-add-${System.nanoTime()}.db", store)
    }
}
