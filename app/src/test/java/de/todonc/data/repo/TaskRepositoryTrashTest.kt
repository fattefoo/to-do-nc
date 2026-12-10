package de.todonc.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.data.sync.RoomSyncStore
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TaskRepositoryTrashTest {
    private lateinit var database: ToDoNCDatabase
    private lateinit var repository: TaskRepository
    private lateinit var store: RoomSyncStore
    private val list = TaskList("list", "/list/", "List", "#3366FF", 0)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            database.taskListDao().insert(
                TaskListEntity(
                    listId = list.listId,
                    href = list.href,
                    name = list.name,
                    color = list.color,
                    order = list.order,
                    parentListId = null,
                    ownerPrincipal = null,
                    ownerName = null,
                    readOnly = false,
                    shared = false,
                    ctag = null,
                    syncToken = null,
                    lastSyncAt = null,
                ),
            )
        }
        store = RoomSyncStore(database.taskListDao(), database.taskDao(), database.pendingOpDao())
        repository = TaskRepository(database.taskListDao(), database.taskDao(), store)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun deletingTaskMovesItToTrashAndRestoreBringsItBack() = runBlocking {
        val task = Task("task", list.listId, "Aus Versehen gelöscht", href = "/list/task.ics", etag = "\"1\"")
        store.upsertTask(task)

        repository.deleteTask(task)

        assertNull(database.taskDao().getById(task.uid))
        assertEquals(1, database.taskDao().getAllInTrash().size)
        assertEquals(task.uid, database.taskDao().getAllInTrash().single().uid)
        assertEquals(1, store.getPendingOps().count { it.type.name == "DELETE" })

        repository.restoreTasks(listOf(task))

        assertNotNull(database.taskDao().getById(task.uid))
        assertEquals(0, database.taskDao().getAllInTrash().size)
        assertEquals(0, store.getPendingOps().count { it.type.name == "DELETE" })
    }

    @Test
    fun permanentDeleteRemovesTrashEntry() = runBlocking {
        val task = Task("task", list.listId, "Endgültig", href = "/list/task.ics")
        store.upsertTask(task)
        repository.deleteTask(task)
        val trashed = database.taskDao().getAllInTrash().single()

        database.taskDao().deleteById(trashed.uid)

        assertEquals(0, database.taskDao().getAllInTrash().size)
        assertNull(database.taskDao().getByIdIncludingTrash(trashed.uid))
    }

    @Test
    fun expiredTrashEntriesArePurgedAccordingToRetention() = runBlocking {
        val task = Task("old", list.listId, "Alt", href = "/list/old.ics")
        store.upsertTask(task)
        database.taskDao().markDeleted(task.uid, java.time.Instant.now().minus(java.time.Duration.ofDays(8)))
        val trash = TrashRepository(database.taskDao(), database.taskListDao(), repository)

        trash.purgeExpired(7)

        assertNull(database.taskDao().getByIdIncludingTrash(task.uid))
    }

    @Test
    fun unsyncedTaskCanBeRestoredWithoutCreatingADeleteOperation() = runBlocking {
        val task = Task("local", list.listId, "Noch nicht synchronisiert")
        repository.createTask(list, task)

        repository.deleteTask(task)

        assertEquals(1, database.taskDao().getAllInTrash().size)
        assertEquals(0, store.getPendingOps().count { it.type.name == "DELETE" })

        repository.restoreTasks(listOf(task))

        assertNotNull(database.taskDao().getById(task.uid))
        assertEquals(1, store.getPendingOps().count { it.type.name == "CREATE" })
    }
}
