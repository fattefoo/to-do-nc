package de.todonc.data.share

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.todonc.AppContainer
import de.todonc.data.caldav.DavException
import de.todonc.data.caldav.Principal
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.domain.model.Share
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SharingRepositoryTest {
    private val container = AppContainer(
        ApplicationProvider.getApplicationContext<Context>(),
        "sharing-repository-${java.util.UUID.randomUUID()}.db",
        InMemoryCredentialStore(),
    )
    private val api = FakeSharingApi()
    private var syncCount = 0
    private val repository = SharingRepository(
        container.database.taskListDao(),
        container.database.shareDao(),
        api,
        api,
        sync = { syncCount++ },
    )

    @After fun close() = container.close()

    @Test
    fun shareAndUnshareRecursivelySkipReadOnlyAndMyDayLists() = runBlocking {
        val parent = list("parent")
        container.database.taskListDao().insertAll(
            listOf(
                parent.toEntity(),
                list("child", parent = "parent").toEntity(),
                list("read-only", parent = "child", readOnly = true).toEntity(),
                list("grandchild", parent = "read-only").toEntity(),
                list("my-day", parent = "parent", myDay = true).toEntity(),
                list("other").toEntity(),
            ),
        )

        repository.share(parent, PRINCIPAL, readOnly = false, recursive = true)
        assertEquals(setOf("parent", "child", "grandchild"), api.shared.map { it.listId }.toSet())
        assertEquals(1, syncCount)
        val saved = container.database.shareDao().observeForList("child").first().single()
        assertEquals(PRINCIPAL, saved.principalHref)
        assertTrue(!saved.readOnly)

        val cached = Share("parent", PRINCIPAL, "Teambenutzer", readOnly = false, accepted = true)
        container.database.shareDao().insert(
            de.todonc.data.local.entity.ShareEntity(
                cached.listId, cached.principalHref, cached.displayName, cached.readOnly, cached.accepted,
            ),
        )
        repository.unshare(parent, PRINCIPAL, recursive = true)
        assertEquals(setOf("parent", "child", "grandchild"), api.unshared.map { it.listId }.toSet())
        assertTrue(container.database.shareDao().observeForList("parent").first().isEmpty())
        assertEquals(2, syncCount)
    }

    @Test
    fun searchRequiresTwoCharactersAndLoadsServerSharesIntoRoom() = runBlocking {
        val list = list("list")
        container.database.taskListDao().insert(list.toEntity())
        assertTrue(repository.search("a").isEmpty())
        assertEquals(0, api.searchCount)
        api.shares = listOf(Share("list", PRINCIPAL, "Benutzer", true, false))
        assertEquals(api.shares, repository.loadShares(list))
        assertEquals("Benutzer", container.database.shareDao().observeForList("list").first().single().displayName)
        assertEquals(listOf(Principal("/principals/users/anna/", "Anna")), repository.search("an"))
    }

    @Test
    fun mapsForbiddenShareToOwnerMessage() = runBlocking {
        api.failure = DavException(403, null)
        val failure = runCatching { repository.share(list("owned"), PRINCIPAL, readOnly = true, recursive = false) }.exceptionOrNull()
        assertEquals("Nur der Eigentümer darf teilen.", failure?.message)
    }

    private fun list(
        id: String,
        parent: String? = null,
        readOnly: Boolean = false,
        myDay: Boolean = false,
    ) = TaskList(id, "/$id/", id, "#3366FF", 0, parentListId = parent, readOnly = readOnly, isMyDay = myDay)

    private fun TaskList.toEntity() = TaskListEntity(
        listId, href, name, color, order, parentListId, ownerPrincipal, ownerName,
        readOnly, shared, ctag, syncToken, lastSyncAt, isMyDay,
    )

    private class FakeSharingApi : SharingCalendarApi, PrincipalSearchApi {
        val shared = mutableListOf<TaskList>()
        val unshared = mutableListOf<TaskList>()
        var shares: List<Share> = emptyList()
        var failure: Exception? = null
        var searchCount = 0

        override suspend fun listShares(list: TaskList): List<Share> {
            failure?.let { throw it }
            return shares
        }

        override suspend fun shareList(list: TaskList, principalHref: String, readOnly: Boolean) {
            failure?.let { throw it }
            shared += list
        }

        override suspend fun unshareList(list: TaskList, principalHref: String) {
            failure?.let { throw it }
            unshared += list
        }

        override suspend fun searchPrincipals(query: String): List<Principal> {
            searchCount++
            return listOf(Principal("/principals/users/anna/", "Anna"))
        }
    }

    private companion object {
        const val PRINCIPAL = "/principals/users/anna/"
    }
}
