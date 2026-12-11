package de.todonc.data.transfer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.entity.PendingOpEntity
import de.todonc.data.local.toDomain
import de.todonc.data.local.toEntity
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.security.StoredAccount
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.PendingOpType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ListTransferServiceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var source: ToDoNCDatabase
    private lateinit var targetFileName: String
    private lateinit var credentials: InMemoryCredentialStore
    private lateinit var targetAccount: StoredAccount
    private lateinit var remote: FakeTransferRemote
    private var targetOpenCount = 0
    private val sourceAttachmentsDeleted = mutableListOf<Attachment>()

    @Before
    fun setUp() {
        source = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries().build()
        targetFileName = "transfer-test-${UUID.randomUUID()}.db"
        credentials = InMemoryCredentialStore()
        credentials.save(AccountCredentials.Local)
        val targetCredentials = AccountCredentials("https://cloud.example", "alice", "app-password", "Alice")
        credentials.save(targetCredentials)
        credentials.setActive(AccountCredentials.LOCAL_ACCOUNT_ID)
        targetAccount = StoredAccount(targetCredentials.accountId, targetCredentials)
        remote = FakeTransferRemote()
        targetOpenCount = 0
        sourceAttachmentsDeleted.clear()
    }

    @After
    fun tearDown() {
        source.close()
        context.deleteDatabase(targetFileName)
    }

    @Test
    fun transfersNestedListsTasksSubtasksAttachmentsAndRemindersAndDeletesSource() = runBlocking {
        seedNestedSource()
        val result = service().transfer("source-root", targetAccount.id, "Moved list", deleteSource = true)
        assertTrue("Expected success but got $result", result is TransferResult.Success)
        val stored = openTarget()
        try {
            val targetLists = stored.taskListDao().getAll().map { it.toDomain() }
            assertEquals(2, targetLists.size)
            val targetRoot = targetLists.single { it.parentListId == null }
            val targetChildList = targetLists.single { it.parentListId == targetRoot.listId }
            assertEquals("Moved list", targetRoot.name)
            assertEquals("Child list", targetChildList.name)
            val tasks = stored.taskDao().getAll().map { it.toDomain() }
            assertEquals(2, tasks.size)
            val targetParent = tasks.single { it.parentTaskId == null }
            val targetChild = tasks.single { it.parentTaskId == targetParent.uid }
            assertEquals(targetRoot.listId, targetParent.listId)
            assertEquals(targetChildList.listId, targetChild.listId)
            assertTrue(targetParent.uid != "source-task")
            assertTrue(targetChild.uid != "source-subtask")
            assertEquals(Reminder.Absolute(Instant.parse("2026-12-10T09:00:00Z")), targetParent.reminder)
            assertEquals("https://cloud.example/attachments/copied.pdf", targetParent.attachments.single().url)
            assertTrue(targetParent.href!!.isNotBlank())
            assertTrue(targetParent.etag!!.isNotBlank())
            assertTrue(targetChild.href!!.isNotBlank())
            assertEquals(2, remote.tasks.size)
            assertEquals(1, remote.uploadedBytes.size)
            assertEquals(1, sourceAttachmentsDeleted.size)
            assertEquals(0, source.taskListDao().getAll().size)
            assertEquals(0, source.taskDao().getAll().size)
            assertTrue(source.pendingOpDao().getAll().isEmpty())
        } finally {
            stored.close()
        }
    }

    @Test
    fun keepsSourceWhenDeleteSwitchIsOff() = runBlocking {
        seedNestedSource()
        val result = service().transfer("source-root", targetAccount.id, "Copied list", deleteSource = false)
        assertTrue(result is TransferResult.Success)
        assertEquals(2, source.taskListDao().getAll().size)
        assertEquals(2, source.taskDao().getAll().size)
        assertEquals(1, source.pendingOpDao().getAll().size)
        assertTrue(sourceAttachmentsDeleted.isEmpty())
    }

    @Test
    fun duplicateTitleReturnsBeforeAnyTargetMutation() = runBlocking {
        seedNestedSource()
        remote.existingLists += TaskList("existing", "/existing/", "  MOVED LIST ", "#3366FF", 0)
        val result = service().transfer("source-root", targetAccount.id, "Moved list", deleteSource = true)
        assertEquals(TransferResult.DuplicateListTitle("Moved list"), result)
        assertTrue(remote.createdLists.isEmpty())
        assertTrue(remote.tasks.isEmpty())
        assertEquals(0, targetOpenCount)
        assertEquals(2, source.taskListDao().getAll().size)
    }

    @Test
    fun remoteFailureRollsBackTargetAndLeavesSourceIntact() = runBlocking {
        seedNestedSource()
        remote.failOnTaskNumber = 2
        val result = service().transfer("source-root", targetAccount.id, "Moved list", deleteSource = true)
        assertTrue(result is TransferResult.Failure)
        assertEquals(1, remote.deletedTasks.size)
        assertEquals(2, remote.deletedLists.size)
        assertTrue(remote.tasks.isEmpty())
        assertEquals(2, source.taskListDao().getAll().size)
        assertEquals(2, source.taskDao().getAll().size)
        val stored = openTarget()
        try {
            assertTrue(stored.taskListDao().getAll().isEmpty())
            assertTrue(stored.taskDao().getAll().isEmpty())
        } finally {
            stored.close()
        }
    }

    @Test
    fun attachmentUploadFailureAbortsTransferAndRemovesCreatedTargetLists() = runBlocking {
        seedNestedSource()
        remote.failAttachmentUpload = true
        val result = service().transfer("source-root", targetAccount.id, "Moved list", deleteSource = true)
        assertTrue(result is TransferResult.Failure)
        assertTrue(remote.createdLists.isEmpty())
        assertEquals(2, remote.deletedLists.size)
        assertEquals(2, source.taskListDao().getAll().size)
        assertEquals(2, source.taskDao().getAll().size)
    }

    private fun service() = ListTransferService(
        sourceDatabase = source,
        credentialStore = credentials,
        targetDatabaseOpener = {
            targetOpenCount++
            Room.databaseBuilder(context, ToDoNCDatabase::class.java, targetFileName)
                .allowMainThreadQueries().build()
        },
        accounts = { listOf(StoredAccount(AccountCredentials.LOCAL_ACCOUNT_ID, AccountCredentials.Local), targetAccount) },
        remoteApiFactory = ListTransferRemoteApiFactory { remote },
        readLocalAttachment = { byteArrayOf(1, 2, 3) },
        deleteLocalAttachment = { sourceAttachmentsDeleted += it },
    )

    private fun openTarget() = Room.databaseBuilder(context, ToDoNCDatabase::class.java, targetFileName)
        .allowMainThreadQueries().build()

    private suspend fun seedNestedSource() {
        val root = TaskList("source-root", "local://source-root", "Source", "#3366FF", 0)
        val childList = TaskList("source-child-list", "local://source-child", "Child list", "#E91E63", 1, parentListId = root.listId)
        source.taskListDao().insertAll(listOf(root.toEntity(), childList.toEntity()))
        val parent = Task(
            uid = "source-task", listId = root.listId, title = "Parent", notes = "Notes", priority = 1,
            reminder = Reminder.Absolute(Instant.parse("2026-12-10T09:00:00Z")), rrule = "FREQ=DAILY",
            attachments = listOf(Attachment("local-attachment://copied.pdf", "copied.pdf", "application/pdf", 3)),
            sortOrder = 1024,
        )
        val child = Task(uid = "source-subtask", listId = childList.listId, title = "Subtask", parentTaskId = parent.uid, sortOrder = 2048)
        source.taskDao().insertAll(listOf(parent.toEntity(), child.toEntity()))
        source.pendingOpDao().insert(
            PendingOpEntity("source-pending", PendingOpType.CREATE, root.listId, parent.uid, "{}", 0, Instant.now()),
        )
    }

    private class FakeTransferRemote : ListTransferRemoteApi {
        val existingLists = mutableListOf<TaskList>()
        val createdLists = mutableListOf<TaskList>()
        val tasks = mutableListOf<Task>()
        val deletedTasks = mutableListOf<Task>()
        val deletedLists = mutableListOf<TaskList>()
        val uploadedBytes = mutableListOf<ByteArray>()
        var failOnTaskNumber: Int? = null
        var failAttachmentUpload = false

        override suspend fun discoverLists() = existingLists.toList()

        override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
            val list = TaskList(
                metadata.listId,
                "/remote/${metadata.listId}/",
                name,
                color,
                createdLists.size,
                metadata.parentListId,
            )
            createdLists += list
            return list.href
        }

        override suspend fun writeTask(list: TaskList, task: Task): Task {
            if (tasks.size + 1 == failOnTaskNumber) error("Injected DAV failure")
            val saved = task.copy(href = "${list.href}${task.uid}.ics", etag = "etag-${task.uid}")
            tasks += saved
            return saved
        }

        override suspend fun deleteTask(task: Task) { tasks.removeAll { it.uid == task.uid }; deletedTasks += task }
        override suspend fun deleteList(list: TaskList) { createdLists.removeAll { it.listId == list.listId }; deletedLists += list }
        override suspend fun uploadAttachment(listId: String, taskUid: String, attachment: Attachment, bytes: ByteArray): Attachment {
            if (failAttachmentUpload) error("Injected attachment upload failure")
            uploadedBytes += bytes
            return attachment.copy(url = "https://cloud.example/attachments/${attachment.name}")
        }
        override suspend fun deleteAttachment(attachment: Attachment) = Unit
    }
}
