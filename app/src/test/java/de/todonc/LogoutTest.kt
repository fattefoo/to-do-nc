package de.todonc

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.sync.SyncScheduler
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LogoutTest {
    @Test
    fun logoutClearsCredentialsWorkersRemindersAndLocalDatabase() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
        val credentialStore = InMemoryCredentialStore()
        val container = AppContainer(context, "logout-test-${System.nanoTime()}.db", credentialStore)
        try {
            container.sessionManager.saveCredentials(AccountCredentials("https://cloud.example", "alice", "test"))
            container.database.taskListDao().insert(TaskListEntity("list", "/list/", "Test", "#3366FF", 0, null, null, null, false, false, null, null, null))
            SyncScheduler.schedulePeriodic(context)
            SyncScheduler.enqueueOneTime(context)
            context.getSharedPreferences("reminder_schedule", Context.MODE_PRIVATE).edit()
                .putStringSet("scheduled_uids", setOf("test-reminder"))
                .commit()

            container.logout()

            assertNull(credentialStore.load())
            assertNull(container.sessionManager.credentials.value)
            assertTrue(container.database.taskListDao().getAll().isEmpty())
            assertTrue(container.database.taskDao().getAll().isEmpty())
            assertTrue(context.getSharedPreferences("reminder_schedule", Context.MODE_PRIVATE)
                .getStringSet("scheduled_uids", emptySet()).orEmpty().isEmpty())
            assertEquals(
                androidx.work.WorkInfo.State.CANCELLED,
                WorkManager.getInstance(context).getWorkInfosForUniqueWork(SyncScheduler.ONE_TIME_WORK_NAME).get().single().state,
            )
        } finally {
            container.close()
        }
    }
}
