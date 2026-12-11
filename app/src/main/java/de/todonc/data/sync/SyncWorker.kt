package de.todonc.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.todonc.ToDoNCApp
import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.DavException
import de.todonc.data.security.AccountCredentials
import de.todonc.data.reminder.ReminderRescheduleWork
import de.todonc.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

fun interface SyncRunner {
    suspend fun sync(): SyncSummary
}

interface SyncWorkerDependencies {
    val statusStore: SyncStatusStore
    fun loadCredentials(): AccountCredentials?
    fun createRunner(credentials: AccountCredentials): SyncRunner
    fun enqueueReminderReschedule() = Unit
    suspend fun updateWidgets() = Unit
    suspend fun purgeTrash() = Unit
}

private class AppSyncWorkerDependencies(context: Context) : SyncWorkerDependencies {
    private val container = (context.applicationContext as ToDoNCApp).container
    override val statusStore: SyncStatusStore get() = container.syncStatusStore

    override fun loadCredentials(): AccountCredentials? = container.credentialStore.load()

    override fun createRunner(credentials: AccountCredentials): SyncRunner = SyncRunner {
        val davClient = DavClient(container.httpClient, credentials.serverUrl.toHttpUrl()) { credentials }
        SyncEngine(davClient, CalDavDiscovery(davClient), container.syncStore).sync()
    }

    override fun enqueueReminderReschedule() = ReminderRescheduleWork.enqueue(container.applicationContext)

    override suspend fun updateWidgets() = WidgetUpdater.update(container.applicationContext)

    override suspend fun purgeTrash() =
        container.trashRepository.purgeExpired(
            container.settingsStore.settings.value.trashRetentionDays,
            container.effectiveTrashShowAllProfiles.first(),
        )
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    internal var dependenciesOverride: SyncWorkerDependencies? = null

    override suspend fun doWork(): Result {
        val dependencies = dependenciesOverride ?: AppSyncWorkerDependencies(applicationContext)
        val store = dependencies.statusStore
        val credentials = dependencies.loadCredentials() ?: return Result.success()
        if (credentials.isLocal) return Result.success()
        store.markStarted()
        return try {
            val summary = dependencies.createRunner(credentials).sync()
            dependencies.purgeTrash()
            dependencies.enqueueReminderReschedule()
            if (summary.failures > 0) {
                store.markFailed("Synchronisierung teilweise fehlgeschlagen")
            } else {
                store.markSucceeded()
                dependencies.updateWidgets()
            }
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: DavException) {
            if (failure.status == 401 || failure.status == 403) {
                store.markFailed("Anmeldung prüfen")
                Result.failure()
            } else {
                store.markRetrying("Verbindung fehlgeschlagen; erneuter Versuch ausstehend")
                Result.retry()
            }
        } catch (_: IOException) {
            store.markRetrying("Verbindung fehlgeschlagen; erneuter Versuch ausstehend")
            Result.retry()
        } catch (_: Exception) {
            store.markFailed("Synchronisierung fehlgeschlagen")
            Result.failure()
        }
    }
}
