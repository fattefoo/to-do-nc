package de.todonc.data.repo

import de.todonc.data.caldav.ListMetadata
import de.todonc.data.sync.InMemorySyncStore
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListRepositoryTest {
    private val store = InMemorySyncStore()
    private val api = FakeListCalendarApi(store)
    private val repository = ListRepository(store, api)

    @Test
    fun createsLocallyBeforeRemoteAndCarriesParentMetadata() = runBlocking {
        val parent = list("parent")
        store.upsertLists(listOf(parent))

        val created = repository.createList("  Unterwegs  ", "#123abc", parent.listId)

        assertEquals("Unterwegs", created.name)
        assertEquals(parent.listId, api.lastMetadata?.parentListId)
        assertEquals(created.listId, api.lastMetadata?.listId)
        assertEquals("/calendars/test/${created.listId}/", created.href)
        assertEquals(2, store.getLists().size)
    }

    @Test
    fun renameColorOrderAndMoveUpdateLocalAndRemoteMetadata() = runBlocking {
        val original = list("child", parent = "parent")
        store.upsertLists(listOf(list("parent"), original, list("other")))

        repository.renameList(original.listId, "Neuer Name")
        repository.setColor(original.listId, "#abcdef")
        repository.setOrder(original.listId, 4)
        repository.moveList(original.listId, "other")

        val updated = store.getList(original.listId)!!
        assertEquals("Neuer Name", updated.name)
        assertEquals("#ABCDEF", updated.color)
        assertEquals(4, updated.order)
        assertEquals("other", updated.parentListId)
        assertEquals("other", api.lastMetadata?.parentListId)
        assertEquals(4, api.updateCount)
    }

    @Test
    fun rejectsEmptyNameInvalidColorCyclesAndDepthAboveTen() = runBlocking {
        store.upsertLists(listOf(list("a"), list("b", parent = "a")))

        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.createList("  ", "#3366FF", null) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.setColor("a", "blue") } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.moveList("a", "b") } }

        val deepTree = (1..10).map { depth -> list("d$depth", parent = if (depth == 1) null else "d${depth - 1}") }
        store.upsertLists(deepTree)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.moveList("a", "d10") } }
        assertTrue(store.getList("a")!!.parentListId == null)
    }

    @Test
    fun rejectsReadOnlyChangesAndRollsBackOnRemoteFailure() = runBlocking {
        val readOnly = list("locked").copy(readOnly = true)
        val original = list("editable", name = "Before")
        store.upsertLists(listOf(readOnly, original))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.renameList("locked", "After") } }

        api.failUpdates = true
        assertThrows(IllegalStateException::class.java) { runBlocking { repository.renameList("editable", "After") } }
        assertEquals("Before", store.getList("editable")!!.name)
    }

    @Test
    fun createFailureRemovesOptimisticList() = runBlocking {
        api.failCreates = true
        assertThrows(IllegalStateException::class.java) {
            runBlocking { repository.createList("Temporary", "#3366FF", null) }
        }
        assertTrue(store.getLists().isEmpty())
    }

    @Test
    fun deleteTrashesListAndPreventsDeletingParentWithChildren() = runBlocking {
        val parent = list("parent")
        store.upsertLists(listOf(parent, list("child", parent = parent.listId)))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { repository.deleteList(parent.listId) } }
        repository.deleteList("child")
        assertFalse(store.getLists().any { it.listId == "child" })
        assertTrue(store.getListIncludingTrash("child")?.deletedAt != null)
        assertEquals("child", api.deletedId)
    }

    @Test
    fun directDeleteRejectsNonOwnerSharedListWithoutChangingLocalOrRemoteData() = runBlocking {
        val shared = list("shared").copy(shared = true, ownerPrincipal = "https://cloud.example/remote.php/dav/principals/users/alice/")
        store.upsertLists(listOf(shared))
        val nonOwnerRepository = ListRepository(store, api, currentUserLogin = { "bob" })

        val failure = assertThrows(IllegalArgumentException::class.java) {
            runBlocking { nonOwnerRepository.deleteList(shared.listId) }
        }

        assertTrue(failure.message.orEmpty().contains("Eigentümer"))
        assertEquals(shared, store.getList(shared.listId))
        assertEquals(null, api.deletedId)
    }

    @Test
    fun ownerSharedAndLocalListsCanBeDeleted() = runBlocking {
        val shared = list("shared-owner").copy(shared = true, ownerPrincipal = "/principals/users/ALICE/")
        val local = list("local")
        store.upsertLists(listOf(shared, local))
        val ownerRepository = ListRepository(store, api, currentUserLogin = { "alice" })

        ownerRepository.deleteList(shared.listId)
        ownerRepository.deleteList(local.listId)

        assertTrue(store.getListIncludingTrash(shared.listId)?.deletedAt != null)
        assertTrue(store.getListIncludingTrash(local.listId)?.deletedAt != null)
        assertEquals(local.listId, api.deletedId)
    }

    @Test
    fun serverListRefreshCannotResurrectLocalDeletedListTombstone() = runBlocking {
        val deleted = list("deleted")
        store.upsertLists(listOf(deleted))
        repository.deleteList(deleted.listId)

        store.upsertLists(listOf(deleted.copy(name = "Remote copy", deletedAt = null)))

        assertEquals(null, store.getList(deleted.listId))
        assertTrue(store.getListIncludingTrash(deleted.listId)?.deletedAt != null)
    }

    private fun list(id: String, parent: String? = null, name: String = id) = TaskList(
        listId = id,
        href = "/calendars/test/$id/",
        name = name,
        color = "#3366FF",
        order = 0,
        parentListId = parent,
    )

    private class FakeListCalendarApi(private val store: InMemorySyncStore) : ListCalendarApi {
        var lastMetadata: ListMetadata? = null
        var updateCount = 0
        var failCreates = false
        var failUpdates = false
        var deletedId: String? = null

        override suspend fun createList(name: String, color: String, metadata: ListMetadata): String {
            assertTrue("Optimistic row should exist before network create", store.getList(metadata.listId) != null)
            if (failCreates) error("Remote create failed")
            lastMetadata = metadata
            return "/calendars/test/${metadata.listId}/"
        }

        override suspend fun updateList(list: TaskList, name: String?, color: String?, order: Int?, metadata: ListMetadata?) {
            updateCount++
            if (metadata != null) lastMetadata = metadata
            if (failUpdates) error("Remote update failed")
        }

        override suspend fun deleteList(list: TaskList) {
            deletedId = list.listId
        }
    }
}
