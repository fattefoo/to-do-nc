package de.todonc

import android.app.Application
import android.util.Log
import android.content.Context
import android.content.Intent
import androidx.room.Room
import de.todonc.data.caldav.auth.LoginFlowClient
import de.todonc.data.caldav.auth.ProfileApi
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.mday.MyDayRepository
import de.todonc.data.repo.TaskRepository
import de.todonc.data.repo.TrashRepository
import de.todonc.data.repo.ListRepository
import de.todonc.data.repo.LocalCalendarApi
import de.todonc.data.repo.AccountScopedListCalendarApi
import de.todonc.data.repo.ProfileAwareTrashRepository
import de.todonc.data.repo.ProfileTrashSource
import de.todonc.data.share.PrincipalSearchApi
import de.todonc.data.share.SharingCalendarApi
import de.todonc.data.share.SharingRepository
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.CredentialStore
import de.todonc.data.security.KeystoreCredentialStore
import de.todonc.data.security.StoredAccount
import de.todonc.data.settings.SettingsStore
import de.todonc.data.sync.RoomSyncStore
import de.todonc.data.sync.SyncEngine
import de.todonc.data.sync.SyncSummary
import de.todonc.data.sync.SyncScheduler
import de.todonc.data.sync.SyncStatusStore
import de.todonc.data.reminder.ReminderScheduler
import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.attachment.AttachmentRepository
import de.todonc.data.transfer.AccountDatabaseResolver
import de.todonc.data.transfer.CompleteProfileTransferService
import de.todonc.data.transfer.ListTransferService
import de.todonc.data.transfer.NextcloudListTransferRemoteApiFactory
import de.todonc.data.transfer.localAttachmentBytes
import de.todonc.data.transfer.deleteLocalAttachment
import de.todonc.data.transfer.deleteLocalAttachmentDirectory
import de.todonc.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import okhttp3.OkHttpClient
import org.conscrypt.Conscrypt
import java.security.KeyStore
import java.security.Security
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ToDoNCApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isReloadingAccount = false
    private val mutableContainerGeneration = MutableStateFlow(0L)
    val containerGeneration: StateFlow<Long> = mutableContainerGeneration.asStateFlow()
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = createContainer()
        mutableContainerGeneration.value++
        onActiveAccountReady()
    }

    fun reloadForActiveAccount() {
        if (isReloadingAccount) return
        isReloadingAccount = true
        try {
            SyncScheduler.cancelAll(this)
            val previous = container
            previous.close()
            previous.consumeRemovedDatabaseNames().forEach(::deleteDatabase)
            container = createContainer()
            mutableContainerGeneration.value++
            onActiveAccountReady()
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK,
                ),
            )
        } finally {
            isReloadingAccount = false
        }
    }

    private fun createContainer() = AppContainer(this, onAccountChanged = ::reloadForActiveAccount)

    private fun onActiveAccountReady() {
        applicationScope.launch { WidgetUpdater.update(this@ToDoNCApp) }
        applicationScope.launch {
            container.trashRepository.purgeExpired(
                container.settingsStore.settings.value.trashRetentionDays,
                container.settingsStore.settings.value.trashShowAllProfiles,
            )
        }
        if (container.credentialStore.load() != null) {
            if (container.credentialStore.load()?.isLocal == true) SyncScheduler.cancelAll(this)
            else {
                SyncScheduler.enqueueOneTime(this)
                SyncScheduler.schedulePeriodic(this)
            }
        }
    }
}

private fun createHttpClient(): OkHttpClient =
    runCatching {
        val provider = Conscrypt.newProvider()
        if (Security.getProvider(provider.name) == null) {
            Security.insertProviderAt(provider, 1)
        }
        val sslContext = SSLContext.getInstance("TLS", provider.name)
        sslContext.init(null, null, null)
        val trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        trustManagerFactory.init(null as KeyStore?)
        val trustManager = trustManagerFactory.trustManagers
            .filterIsInstance<X509TrustManager>()
            .firstOrNull()
            ?: error("No X509 trust manager available")
        OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .build()
            .also { Log.i("ToDoNCTls", "OkHttp uses Conscrypt ${provider.name} TLS/PQ") }
    }.getOrElse {
        Log.e("ToDoNCTls", "Conscrypt initialization failed; platform TLS in use", it)
        // Platform fallback keeps the app usable on environments where Conscrypt is unavailable.
        OkHttpClient.Builder().build()
    }

class AppContainer(
    context: Context,
    databaseName: String? = null,
    val credentialStore: CredentialStore = KeystoreCredentialStore(context.applicationContext),
    private val onAccountChanged: () -> Unit = {},
) {
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val trashShowAllProfilesOverride = MutableStateFlow<Boolean?>(null)
    val applicationContext: Context = context.applicationContext
    private val accountIdAtCreation = credentialStore.activeAccountId()
    private val removedDatabaseNames = mutableSetOf<String>()
    val databaseName: String = databaseName ?: accountDatabaseName(
        accountIdAtCreation,
        credentialStore.legacyAccountId(),
    )
    val database: ToDoNCDatabase = Room.databaseBuilder(
        applicationContext,
        ToDoNCDatabase::class.java,
        this.databaseName,
    ).addMigrations(ToDoNCDatabase.MIGRATION_1_2, ToDoNCDatabase.MIGRATION_2_3, ToDoNCDatabase.MIGRATION_3_4, ToDoNCDatabase.MIGRATION_4_5, ToDoNCDatabase.MIGRATION_5_6).build()
    val httpClient: OkHttpClient = createHttpClient()
    val syncStore = RoomSyncStore(database.taskListDao(), database.taskDao(), database.pendingOpDao())
    val syncStatusStore = SyncStatusStore(applicationContext)
    val settingsStore = SettingsStore(applicationContext)
    val reminderScheduler = ReminderScheduler(applicationContext)
    val taskRepository = TaskRepository(database.taskListDao(), database.taskDao(), syncStore, reminderScheduler)
    val attachmentRepository = AttachmentRepository(applicationContext, credentialStore, httpClient)
    val sessionManager = SessionManager(
        credentialStore,
        httpClient,
        syncStore,
        onCredentialsSaved = {
            if (credentialStore.load()?.isLocal == true) SyncScheduler.cancelAll(applicationContext)
            else {
                SyncScheduler.enqueueOneTime(applicationContext)
                SyncScheduler.schedulePeriodic(applicationContext)
            }
            if (credentialStore.activeAccountId() != accountIdAtCreation) onAccountChanged()
        },
        onLogout = {
            SyncScheduler.cancelAll(applicationContext)
            syncStatusStore.clear()
        },
        onAccountRemoved = { id, wasActive ->
            val name = accountDatabaseName(id, credentialStore.legacyAccountId())
            if (wasActive) removedDatabaseNames += name
            else applicationContext.deleteDatabase(name)
            if (id == AccountCredentials.LOCAL_ACCOUNT_ID) {
                runCatching { deleteLocalAttachmentDirectory(applicationContext, id) }
            }
        },
    )
    val listTransferService = ListTransferService(
        sourceDatabase = database,
        credentialStore = credentialStore,
        targetDatabaseOpener = AccountDatabaseResolver(applicationContext, credentialStore),
        accounts = { sessionManager.accounts.value },
        remoteApiFactory = NextcloudListTransferRemoteApiFactory(httpClient, applicationContext),
        readLocalAttachment = { attachment -> localAttachmentBytes(applicationContext, attachment) },
        deleteLocalAttachment = { attachment -> deleteLocalAttachment(applicationContext, attachment) },
    )
    val completeProfileTransferService = CompleteProfileTransferService(
        sourceDatabase = database,
        credentialStore = credentialStore,
        listTransferService = listTransferService,
        accounts = { sessionManager.accounts.value },
    )
    private val isLocalAccount = credentialStore.load()?.isLocal == true
    private val localCalendarApi = LocalCalendarApi(syncStore)
    val listRepository = ListRepository(
        syncStore,
        if (isLocalAccount) localCalendarApi else sessionManager,
        { sessionManager.sync() },
        reminderScheduler,
        { sessionManager.credentials.value?.loginName },
    )
    private val activeTrashRepository = TrashRepository(
        database.taskDao(), database.taskListDao(), taskRepository, listRepository,
        profileId = credentialStore.activeAccountId() ?: "active-profile",
        profileName = profileDisplayName(credentialStore.load()),
    )
    private val inactiveTrashDatabases = mutableListOf<ToDoNCDatabase>()
    val trashRepository: ProfileAwareTrashRepository = createProfileAwareTrashRepository()
    val effectiveTrashShowAllProfiles: Flow<Boolean> = combine(
        settingsStore.settings,
        trashShowAllProfilesOverride,
    ) { settings, override -> override ?: settings.trashShowAllProfiles }
    val sharingRepository = SharingRepository(
        database.taskListDao(), database.shareDao(), sessionManager, sessionManager,
        sync = { sessionManager.sync() },
    )
    val myDayRepository = MyDayRepository(
        database.myDayDao(), syncStore, taskRepository,
        if (isLocalAccount) localCalendarApi else sessionManager,
        sync = { sessionManager.sync() },
    )

    init {
        if (isLocalAccount) {
            WidgetUpdater.refreshOnLocalDatabaseChanges(containerScope, database) {
                WidgetUpdater.update(applicationContext)
            }
        }
    }

    @Volatile
    var isClosed: Boolean = false
        private set

    fun close() {
        isClosed = true
        containerScope.cancel()
        database.close()
        inactiveTrashDatabases.forEach(ToDoNCDatabase::close)
        inactiveTrashDatabases.clear()
    }

    private fun createProfileAwareTrashRepository(): ProfileAwareTrashRepository {
        val activeId = credentialStore.activeAccountId() ?: "active-profile"
        val sources = mutableListOf(
            ProfileTrashSource(activeId, activeTrashRepositoryProfileName(), activeTrashRepository),
        )
        val resolver = AccountDatabaseResolver(applicationContext, credentialStore)
        credentialStore.loadAll().filterNot { it.id == credentialStore.activeAccountId() }.forEach { account ->
            val profileDatabase = resolver.open(account)
            inactiveTrashDatabases += profileDatabase
            val profileStore = RoomSyncStore(
                profileDatabase.taskListDao(), profileDatabase.taskDao(), profileDatabase.pendingOpDao(),
            )
            val profileTaskRepository = TaskRepository(
                profileDatabase.taskListDao(), profileDatabase.taskDao(), profileStore, reminderScheduler,
            )
            val profileCalendarApi = if (account.credentials.isLocal) {
                LocalCalendarApi(profileStore)
            } else {
                AccountScopedListCalendarApi(httpClient, account.credentials)
            }
            val profileListRepository = ListRepository(
                profileStore,
                profileCalendarApi,
                reminderScheduler = reminderScheduler,
                currentUserLogin = { account.credentials.loginName },
            )
            val profileTrashRepository = TrashRepository(
                profileDatabase.taskDao(), profileDatabase.taskListDao(), profileTaskRepository, profileListRepository,
                profileId = account.id,
                profileName = profileDisplayName(account.credentials),
            )
            sources += ProfileTrashSource(account.id, profileDisplayName(account.credentials), profileTrashRepository)
        }
        return ProfileAwareTrashRepository(activeId, sources)
    }

    private fun activeTrashRepositoryProfileName(): String = profileDisplayName(credentialStore.load())

    internal fun consumeRemovedDatabaseNames(): Set<String> = removedDatabaseNames.toSet().also { removedDatabaseNames.clear() }

    fun launchLogout() {
        containerScope.launch { logout() }
    }

    suspend fun logout() {
        reminderScheduler.cancelAll()
        sessionManager.logout()
        withContext(Dispatchers.IO) { database.clearAllTables() }
    }
}

private fun profileDisplayName(credentials: AccountCredentials?): String =
    credentials?.displayName?.takeIf(String::isNotBlank)
        ?: when {
            credentials == null -> "Aktives Profil"
            credentials.isLocal -> "Lokal"
            else -> credentials.loginName
        }

class SessionManager(
    private val credentialStore: CredentialStore,
    private val httpClient: OkHttpClient,
    private val syncStore: RoomSyncStore,
    private val onCredentialsSaved: () -> Unit = {},
    private val onLogout: () -> Unit = {},
    private val onAccountRemoved: (id: String, wasActive: Boolean) -> Unit = { _, _ -> },
) : de.todonc.data.repo.ListCalendarApi,
    de.todonc.data.mday.MyDayCalendarApi,
    SharingCalendarApi,
    PrincipalSearchApi {
    private val mutableCredentials = MutableStateFlow(credentialStore.load())
    val credentials: StateFlow<AccountCredentials?> = mutableCredentials.asStateFlow()
    private val mutableAccounts = MutableStateFlow(credentialStore.loadAll())
    val accounts: StateFlow<List<StoredAccount>> = mutableAccounts.asStateFlow()
    val loginFlowClient = LoginFlowClient(httpClient)
    private val profileApi = ProfileApi(httpClient)

    suspend fun credentialsWithProfile(credentials: AccountCredentials): AccountCredentials =
        try {
            profileApi.fetchDisplayName(credentials)
                ?.let { credentials.copy(displayName = it) }
                ?: credentials
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Profile data is optional; a transient failure must not abort a completed login.
            credentials
        }

    suspend fun refreshProfile() {
        val current = mutableCredentials.value ?: return
        if (current.isLocal) return
        val refreshed = credentialsWithProfile(current)
        if (refreshed.displayName != current.displayName && mutableCredentials.value == current) {
            saveCredentials(refreshed)
        }
    }

    fun saveCredentials(credentials: AccountCredentials) {
        credentialStore.save(credentials)
        mutableCredentials.value = credentials
        mutableAccounts.value = credentialStore.loadAll()
        onCredentialsSaved()
    }

    fun createOrActivateLocalProfile() {
        val existing = credentialStore.loadAll().firstOrNull { it.credentials.isLocal }
        if (existing != null) {
            switchAccount(existing.id)
            return
        }
        saveCredentials(AccountCredentials.Local)
    }

    fun switchAccount(id: String) {
        if (id == credentialStore.activeAccountId() || mutableAccounts.value.none { it.id == id }) return
        credentialStore.setActive(id)
        mutableCredentials.value = credentialStore.load()
        mutableAccounts.value = credentialStore.loadAll()
        onCredentialsSaved()
    }

    fun removeAccount(id: String) {
        val wasActive = id == credentialStore.activeAccountId()
        if (mutableAccounts.value.none { it.id == id }) return
        credentialStore.remove(id)
        mutableAccounts.value = credentialStore.loadAll()
        if (wasActive) mutableCredentials.value = credentialStore.load()
        onAccountRemoved(id, wasActive)
        if (wasActive) {
            onCredentialsSaved()
        }
    }

    fun logout() {
        onLogout()
        credentialStore.clear()
        mutableCredentials.value = null
        mutableAccounts.value = emptyList()
    }

    suspend fun sync(): SyncSummary {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return SyncSummary()
        val davClient = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        val discovery = CalDavDiscovery(davClient)
        return SyncEngine(davClient, discovery, syncStore).sync()
    }

    override suspend fun discoverCalendars(): List<de.todonc.domain.model.TaskList> {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return syncStore.getLists()
        val davClient = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        val discovery = CalDavDiscovery(davClient)
        return discovery.listCalendars(discovery.calendarHome(discovery.principal()))
    }

    override suspend fun createMyDayCalendar(name: String, color: String, metadata: de.todonc.data.caldav.ListMetadata): String {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) {
            syncStore.upsertLists(listOf(de.todonc.domain.model.TaskList(
                listId = metadata.listId, href = localHref(metadata.listId), name = name, color = color,
                order = 0, isMyDay = true,
            )))
            return localHref(metadata.listId)
        }
        val davClient = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        val discovery = CalDavDiscovery(davClient)
        val home = discovery.calendarHome(discovery.principal())
        return de.todonc.data.caldav.CalDavCalendarApi(davClient).createList(home, name, color, metadata)
    }

    override suspend fun createList(name: String, color: String, metadata: de.todonc.data.caldav.ListMetadata): String {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return localHref(metadata.listId)
        val client = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        val discovery = CalDavDiscovery(client)
        val home = discovery.calendarHome(discovery.principal())
        return de.todonc.data.caldav.CalDavCalendarApi(client).createList(home, name, color, metadata)
    }

    override suspend fun updateList(
        list: de.todonc.domain.model.TaskList,
        name: String?,
        color: String?,
        order: Int?,
        metadata: de.todonc.data.caldav.ListMetadata?,
    ) {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return
        val client = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        de.todonc.data.caldav.CalDavCalendarApi(client).updateList(list, name, color, order, metadata)
    }

    override suspend fun deleteList(list: de.todonc.domain.model.TaskList) {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return
        val client = DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }
        de.todonc.data.caldav.CalDavCalendarApi(client).deleteList(list)
    }

    override suspend fun shareList(list: de.todonc.domain.model.TaskList, principalHref: String, readOnly: Boolean) {
        check(mutableCredentials.value?.isLocal != true) { "Lokale Listen können nicht geteilt werden." }
        sharingApi().shareList(list, principalHref, readOnly)
    }

    override suspend fun unshareList(list: de.todonc.domain.model.TaskList, principalHref: String) {
        check(mutableCredentials.value?.isLocal != true) { "Lokale Listen können nicht geteilt werden." }
        sharingApi().unshareList(list, principalHref)
    }

    override suspend fun listShares(list: de.todonc.domain.model.TaskList): List<de.todonc.domain.model.Share> =
        if (mutableCredentials.value?.isLocal == true) emptyList() else sharingApi().listShares(list)

    override suspend fun searchPrincipals(query: String): List<de.todonc.data.caldav.Principal> {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        if (account.isLocal) return emptyList()
        return CalDavDiscovery(DavClient(httpClient, account.serverUrl.toHttpUrl()) { account }).searchPrincipals(query)
    }

    private fun sharingApi(): de.todonc.data.caldav.CalDavCalendarApi {
        val account = mutableCredentials.value ?: error("Kein Nextcloud-Konto angemeldet")
        return de.todonc.data.caldav.CalDavCalendarApi(
            DavClient(httpClient, account.serverUrl.toHttpUrl()) { account },
        )
    }
}

private fun localHref(id: String) = "local://lists/$id"

internal fun accountDatabaseName(activeId: String?, legacyId: String?): String =
    when {
        activeId == AccountCredentials.LOCAL_ACCOUNT_ID -> "to-do-nc-local.db"
        activeId == null || activeId == legacyId -> "to-do-nc.db"
        else -> "to-do-nc-$activeId.db"
    }
