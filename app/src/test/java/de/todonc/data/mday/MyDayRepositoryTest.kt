package de.todonc.data.mday

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.todonc.AppContainer
import de.todonc.data.caldav.ListMetadata
import de.todonc.data.ical.VTodoCodec
import de.todonc.data.local.toEntity
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MyDayRepositoryTest {
    @Test
    fun createsCalendarOnceAndAddRemoveAreIdempotent() = runBlocking {
        val container = newContainer()
        try {
            val sourceList = TaskList("source", "/source/", "Einkauf", "#3366FF", 0)
            container.database.taskListDao().insert(sourceList.toEntity())
            val task = Task(uid = "source-task", listId = sourceList.listId, title = "Milch")
            container.taskRepository.createTask(sourceList, task)
            val calendarApi = FakeCalendarApi()
            var syncCount = 0
            val repo = MyDayRepository(
                container.database.myDayDao(), container.syncStore, container.taskRepository, calendarApi,
                sync = { syncCount++ },
            )
            val date = LocalDate.parse("2026-12-08")

            val first = repo.ensureCalendar()
            val second = repo.ensureCalendar()
            assertTrue(first.isMyDay)
            assertEquals(first.listId, second.listId)
            assertEquals(1, calendarApi.createCount)
            assertEquals("to-do-nc-myday", calendarApi.lastCreatedMetadata?.app)

            repo.add(task, date)
            repo.add(task, date)
            val storedEntry = container.taskRepository.getTask("myday-20261208-${task.uid}@todonc")!!
            val renderedEntry = VTodoCodec.render(storedEntry)
            assertTrue(renderedEntry.contains("X-TODONC-MYDAY:1"))
            val parsedEntry = VTodoCodec.parse(renderedEntry, first.listId).getOrThrow().task
            assertEquals("My Day $date", parsedEntry.title)
            assertTrue(parsedEntry.notes.orEmpty().contains("\"taskUid\":\"${task.uid}\""))
            assertTrue(repo.isInMyDay(task.uid, date))
            assertEquals(listOf(task.uid), repo.entries(date).map { it.taskUid })
            assertEquals(1, container.database.pendingOpDao().getAll().count { it.taskUid?.startsWith("myday-") == true })

            repo.remove(task, date)
            repo.remove(task, date)
            assertFalse(repo.isInMyDay(task.uid, date))
            assertEquals(0, container.database.pendingOpDao().getAll().count { it.taskUid?.startsWith("myday-") == true })
            assertEquals(4, syncCount)
        } finally {
            container.close()
        }
    }

    @Test
    fun refreshImportsRemoteEntriesWithoutDuplicatesAndRemovesStaleOnes() = runBlocking {
        val container = newContainer()
        try {
            val sourceList = TaskList("source", "/source/", "Einkauf", "#3366FF", 0)
            container.database.taskListDao().insert(sourceList.toEntity())
            val original = Task(uid = "source-task", listId = sourceList.listId, title = "Milch")
            container.taskRepository.createTask(sourceList, original)
            val calendarApi = FakeCalendarApi()
            val repo = MyDayRepository(container.database.myDayDao(), container.syncStore, container.taskRepository, calendarApi)
            val calendar = repo.ensureCalendar()
            val date = LocalDate.parse("2026-12-08")
            val entryUid = "myday-20261208-${original.uid}@todonc"
            container.syncStore.upsertTask(
                Task(
                    uid = entryUid,
                    listId = calendar.listId,
                    title = "My Day $date",
                    notes = """{"taskUid":"${original.uid}","listId":"${sourceList.listId}","date":"$date"}""",
                    rawIcs = "BEGIN:VCALENDAR\r\nBEGIN:VTODO\r\nX-TODONC-MYDAY:1\r\nEND:VTODO\r\nEND:VCALENDAR\r\n",
                ),
            )

            repo.refresh()
            repo.refresh()
            assertEquals(1, repo.entries(date).size)
            assertTrue(repo.isInMyDay(original.uid, date))

            container.syncStore.deleteTask(entryUid)
            repo.refresh()
            assertTrue(repo.entries(date).isEmpty())
        } finally {
            container.close()
        }
    }

    private fun newContainer() = AppContainer(
        ApplicationProvider.getApplicationContext<Context>(),
        "my-day-${UUID.randomUUID()}.db",
        InMemoryCredentialStore(),
    )

    private class FakeCalendarApi : MyDayCalendarApi {
        private val calendars = mutableListOf<TaskList>()
        var createCount = 0
            private set
        var lastCreatedMetadata: ListMetadata? = null
            private set

        override suspend fun discoverCalendars(): List<TaskList> = calendars.toList()

        override suspend fun createMyDayCalendar(name: String, color: String, metadata: ListMetadata): String {
            createCount++
            lastCreatedMetadata = metadata
            calendars += TaskList(
                listId = metadata.listId,
                href = "/calendars/my-day/",
                name = name,
                color = color,
                order = 0,
                isMyDay = metadata.app == "to-do-nc-myday",
            )
            return calendars.last().href
        }
    }
}
