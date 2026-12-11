package de.todonc.data.transfer

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import de.todonc.accountDatabaseName
import de.todonc.data.caldav.CalDavCalendarApi
import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.DavXml
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.ical.VTodoCodec
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.data.local.toEntity
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.CredentialStore
import de.todonc.data.security.StoredAccount
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID

sealed interface TransferResult {
    data class Success(val targetListId: String) : TransferResult
    data class DuplicateListTitle(val title: String) : TransferResult
    data class Failure(val message: String, val cause: Throwable? = null) : TransferResult
}

fun interface TargetDatabaseOpener {
    fun open(account: StoredAccount): ToDoNCDatabase
}

interface ListTransferRemoteApi {
    suspend fun discoverLists(): List<TaskList>
    suspend fun createList(name: String, color: String, metadata: ListMetadata): String
    suspend fun writeTask(list: TaskList, task: Task): Task
    suspend fun deleteTask(task: Task)
    suspend fun deleteList(list: TaskList)
    suspend fun uploadAttachment(listId: String, taskUid: String, attachment: Attachment, bytes: ByteArray): Attachment
    suspend fun deleteAttachment(attachment: Attachment)
}

fun interface ListTransferRemoteApiFactory {
    fun create(credentials: AccountCredentials): ListTransferRemoteApi
}

class ListTransferService(
    private val sourceDatabase: ToDoNCDatabase,
    private val credentialStore: CredentialStore,
    private val targetDatabaseOpener: TargetDatabaseOpener,
    private val accounts: () -> List<StoredAccount> = credentialStore::loadAll,
    private val remoteApiFactory: ListTransferRemoteApiFactory,
    private val readLocalAttachment: (Attachment) -> ByteArray,
    private val deleteLocalAttachment: (Attachment) -> Unit = {},
) {
    suspend fun transfer(
        sourceListId: String,
        targetAccountId: String,
        newTitle: String,
        deleteSource: Boolean,
    ): TransferResult {
        var targetDatabase: ToDoNCDatabase? = null
        var targetApi: ListTransferRemoteApi? = null
        val createdLists = mutableListOf<TaskList>()
        val createdTasks = mutableListOf<Task>()
        val uploadedAttachments = mutableListOf<Attachment>()
        var targetWorkStarted = false
        try {
            check(credentialStore.load()?.isLocal == true) { "Der Listenübertrag ist nur aus einem lokalen Profil verfügbar." }
            require(newTitle.trim().isNotEmpty()) { "Bitte einen Listennamen eingeben." }
            val storedTarget = accounts().firstOrNull { it.id == targetAccountId }
                ?: return TransferResult.Failure("Das ausgewählte Profil ist nicht mehr verfügbar.")
            require(!storedTarget.credentials.isLocal) { "Bitte ein Nextcloud-Profil auswählen." }

            val target = storedTarget.credentials
            targetApi = remoteApiFactory.create(target)
            val remoteLists = targetApi.discoverLists()
            val normalizedTitle = newTitle.trim().normalizedListTitle()
            if (remoteLists.any { it.name.normalizedListTitle() == normalizedTitle }) {
                return TransferResult.DuplicateListTitle(newTitle.trim())
            }

            val sourceLists = sourceDatabase.taskListDao().getAll().map { it.toDomain() }
            val root = sourceLists.firstOrNull { it.listId == sourceListId }
                ?: return TransferResult.Failure("Die lokale Liste wurde nicht gefunden.")
            require(!root.readOnly && !root.isMyDay) { "Diese Liste kann nicht übertragen werden." }
            val sourceListIds = descendantLists(root, sourceLists).mapTo(linkedSetOf(), TaskList::listId)
            val allSourceTasks = sourceDatabase.taskDao().getAllIncludingTrash().map { it.toDomain() }
            val sourceTasks = allSourceTasks.filter { it.listId in sourceListIds && it.deletedAt == null }
            val sourceDataTasks = allSourceTasks.filter { it.listId in sourceListIds }
            val localListsById = sourceLists.associateBy(TaskList::listId)

            targetDatabase = targetDatabaseOpener.open(storedTarget)
            val targetSyncStore = de.todonc.data.sync.RoomSyncStore(
                targetDatabase.taskListDao(), targetDatabase.taskDao(), targetDatabase.pendingOpDao(),
            )
            val listMap = linkedMapOf<String, TaskList>()
            val sourceListOrder = sourceListIds.mapNotNull(localListsById::get).sortedWith(
                compareBy<TaskList>({ listDepth(it, localListsById) }, TaskList::order, TaskList::listId),
            )

            for (source in sourceListOrder) {
                val targetId = UUID.randomUUID().toString()
                val parentId = if (source.listId == root.listId) null else listMap[source.parentListId]?.listId
                    ?: error("Die übergeordnete Liste wurde nicht übertragen.")
                val name = if (source.listId == root.listId) newTitle.trim() else source.name
                targetWorkStarted = true
                val href = targetApi.createList(
                    name,
                    source.color,
                    ListMetadata(listId = targetId, parentListId = parentId),
                )
                val created = TaskList(
                    listId = targetId,
                    href = href,
                    name = name,
                    color = source.color,
                    order = source.order,
                    parentListId = parentId,
                )
                listMap[source.listId] = created
                createdLists += created
            }

            val taskMap = linkedMapOf<String, Task>()
            for (sourceTask in parentTasksFirst(sourceTasks)) {
                val targetList = listMap[sourceTask.listId] ?: error("Die Zielliste für eine Aufgabe fehlt.")
                val parentUid = sourceTask.parentTaskId?.let { taskMap[it]?.uid }
                if (sourceTask.parentTaskId != null && parentUid == null) {
                    error("Die übergeordnete Aufgabe wurde nicht übertragen.")
                }
                val newUid = UUID.randomUUID().toString()
                val attachments = sourceTask.attachments.map { attachment ->
                    val bytes = readLocalAttachment(attachment)
                    targetApi.uploadAttachment(targetList.listId, newUid, attachment, bytes)
                        .also(uploadedAttachments::add)
                }
                val copied = sourceTask.copy(
                    uid = newUid,
                    listId = targetList.listId,
                    parentTaskId = parentUid,
                    href = null,
                    etag = null,
                    rawIcs = null,
                    baseJson = null,
                    dirtyMask = emptySet(),
                    attachments = attachments,
                    deletedAt = null,
                )
                val persisted = targetApi.writeTask(targetList, copied)
                createdTasks += persisted
                require(!persisted.href.isNullOrBlank() && !persisted.etag.isNullOrBlank()) {
                    "Der Server hat keine gültige Aufgabenadresse zurückgegeben."
                }
                taskMap[sourceTask.uid] = persisted
            }

            targetDatabase.withTransaction {
                targetSyncStore.upsertLists(createdLists)
                parentTasksFirst(createdTasks).forEach { targetSyncStore.upsertTask(it) }
            }

            if (deleteSource) {
                val childrenFirst = sourceListOrder.asReversed()
                sourceDatabase.withTransaction {
                    childrenFirst.forEach { sourceList ->
                        sourceDatabase.pendingOpDao().deleteByList(sourceList.listId)
                        sourceDatabase.taskListDao().deleteById(sourceList.listId)
                    }
                }
                sourceDataTasks.flatMap(Task::attachments).forEach { attachment ->
                    runCatching { deleteLocalAttachment(attachment) }
                }
            }
            return TransferResult.Success(requireNotNull(listMap[root.listId]).listId)
        } catch (cancelled: CancellationException) {
            if (targetWorkStarted) withContext(NonCancellable) {
                rollback(targetApi, targetDatabase, createdTasks, createdLists, uploadedAttachments)
            }
            throw cancelled
        } catch (failure: Exception) {
            val rollbackFailures = if (targetWorkStarted) {
                rollback(targetApi, targetDatabase, createdTasks, createdLists, uploadedAttachments)
            } else emptyList()
            val message = buildString {
                append(failure.message ?: "Die Liste konnte nicht übertragen werden.")
                if (rollbackFailures.isNotEmpty()) append(" Die Zielbereinigung war nicht vollständig.")
            }
            return TransferResult.Failure(message, failure)
        } finally {
            targetDatabase?.close()
        }
    }

    private suspend fun rollback(
        api: ListTransferRemoteApi?,
        database: ToDoNCDatabase?,
        tasks: List<Task>,
        lists: List<TaskList>,
        attachments: List<Attachment>,
    ): List<Throwable> {
        val failures = mutableListOf<Throwable>()
        if (api != null) {
            tasks.asReversed().forEach { task -> runCatching { api.deleteTask(task) }.onFailure(failures::add) }
            attachments.asReversed().forEach { attachment -> runCatching { api.deleteAttachment(attachment) }.onFailure(failures::add) }
            lists.asReversed().forEach { list -> runCatching { api.deleteList(list) }.onFailure(failures::add) }
        }
        if (database != null) {
            runCatching {
                database.withTransaction {
                    lists.asReversed().forEach { database.taskListDao().deleteById(it.listId) }
                }
            }.onFailure(failures::add)
        }
        return failures
    }

    private fun descendantLists(root: TaskList, lists: List<TaskList>): List<TaskList> {
        val children = lists.groupBy(TaskList::parentListId)
        val result = mutableListOf<TaskList>()
        fun visit(list: TaskList, visiting: MutableSet<String>) {
            if (!visiting.add(list.listId)) return
            result += list
            children[list.listId].orEmpty().forEach { visit(it, visiting) }
        }
        visit(root, mutableSetOf())
        return result
    }

    private fun listDepth(list: TaskList, byId: Map<String, TaskList>): Int {
        var depth = 0
        var parent = list.parentListId
        val seen = mutableSetOf(list.listId)
        while (parent != null && seen.add(parent)) {
            depth++
            parent = byId[parent]?.parentListId
        }
        return depth
    }

    private fun parentTasksFirst(tasks: List<Task>): List<Task> {
        val byUid = tasks.associateBy(Task::uid)
        val result = linkedMapOf<String, Task>()
        fun add(task: Task, visiting: MutableSet<String>) {
            if (task.uid in result || !visiting.add(task.uid)) return
            task.parentTaskId?.let { byUid[it]?.let { parent -> add(parent, visiting) } }
            result[task.uid] = task
            visiting.remove(task.uid)
        }
        tasks.forEach { add(it, mutableSetOf()) }
        return result.values.toList()
    }

    private fun String.normalizedListTitle(): String = trim().lowercase(java.util.Locale.ROOT)
}

class AccountDatabaseResolver(context: Context, private val credentialStore: CredentialStore) : TargetDatabaseOpener {
    private val appContext = context.applicationContext

    override fun open(account: StoredAccount): ToDoNCDatabase {
        require(account.id != credentialStore.activeAccountId()) { "The active account database must not be reopened for transfer." }
        val name = accountDatabaseName(account.id, credentialStore.legacyAccountId())
        return Room.databaseBuilder(appContext, ToDoNCDatabase::class.java, name)
            .addMigrations(*ToDoNCDatabase.ACCOUNT_MIGRATIONS)
            .build()
    }
}

class NextcloudListTransferRemoteApiFactory(
    private val httpClient: OkHttpClient,
    private val context: Context,
) : ListTransferRemoteApiFactory {
    override fun create(credentials: AccountCredentials): ListTransferRemoteApi {
        require(!credentials.isLocal)
        val base = credentials.serverUrl.toHttpUrl()
        val client = DavClient(httpClient, base) { credentials }
        return NextcloudListTransferRemoteApi(context.applicationContext, base, credentials, client)
    }
}

private class NextcloudListTransferRemoteApi(
    private val context: Context,
    private val base: HttpUrl,
    private val credentials: AccountCredentials,
    private val client: DavClient,
) : ListTransferRemoteApi {
    private val discovery = CalDavDiscovery(client)
    private val calendars = CalDavCalendarApi(client)

    override suspend fun discoverLists(): List<TaskList> {
        val principal = discovery.principal()
        return discovery.listCalendars(discovery.calendarHome(principal))
    }

    override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
        val principal = discovery.principal()
        return calendars.createList(discovery.calendarHome(principal), name, color, metadata)
    }

    override suspend fun writeTask(list: TaskList, task: Task): Task {
        val href = "${list.href.trimEnd('/')}/${task.uid}.ics"
        val ics = VTodoCodec.render(task)
        client.put(href, ics, ifNoneMatch = "*")
        val etag = try {
            client.propfind(href, "0", DavXml.getEtag()).responses
                .firstOrNull { it.properties.containsKey("getetag") }
                ?.properties?.get("getetag")?.takeIf(String::isNotBlank)
                ?: error("The target server did not return an ETag for the created task")
        } catch (failure: Exception) {
            runCatching { client.delete(href) }
            throw failure
        }
        return task.copy(href = href, etag = etag, rawIcs = ics, baseJson = ics, dirtyMask = emptySet())
    }

    override suspend fun deleteTask(task: Task) {
        val href = task.href ?: return
        try {
            client.delete(href, task.etag)
        } catch (failure: de.todonc.data.caldav.DavException) {
            if (failure.status != 404) throw failure
        }
    }

    override suspend fun deleteList(list: TaskList) = calendars.deleteList(list)

    override suspend fun uploadAttachment(
        listId: String,
        taskUid: String,
        attachment: Attachment,
        bytes: ByteArray,
    ): Attachment {
        require(bytes.size <= MAX_ATTACHMENT_BYTES) { "Attachment exceeds 25 MiB" }
        val fileName = "${UUID.randomUUID()}-${safeName(attachment.name)}"
        val directory = base.newBuilder().encodedPath("/")
            .addPathSegments("remote.php/dav/files")
            .addPathSegment(credentials.loginName)
            .addPathSegment("To Do NC")
            .addPathSegment(listId)
            .addPathSegment(taskUid)
        val folders = listOf(
            base.newBuilder().encodedPath("/").addPathSegments("remote.php/dav/files").addPathSegment(credentials.loginName).build(),
            base.newBuilder().encodedPath("/").addPathSegments("remote.php/dav/files").addPathSegment(credentials.loginName).addPathSegment("To Do NC").build(),
            base.newBuilder().encodedPath("/").addPathSegments("remote.php/dav/files").addPathSegment(credentials.loginName).addPathSegment("To Do NC").addPathSegment(listId).build(),
            directory.build(),
        )
        folders.forEach { folder ->
            try {
                client.mkcol(folder.encodedPath)
            } catch (failure: de.todonc.data.caldav.DavException) {
                if (failure.status != 405) throw failure
            }
        }
        val file = directory.addPathSegment(fileName).build()
        client.putBytes(file.encodedPath, bytes, attachment.mimeType ?: "application/octet-stream")
        return attachment.copy(url = file.toString(), size = bytes.size.toLong())
    }

    override suspend fun deleteAttachment(attachment: Attachment) {
        try {
            client.delete(attachment.url)
        } catch (failure: de.todonc.data.caldav.DavException) {
            if (failure.status != 404) throw failure
        }
    }

    private fun safeName(value: String): String = value.substringAfterLast('/').substringAfterLast('\\')
        .replace(Regex("[\\u0000-\\u001f\\u007f<>:\"|?*]"), "_")
        .trim('.', ' ').take(120).ifBlank { "attachment" }

    private companion object { const val MAX_ATTACHMENT_BYTES = 25 * 1024 * 1024 }
}

fun localAttachmentBytes(context: Context, attachment: Attachment): ByteArray {
    val filename = attachment.url.removePrefix("local-attachment://").substringBefore('/')
    require(attachment.url.startsWith("local-attachment://") && filename.isNotBlank() && !filename.contains("..")) {
        "A local attachment could not be resolved."
    }
    val file = File(context.applicationContext.filesDir, "attachments/${AccountCredentials.LOCAL_ACCOUNT_ID}/$filename")
    require(file.isFile && file.length() <= 25L * 1024 * 1024) { "A local attachment is missing or exceeds 25 MiB." }
    return file.readBytes()
}

fun deleteLocalAttachment(context: Context, attachment: Attachment) {
    if (!attachment.url.startsWith("local-attachment://")) return
    val filename = attachment.url.removePrefix("local-attachment://").substringBefore('/')
    require(filename.isNotBlank() && !filename.contains("..")) { "Invalid local attachment URL" }
    val file = File(context.applicationContext.filesDir, "attachments/${AccountCredentials.LOCAL_ACCOUNT_ID}/$filename")
    if (file.exists() && !file.delete()) throw IllegalStateException("Local attachment could not be removed")
}

/** Removes the local profile's private attachment directory after its account is removed. */
fun deleteLocalAttachmentDirectory(context: Context, accountId: String) {
    require(accountId == AccountCredentials.LOCAL_ACCOUNT_ID) { "Only local-profile attachments may be removed here." }
    val directory = File(context.applicationContext.filesDir, "attachments/$accountId")
    if (directory.exists() && !directory.deleteRecursively()) {
        throw IllegalStateException("Local profile attachments could not be removed")
    }
}
