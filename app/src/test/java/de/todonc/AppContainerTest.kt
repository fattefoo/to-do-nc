package de.todonc

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.security.AccountCredentials
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AppContainerTest {
    @Test
    fun createsRoomAndAnEmptySession() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context, "container-test.db", InMemoryCredentialStore())
        try {
            assertNull(container.sessionManager.credentials.value)
            assertEquals(emptyList<Any>(), container.database.taskListDao().getAll())
        } finally {
            container.close()
        }
    }

    @Test
    fun databaseNameKeepsLegacyDatabaseAndSeparatesNewAccounts() {
        assertEquals("to-do-nc.db", accountDatabaseName("legacy", "legacy"))
        assertEquals("to-do-nc.db", accountDatabaseName(null, "legacy"))
        assertEquals("to-do-nc-db2.db", accountDatabaseName("db2", "legacy"))
        assertEquals("to-do-nc-db2.db", accountDatabaseName("db2", "legacy"))
    }

    @Test
    fun sessionManagerPublishesSwitchesAndRemovesAccounts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = InMemoryCredentialStore()
        val legacy = AccountCredentials("https://cloud.example.test", "alice", "secret-a")
        val other = AccountCredentials("https://cloud.example.test", "bob", "secret-b")
        store.save(legacy)
        store.save(other)
        val container = AppContainer(context, "session-manager-test.db", store)
        val manager = SessionManager(store, OkHttpClient(), container.syncStore)
        try {
            assertEquals(2, manager.accounts.value.size)
            manager.switchAccount(legacy.accountId)
            assertEquals(legacy, manager.credentials.value)
            assertEquals(legacy.accountId, store.activeAccountId())
            manager.removeAccount(legacy.accountId)
            assertEquals(other, manager.credentials.value)
            assertEquals(listOf(other.accountId), manager.accounts.value.map { it.id })
            assertEquals(legacy.accountId, store.legacyAccountId())
        } finally {
            container.close()
        }
    }
}
