package de.todonc.data.transfer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.data.local.toEntity
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.security.StoredAccount
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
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
class CompleteProfileTransferServiceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var source: ToDoNCDatabase
    private lateinit var targetDatabaseName: String
    private lateinit var credentialStore: InMemoryCredentialStore
    private lateinit var target: StoredAccount
    private lateinit var remote: FakeRemote
    private lateinit var service: CompleteProfileTransferService

    @Before
    fun setUp() {
        source = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java).allowMainThreadQueries().build()
        targetDatabaseName = "complete-transfer-${UUID.randomUUID()}.db"
        credentialStore = InMemoryCredentialStore().apply {
            save(AccountCredentials.Local)
            save(AccountCredentials("https://cloud.example", "alice", "test", "Alice"))
            setActive(AccountCredentials.LOCAL_ACCOUNT_ID)
        }
        target = credentialStore.loadAll().single { !it.credentials.isLocal }
        remote = FakeRemote()
        val listTransfer = ListTransferService(
            sourceDatabase = source,
            credentialStore = credentialStore,
            targetDatabaseOpener = {
                Room.databaseBuilder(context, ToDoNCDatabase::class.java, targetDatabaseName)
                    .allowMainThreadQueries().build()
            },
            accounts = credentialStore::loadAll,
            remoteApiFactory = ListTransferRemoteApiFactory { remote },
            readLocalAttachment = { attachment ->
                assertTrue(attachment.url.startsWith("local-attachment://"))
                byteArrayOf(7, 8, 9)
            },
        )
        service = CompleteProfileTransferService(source, credentialStore, listTransfer)
    }

    @After
    fun tearDown() {
        source.close()
        context.deleteDatabase(targetDatabaseName)
    }

    @Test
    fun transfersAllRootTreesAndRetainsTasksSubtasksAttachmentsRemindersAndRecurrenceInSource() = runBlocking {
        seedProfile()

        val result = service.transfer(target.id)

        assertEquals(CompleteProfileTransferResult.Success(target, completedCount = 2), result)
        assertEquals(4, source.taskListDao().getAll().size)
        assertEquals(3, source.taskDao().getAll().size)
        assertEquals(listOf("Root one", "Root two"), remote.createdLists.filter { it.parentListId == null }.map { it.name })
        assertEquals(3, remote.tasks.size)
        assertEquals(1, remote.uploadedBytes.size)
        assertTrue(remote.uploadedBytes.single().contentEquals(byteArrayOf(7, 8, 9)))

        val copiedDatabase = openTarget()
        try {
            val copiedLists = copiedDatabase.taskListDao().getAll().map { it.toDomain() }
            assertEquals(3, copiedLists.size)
            val copiedTasks = copiedDatabase.taskDao().getAll().map { it.toDomain() }
            assertEquals(3, copiedTasks.size)
            val parent = copiedTasks.single { it.title == "Parent task" }
            assertEquals(Reminder.Absolute(Instant.parse("2026-12-10T09:00:00Z")), parent.reminder)
            assertEquals("FREQ=DAILY", parent.rrule)
            assertEquals("https://cloud.example/files/attachment.pdf", parent.attachments.single().url)
            assertEquals(1, copiedTasks.count { it.parentTaskId != null })
        } finally {
            copiedDatabase.close()
        }
    }

    @Test
    fun duplicateOnLaterRootStopsAndReportsAffectedListAndCompletedCountWithoutDeletingSource() = runBlocking {
        seedProfile()
        remote.existingLists += TaskList("preexisting", "/preexisting/", "Root two", "#3366FF", 0)

        val result = service.transfer(target.id)

        assertEquals("Root two", (result as CompleteProfileTransferResult.DuplicateListTitle).list.name)
        assertEquals(1, result.completedCount)
        assertEquals(1, remote.createdLists.count { it.parentListId == null })
        assertEquals(4, source.taskListDao().getAll().size)
        assertEquals(3, source.taskDao().getAll().size)
    }

    @Test
    fun transferFailureStopsAtFirstFailedRootAndKeepsSource() = runBlocking {
        seedProfile()
        remote.failCreateListNamed = "Root two"

        val result = service.transfer(target.id)

        assertTrue(result is CompleteProfileTransferResult.Failure)
        assertEquals("Root two", (result as CompleteProfileTransferResult.Failure).list?.name)
        assertEquals(1, result.completedCount)
        assertEquals(4, source.taskListDao().getAll().size)
        assertEquals(3, source.taskDao().getAll().size)
        assertEquals(1, remote.createdLists.count { it.parentListId == null })
    }

    @Test
    fun rejectsMissingLocalAndLocalTargetsBeforeStartingTransfer() = runBlocking {
        val localId = AccountCredentials.LOCAL_ACCOUNT_ID
        val localTargetResult = service.transfer(localId)
        assertTrue(localTargetResult is CompleteProfileTransferResult.Failure)
        assertTrue(remote.createdLists.isEmpty())

        val unavailable = service.transfer("not-stored")
        assertTrue(unavailable is CompleteProfileTransferResult.Failure)
        assertTrue(remote.createdLists.isEmpty())

        credentialStore.setActive(target.id)
        val inactiveLocal = service.transfer(target.id)
        assertTrue(inactiveLocal is CompleteProfileTransferResult.Failure)
        assertFalse((inactiveLocal as CompleteProfileTransferResult.Failure).message.isBlank())
        assertTrue(remote.createdLists.isEmpty())
    }

    private suspend fun seedProfile() {
        val root = TaskList("root-one", "local://root-one", "Root one", "#3366FF", 0)
        val childList = TaskList("child", "local://child", "Child", "#E91E63", 0, parentListId = root.listId)
        val secondRoot = TaskList("root-two", "local://root-two", "Root two", "#008577", 1)
        val myDay = TaskList("my-day", "local://my-day", "My Day", "#000000", 2, isMyDay = true)
        source.taskListDao().insertAll(listOf(root, childList, secondRoot, myDay).map(TaskList::toEntity))
        val parent = Task(
            uid = "parent", listId = root.listId, title = "Parent task",
            reminder = Reminder.Absolute(Instant.parse("2026-12-10T09:00:00Z")),
            rrule = "FREQ=DAILY",
            attachments = listOf(Attachment("local-attachment://attachment.pdf", "attachment.pdf", "application/pdf", 3)),
        )
        val subtask = Task(uid = "subtask", listId = childList.listId, title = "Subtask", parentTaskId = parent.uid)
        val other = Task(uid = "other", listId = secondRoot.listId, title = "Second root task")
        source.taskDao().insertAll(listOf(parent, subtask, other).map(Task::toEntity))
    }

    private fun openTarget() = Room.databaseBuilder(context, ToDoNCDatabase::class.java, targetDatabaseName)
        .allowMainThreadQueries().build()

    private class FakeRemote : ListTransferRemoteApi {
        val existingLists = mutableListOf<TaskList>()
        val createdLists = mutableListOf<TaskList>()
        val tasks = mutableListOf<Task>()
        val uploadedBytes = mutableListOf<ByteArray>()
        var failCreateListNamed: String? = null

        override suspend fun discoverLists() = existingLists + createdLists

        override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
            if (name == failCreateListNamed) error("Injected list-creation failure")
            val created = TaskList(metadata.listId, "/remote/${metadata.listId}/", name, color, createdLists.size, metadata.parentListId)
            createdLists += created
            return created.href
        }

        override suspend fun writeTask(list: TaskList, task: Task): Task {
            val saved = task.copy(href = "${list.href}${task.uid}.ics", etag = "etag-${task.uid}")
            tasks += saved
            return saved
        }

        override suspend fun deleteTask(task: Task) { tasks.removeAll { it.uid == task.uid } }
        override suspend fun deleteList(list: TaskList) { createdLists.removeAll { it.listId == list.listId } }
        override suspend fun uploadAttachment(listId: String, taskUid: String, attachment: Attachment, bytes: ByteArray): Attachment {
            uploadedBytes += bytes
            return attachment.copy(url = "https://cloud.example/files/${attachment.name}")
        }
        override suspend fun deleteAttachment(attachment: Attachment) = Unit
    }
}
