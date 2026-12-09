package de.todonc.data.sync

import de.todonc.data.caldav.CalDavCalendarApi
import de.todonc.data.caldav.CalDavDiscovery
import de.todonc.data.caldav.DavClient
import de.todonc.data.caldav.DavException
import de.todonc.data.ical.VTodoCodec
import de.todonc.data.security.AccountCredentials
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.PendingOp
import de.todonc.domain.model.PendingOpType
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
class SyncEngineLiveTest {
    @Test
    fun twoClientsPullPushResolveConflictsAndDelete() = runBlocking {
        assumeTrue("Live CalDAV test is disabled", System.getenv("NC_LIVE") == "1")
        val env = readTestEnvironment()
        val clientA = liveClient(env, "NC_TEST_USER", "NC_TEST_PASS")
        val clientB = liveClient(env, "NC_TEST_SHAREE_USER", "NC_TEST_SHAREE_PASS")
        val discoveryA = CalDavDiscovery(clientA)
        val discoveryB = CalDavDiscovery(clientB)
        val apiA = CalDavCalendarApi(clientA)
        val homeA = discoveryA.calendarHome(discoveryA.principal())
        val listsA = discoveryA.listCalendars(homeA)
        val parent = listsA.firstOrNull { it.listId == PARENT_LIST_ID }
            ?: error("M2c test parent list is missing")
        val child = listsA.firstOrNull { it.listId == CHILD_LIST_ID }
            ?: error("M2c test child list is missing")
        val shareeName = env.getValue("NC_TEST_SHAREE_USER")
        val sharee = discoveryA.searchPrincipals(shareeName)
            .firstOrNull { it.href.contains("/$shareeName/") || it.href.endsWith("/$shareeName") }
            ?: error("Temporary second test account was not discovered")
        var parentShared = false
        var childShared = false
        val storeA = InMemorySyncStore()
        val storeB = InMemorySyncStore()
        val engineA = SyncEngine(clientA, discoveryA, storeA)
        val engineB = SyncEngine(clientB, discoveryB, storeB)
        val taskUid = "todonc-m2c-${UUID.randomUUID()}"
        val failures = mutableListOf<Throwable>()

        try {
            parentShared = true
            apiA.shareList(parent, sharee.href, readOnly = false)
            childShared = true
            apiA.shareList(child, sharee.href, readOnly = false)

            assertEquals(0, engineA.sync().failures)
            assertEquals(0, engineB.sync().failures)
            assertFalse(storeB.getList(CHILD_LIST_ID)?.readOnly ?: true)

            val newTask = Task(taskUid, CHILD_LIST_ID, "M2c live task $taskUid")
            storeA.upsertTask(newTask)
            enqueue(storeA, PendingOpType.CREATE, newTask)
            assertEquals(0, engineA.sync().failures)

            assertEquals(0, engineB.sync().failures)
            var taskB = requireNotNull(storeB.getTask(taskUid))
            assertEquals(newTask.title, taskB.title)

            taskB = taskB.copy(notes = "Änderung von Client B", dirtyMask = setOf(DirtyField.NOTES))
            storeB.upsertTask(taskB)
            enqueue(storeB, PendingOpType.UPDATE, taskB)
            assertEquals(0, engineB.sync().failures)
            assertEquals(0, engineA.sync().failures)
            assertEquals("Änderung von Client B", storeA.getTask(taskUid)?.notes)

            val baselineA = requireNotNull(storeA.getTask(taskUid))
            val baselineB = requireNotNull(storeB.getTask(taskUid))
            val updateA = baselineA.copy(title = "Titel von Client A", dirtyMask = setOf(DirtyField.TITLE))
            val updateB = baselineB.copy(title = "Titel von Client B", dirtyMask = setOf(DirtyField.TITLE))
            storeA.upsertTask(updateA)
            enqueue(storeA, PendingOpType.UPDATE, updateA)
            assertEquals(0, engineA.sync().failures)
            storeB.upsertTask(updateB)
            enqueue(storeB, PendingOpType.UPDATE, updateB)
            val conflictResult = engineB.sync()
            assertEquals(1, conflictResult.conflicts)
            assertEquals(0, conflictResult.failures)
            assertEquals("Titel von Client A", storeB.getTask(taskUid)?.title)
            val conflictCopy = storeB.getTasks().firstOrNull {
                it.uid != taskUid && it.title == "Titel von Client B (Konflikt)"
            }
            assertNotNull("Second client did not keep a conflict copy", conflictCopy)
            assertNotNull(requireNotNull(conflictCopy).href)

            val deleteTask = requireNotNull(storeA.getTask(taskUid))
            storeA.deleteTask(taskUid)
            enqueue(storeA, PendingOpType.DELETE, deleteTask)
            assertEquals(0, engineA.sync().failures)
            assertEquals(0, engineB.sync().failures)
            assertNull("Deleted task remained on client B", storeB.getTask(taskUid))
        } finally {
            val cleanupHrefs = (storeA.getTasks() + storeB.getTasks())
                .filter { it.uid == taskUid || it.title.contains("(Konflikt)") }
                .map { it.href ?: "${child.href.trimEnd('/')}/${it.uid}.ics" }
                .toSet() + "${child.href.trimEnd('/')}/$taskUid.ics"
            cleanupHrefs.forEach { href ->
                try {
                    clientA.delete(href)
                } catch (failure: DavException) {
                    if (failure.status != 404) failures += failure
                } catch (failure: Exception) {
                    failures += failure
                }
            }
            if (childShared) runCatching { apiA.unshareList(child, sharee.href) }.onFailure(failures::add)
            if (parentShared) runCatching { apiA.unshareList(parent, sharee.href) }.onFailure(failures::add)
            if (failures.isNotEmpty()) throw IllegalStateException("M2c live test cleanup failed")
        }
    }

    private suspend fun enqueue(store: InMemorySyncStore, type: PendingOpType, task: Task) {
        store.upsertPendingOp(
            PendingOp(
                id = UUID.randomUUID().toString(), type = type, listId = task.listId,
                taskUid = task.uid, payload = PendingTaskPayloadCodec.encode(task, VTodoCodec.render(task)),
                createdAt = Instant.now(),
            ),
        )
    }

    private fun readTestEnvironment(): Map<String, String> {
        val fromFile = System.getenv("NC_TEST_ENV_FILE")?.let(::File)?.takeIf(File::isFile)
            ?.readLines(StandardCharsets.UTF_8).orEmpty().mapNotNull { line ->
                val entry = line.trim().removePrefix("export ")
                if (entry.isBlank() || entry.startsWith('#')) return@mapNotNull null
                val separator = entry.indexOf('=')
                if (separator <= 0) return@mapNotNull null
                val key = entry.substring(0, separator).trim()
                var value = entry.substring(separator + 1).trim()
                if (value.length >= 2 && value.first() == value.last() && value.first() in "\"'") {
                    value = value.substring(1, value.length - 1)
                }
                key to value
            }.toMap()
        return fromFile + System.getenv().filterKeys { it.startsWith("NC_TEST_") }
    }

    private fun liveClient(env: Map<String, String>, userKey: String, passKey: String): DavClient {
        val baseUrl = env.getValue("NC_TEST_URL").toHttpUrl()
        val credentials = AccountCredentials(
            serverUrl = baseUrl.toString().trimEnd('/'),
            loginName = env.getValue(userKey),
            appPassword = env.getValue(passKey),
        )
        return DavClient(OkHttpClient(), baseUrl, { credentials })
    }

    private companion object {
        const val PARENT_LIST_ID = "11111111-1111-4111-8111-111111111111"
        const val CHILD_LIST_ID = "22222222-2222-4222-8222-222222222222"
    }
}
