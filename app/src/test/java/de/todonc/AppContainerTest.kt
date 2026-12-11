package de.todonc

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.Task
import de.todonc.widget.WidgetRepository
import de.todonc.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun trashSessionOverrideIsNotPersistedAcrossContainers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = AppContainer(context, "trash-override-test.db", InMemoryCredentialStore())
        first.trashShowAllProfilesOverride.value = true
        first.settingsStore.setTrashShowAllProfiles(false)
        assertEquals(true, first.effectiveTrashShowAllProfiles.first())
        first.settingsStore.setTrashShowAllProfiles(true)
        assertEquals(true, first.effectiveTrashShowAllProfiles.first())
        first.close()

        val restarted = AppContainer(context, "trash-override-test.db", InMemoryCredentialStore())
        try {
            assertNull(restarted.trashShowAllProfilesOverride.value)
            assertEquals(true, restarted.effectiveTrashShowAllProfiles.first())
        } finally {
            restarted.settingsStore.setTrashShowAllProfiles(false)
            restarted.close()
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

    @Test
    fun localProfileUsesSeparateDatabaseAndRoomOnlyCalendarOperations() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = InMemoryCredentialStore().apply { save(AccountCredentials.Local) }
        val container = AppContainer(context, "local-profile-test.db", store)
        try {
            assertEquals("to-do-nc-local.db", accountDatabaseName(store.activeAccountId(), store.legacyAccountId()))
            container.sessionManager.createOrActivateLocalProfile()
            container.sessionManager.createOrActivateLocalProfile()
            assertEquals(1, container.sessionManager.accounts.value.size)
            assertTrue(container.sessionManager.credentials.value?.isLocal == true)
            assertEquals(de.todonc.data.sync.SyncSummary(), container.sessionManager.sync())
            val parent = container.listRepository.createList("Parent", "#3366FF", null)
            assertTrue(parent.href.startsWith("local://lists/"))
            val child = container.listRepository.createList("Child", "#3366FF", parent.listId)
            container.listRepository.renameList(child.listId, "Renamed")
            container.listRepository.setColor(child.listId, "#112233")
            container.listRepository.moveList(child.listId, null)
            container.listRepository.deleteList(child.listId)
            assertTrue(container.syncStore.getListIncludingTrash(child.listId)?.deletedAt != null)
            container.listRepository.restoreDeletedList(child.listId)
            assertEquals("Renamed", container.syncStore.getList(child.listId)?.name)

            val firstMyDay = container.myDayRepository.ensureCalendar()
            val secondMyDay = container.myDayRepository.ensureCalendar()
            assertEquals(firstMyDay.listId, secondMyDay.listId)
            assertEquals(1, container.syncStore.getLists().count { it.isMyDay })
        } finally {
            container.close()
        }
    }

    @Test
    fun localDatabaseChangesRefreshTheWidgetSnapshot() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = InMemoryCredentialStore().apply { save(AccountCredentials.Local) }
        val container = AppContainer(context, "local-widget-test.db", store)
        val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val snapshots = Channel<de.todonc.widget.ScopedWidgetData>(Channel.UNLIMITED)
        try {
            val list = container.listRepository.createList("Widget list", "#3366FF", null)
            WidgetUpdater.refreshOnLocalDatabaseChanges(
                refreshScope,
                container.database,
                emitInitialState = true,
            ) {
                snapshots.send(WidgetRepository(container.database).loadScope(list.listId))
            }
            val initial = withTimeout(5_000) { snapshots.receive() }
            assertEquals("Widget list", initial.title)
            assertEquals(0, initial.openTaskCount)

            container.listRepository.renameList(list.listId, "Updated widget list")
            container.taskRepository.createTask(
                container.syncStore.getList(list.listId)!!,
                Task("widget-task", list.listId, "Local task"),
            )

            val updated = withTimeout(5_000) { snapshots.receive() }
            assertEquals("Updated widget list", updated.title)
            assertEquals(1, updated.openTaskCount)
        } finally {
            refreshScope.cancel()
            container.close()
        }
    }
}
