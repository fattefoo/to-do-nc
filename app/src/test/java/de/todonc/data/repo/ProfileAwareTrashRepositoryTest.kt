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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProfileAwareTrashRepositoryTest {
    private lateinit var local: ProfileFixture
    private lateinit var nextcloud: ProfileFixture

    @Before
    fun setUp() = runBlocking {
        local = fixture("Local archive")
        nextcloud = fixture("Nextcloud archive")
        local.trashTask()
        nextcloud.trashTask()
    }

    @After
    fun tearDown() {
        local.database.close()
        nextcloud.database.close()
    }

    @Test
    fun activeOnlyExcludesOtherProfilesAndCombinedIncludesEachOwnedGroupOnce() = runBlocking {
        val repository = aggregate()
        val showAll = MutableStateFlow(false)

        val activeGroups = repository.observeGroups(showAll).first()
        assertEquals(listOf("local"), activeGroups.map { it.profileId })

        showAll.value = true
        val allGroups = repository.observeGroups(showAll).first()
        assertEquals(setOf("local", "nextcloud"), allGroups.map { it.profileId }.toSet())
        assertEquals(2, allGroups.size)
        assertEquals(setOf("Lokal", "Alice"), allGroups.map { it.profileName }.toSet())
        assertEquals(2, repository.observeCount(showAll).first())
    }

    @Test
    fun permanentDeleteRoutesToOwningDatabaseOnly() = runBlocking {
        val repository = aggregate()
        val task = nextcloud.database.taskDao().getByIdIncludingTrash("same-task")!!.toDomain()

        repository.deletePermanently(task, "nextcloud")

        assertNotNull(local.database.taskDao().getByIdIncludingTrash("same-task"))
        assertNull(nextcloud.database.taskDao().getByIdIncludingTrash("same-task"))
    }

    @Test
    fun restoreRoutesToOwningDatabaseOnly() = runBlocking {
        val repository = aggregate()
        val task = nextcloud.database.taskDao().getByIdIncludingTrash("same-task")!!.toDomain()

        repository.restore(task, "nextcloud")

        assertNotNull(local.database.taskDao().getByIdIncludingTrash("same-task")?.deletedAt)
        assertNull(nextcloud.database.taskDao().getByIdIncludingTrash("same-task")?.deletedAt)
    }

    @Test
    fun permanentGroupDeleteRoutesToOwningDatabaseOnly() = runBlocking {
        val repository = aggregate()

        repository.deleteGroupPermanently("same-list", "nextcloud")

        assertNotNull(local.store.getListIncludingTrash("same-list"))
        assertNotNull(local.database.taskDao().getByIdIncludingTrash("same-task"))
        assertNull(nextcloud.store.getListIncludingTrash("same-list"))
        assertNull(nextcloud.database.taskDao().getByIdIncludingTrash("same-task"))
    }

    @Test
    fun deletedListRestoreUsesOwningCalendarApi() = runBlocking {
        local.listRepository.deleteList("same-list")
        nextcloud.listRepository.deleteList("same-list")
        val repository = aggregate()

        repository.restoreGroup("same-list", "nextcloud")

        assertEquals(0, local.calendarApi.createdListCount)
        assertEquals(1, nextcloud.calendarApi.createdListCount)
        assertNotNull(nextcloud.store.getList("same-list"))
        assertNull(local.store.getList("same-list"))
    }

    private fun aggregate() = ProfileAwareTrashRepository(
        activeProfileId = "local",
        sources = listOf(
            ProfileTrashSource("local", "Lokal", local.trashRepository("local", "Lokal")),
            ProfileTrashSource("nextcloud", "Alice", nextcloud.trashRepository("nextcloud", "Alice")),
        ),
    )

    private suspend fun fixture(name: String): ProfileFixture {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val store = RoomSyncStore(database.taskListDao(), database.taskDao(), database.pendingOpDao())
        val list = TaskList("same-list", "/calendar/same-list/", name, "#3366FF", 0)
        store.upsertLists(listOf(list))
        val taskRepository = TaskRepository(database.taskListDao(), database.taskDao(), store)
        val calendarApi = FakeCalendarApi()
        val listRepository = ListRepository(store, calendarApi)
        return ProfileFixture(database, store, list, taskRepository, listRepository, calendarApi)
    }

    private data class ProfileFixture(
        val database: ToDoNCDatabase,
        val store: RoomSyncStore,
        val list: TaskList,
        val taskRepository: TaskRepository,
        val listRepository: ListRepository,
        val calendarApi: FakeCalendarApi,
    ) {
        suspend fun trashTask() {
            taskRepository.createTask(list, Task("same-task", list.listId, "Deleted"))
            taskRepository.deleteTask(Task("same-task", list.listId, "Deleted"))
        }

        fun trashRepository(profileId: String, profileName: String) = TrashRepository(
            database.taskDao(), database.taskListDao(), taskRepository, listRepository,
            profileId = profileId,
            profileName = profileName,
        )
    }

    private class FakeCalendarApi : ListCalendarApi {
        var createdListCount = 0

        override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
            createdListCount++
            return "/calendar/${metadata.listId}/restored/"
        }

        override suspend fun updateList(
            list: TaskList,
            name: String?,
            color: String?,
            order: Int?,
            metadata: ListMetadata?,
        ) = Unit

        override suspend fun deleteList(list: TaskList) = Unit
    }
}
