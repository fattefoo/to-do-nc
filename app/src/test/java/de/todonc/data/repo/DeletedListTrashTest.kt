package de.todonc.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.local.ToDoNCDatabase
import de.todonc.data.local.toDomain
import de.todonc.data.sync.RoomSyncStore
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeletedListTrashTest {
    private lateinit var database: ToDoNCDatabase
    private lateinit var store: RoomSyncStore
    private lateinit var taskRepository: TaskRepository
    private lateinit var listRepository: ListRepository
    private lateinit var trashRepository: TrashRepository
    private lateinit var calendarApi: FakeListCalendarApi
    private val list = TaskList("deleted-list", "/calendar/deleted-list/", "Archiv", "#3366FF", 0)
    private val firstTask = Task("first", list.listId, "Erste Aufgabe")
    private val secondTask = Task("second", list.listId, "Zweite Aufgabe")

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        store = RoomSyncStore(database.taskListDao(), database.taskDao(), database.pendingOpDao())
        store.upsertLists(listOf(list))
        taskRepository = TaskRepository(database.taskListDao(), database.taskDao(), store)
        calendarApi = FakeListCalendarApi()
        listRepository = ListRepository(store, calendarApi)
        trashRepository = TrashRepository(database.taskDao(), database.taskListDao(), taskRepository, listRepository)
        taskRepository.createTask(list, firstTask)
        taskRepository.createTask(list, secondTask)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun deletingListMovesListAndAllTasksToTrashAndClearsPendingOps() = runBlocking {
        listRepository.deleteList(list.listId)

        assertNull(store.getList(list.listId))
        assertNotNull(store.getListIncludingTrash(list.listId)?.deletedAt)
        assertEquals(2, database.taskDao().getAllInTrash().size)
        assertEquals(0, store.getPendingOps().count { it.listId == list.listId })
        assertEquals(list.listId, calendarApi.deletedListId)
    }

    @Test
    fun incomingActiveListCannotResurrectRoomTombstone() = runBlocking {
        listRepository.deleteList(list.listId)

        store.upsertLists(listOf(list.copy(name = "Remote copy", deletedAt = null)))

        assertNull(store.getList(list.listId))
        assertNotNull(store.getListIncludingTrash(list.listId)?.deletedAt)
    }

    @Test
    fun restoringOneTaskRestoresTheDeletedListFirstAndLeavesOtherTasksTrashed() = runBlocking {
        listRepository.deleteList(list.listId)

        val trashedTask = database.taskDao().getByIdIncludingTrash(firstTask.uid)!!.toDomain()
        trashRepository.restore(trashedTask)

        assertNotNull(store.getList(list.listId))
        assertNull(database.taskDao().getByIdIncludingTrash(firstTask.uid)?.deletedAt)
        assertNotNull(database.taskDao().getByIdIncludingTrash(secondTask.uid)?.deletedAt)
        assertEquals(1, calendarApi.createdListCount)
        assertEquals(list.listId, calendarApi.lastMetadata?.listId)
        assertEquals(1, store.getPendingOps().count { it.type.name == "CREATE" })
    }

    @Test
    fun restoringDeletedListGroupRestoresListAndEveryTask() = runBlocking {
        listRepository.deleteList(list.listId)

        val group = trashRepository.observeGroups().first().single()
        assertEquals(true, group.isDeletedList)
        assertEquals(2, group.tasks.size)
        trashRepository.restoreGroup(list.listId)

        assertNotNull(store.getList(list.listId))
        assertEquals(0, database.taskDao().getAllInTrash().size)
        assertEquals(2, store.getPendingOps().count { it.type.name == "CREATE" })
    }

    @Test
    fun permanentlyDeletingDeletedListGroupRemovesRowsWithoutAnotherServerDelete() = runBlocking {
        listRepository.deleteList(list.listId)
        assertEquals(1, calendarApi.deleteCount)

        trashRepository.deleteGroupPermanently(list.listId)

        assertNull(store.getListIncludingTrash(list.listId))
        assertNull(database.taskDao().getByIdIncludingTrash(firstTask.uid))
        assertNull(database.taskDao().getByIdIncludingTrash(secondTask.uid))
        assertEquals(1, calendarApi.deleteCount)
        assertFalse(trashRepository.observeGroups().first().any { it.listId == list.listId })
    }

    private class FakeListCalendarApi : ListCalendarApi {
        var deletedListId: String? = null
        var deleteCount = 0
        var createdListCount = 0
        var lastMetadata: ListMetadata? = null

        override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
            createdListCount++
            lastMetadata = metadata
            return "/calendar/${metadata.listId}/restored/"
        }

        override suspend fun updateList(
            list: TaskList,
            name: String?,
            color: String?,
            order: Int?,
            metadata: ListMetadata?,
        ) = Unit

        override suspend fun deleteList(list: TaskList) {
            deleteCount++
            deletedListId = list.listId
        }
    }
}
