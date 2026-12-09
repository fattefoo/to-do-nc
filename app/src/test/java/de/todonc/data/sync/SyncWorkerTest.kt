package de.todonc.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import de.todonc.data.caldav.DavException
import de.todonc.data.security.AccountCredentials
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncWorkerTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val credentials = AccountCredentials("https://example.test", "test-user", "")
    private lateinit var statusStore: SyncStatusStore

    @Before
    fun clearStatus() {
        context.getSharedPreferences("sync_status", Context.MODE_PRIVATE).edit().clear().commit()
        statusStore = SyncStatusStore(context)
    }

    @Test
    fun recordsSuccessfulSync() = runBlocking {
        val worker = worker(FakeDependencies(statusStore, credentials, SyncRunner { SyncSummary() }))

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals("test-user", FakeDependencies.lastCredentials?.loginName)
        assertFalse(statusStore.status.value.isRunning)
        assertTrue(statusStore.status.value.lastSuccessAt != null)
        assertEquals(null, statusStore.status.value.lastError)
    }

    @Test
    fun retriesOnNetworkIOException() = runBlocking {
        val worker = worker(FakeDependencies(statusStore, credentials, SyncRunner { throw IOException("offline") }))

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Retry)
        assertEquals("Verbindung fehlgeschlagen; erneuter Versuch ausstehend", statusStore.status.value.lastError)
        assertFalse(statusStore.status.value.isRunning)
    }

    @Test
    fun failsAndRequestsReauthenticationOnUnauthorizedResponse() = runBlocking {
        val worker = worker(FakeDependencies(statusStore, credentials, SyncRunner { throw DavException(401, null) }))

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals("Anmeldung prüfen", statusStore.status.value.lastError)
        assertFalse(statusStore.status.value.isRunning)
    }

    @Test
    fun succeedsWithoutCredentialsAndDoesNotRunSync() = runBlocking {
        val dependencies = FakeDependencies(statusStore, null, SyncRunner { error("runner should not execute") })
        val worker = worker(dependencies)

        assertTrue(worker.doWork() is ListenableWorker.Result.Success)
        assertEquals(null, statusStore.status.value.lastAttemptAt)
    }

    private fun worker(dependencies: SyncWorkerDependencies): SyncWorker =
        TestListenableWorkerBuilder.from(context, SyncWorker::class.java).build().also {
            it.dependenciesOverride = dependencies
        }

    private class FakeDependencies(
        override val statusStore: SyncStatusStore,
        private val credentials: AccountCredentials?,
        private val runner: SyncRunner,
    ) : SyncWorkerDependencies {
        override fun loadCredentials(): AccountCredentials? = credentials.also { lastCredentials = it }
        override fun createRunner(credentials: AccountCredentials): SyncRunner = runner

        companion object {
            var lastCredentials: AccountCredentials? = null
        }
    }
}
