package de.todonc.data.mday

import de.todonc.data.caldav.ListMetadata
import de.todonc.data.local.dao.MyDayDao
import de.todonc.data.local.entity.MyDayEntryEntity
import de.todonc.data.sync.SyncStore
import de.todonc.data.repo.TaskRepository
import de.todonc.domain.model.MyDayEntry
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

interface MyDayCalendarApi {
    suspend fun discoverCalendars(): List<TaskList>
    suspend fun createMyDayCalendar(name: String, color: String, metadata: ListMetadata): String
}

class MyDayRepository(
    private val myDayDao: MyDayDao,
    private val store: SyncStore,
    private val taskRepository: TaskRepository,
    private val calendarApi: MyDayCalendarApi,
    private val sync: suspend () -> Unit = {},
) {
    private val calendarMutex = Mutex()

    suspend fun ensureCalendar(): TaskList = calendarMutex.withLock {
        val discovered = calendarApi.discoverCalendars()
        store.upsertLists(discovered)
        discovered.firstOrNull(TaskList::isMyDay)?.let { return@withLock it }

        val id = UUID.randomUUID().toString()
        val metadata = ListMetadata(app = MY_DAY_APP, listId = id)
        val href = calendarApi.createMyDayCalendar(CALENDAR_NAME, CALENDAR_COLOR, metadata)
        val list = TaskList(
            listId = id,
            href = href,
            name = CALENDAR_NAME,
            color = CALENDAR_COLOR,
            order = 0,
            isMyDay = true,
        )
        store.upsertLists(listOf(list))
        list
    }

    suspend fun add(task: Task, date: LocalDate = LocalDate.now()) {
        val list = ensureCalendar()
        require(task.listId != list.listId) { "My-Day-Einträge können nicht erneut zu My Day hinzugefügt werden." }
        require(store.getTask(task.uid) != null) { "Die Aufgabe wurde nicht gefunden." }
        val entry = MyDayEntry(task.uid, date)
        val entryTaskUid = entryUid(task.uid, date)
        if (taskRepository.getTask(entryTaskUid) == null) {
            val payload = json.encodeToString(EntryDescription(taskUid = task.uid, listId = task.listId, date = date.toString()))
            val entryTask = Task(
                uid = entryTaskUid,
                listId = list.listId,
                title = "My Day $date",
                notes = payload,
                rawIcs = """
                    BEGIN:VCALENDAR
                    VERSION:2.0
                    PRODID:-//ToDoNC//ToDoNC Todo//DE
                    BEGIN:VTODO
                    UID:$entryTaskUid
                    X-TODONC-MYDAY:1
                    END:VTODO
                    END:VCALENDAR
                """.trimIndent().replace("\n", "\r\n") + "\r\n",
            )
            taskRepository.createTask(list, entryTask)
        }
        myDayDao.insert(MyDayEntryEntity(task.uid, date))
        syncAndRefresh()
    }

    suspend fun remove(task: Task, date: LocalDate = LocalDate.now()) {
        ensureCalendar()
        val entryTaskUid = entryUid(task.uid, date)
        taskRepository.getTask(entryTaskUid)?.let { entryTask -> taskRepository.deleteTask(entryTask) }
        myDayDao.delete(task.uid, date)
        syncAndRefresh()
    }

    suspend fun entries(date: LocalDate): List<MyDayEntry> =
        myDayDao.getForDate(date).map { MyDayEntry(it.taskUid, it.localDate) }

    suspend fun isInMyDay(taskUid: String, date: LocalDate): Boolean = myDayDao.contains(taskUid, date)

    fun observeEntries(date: LocalDate): Flow<List<MyDayEntry>> = myDayDao.observeForDate(date).map { rows ->
        rows.map { MyDayEntry(it.taskUid, it.localDate) }
    }

    fun observeIsInMyDay(taskUid: String, date: LocalDate): Flow<Boolean> =
        myDayDao.observeForDate(date).map { rows -> rows.any { it.taskUid == taskUid } }

    /** Rebuilds the local index from the hidden calendar after CalDAV has pulled its VTODOs. */
    suspend fun refresh() {
        val hiddenListIds = store.getLists().filter(TaskList::isMyDay).mapTo(hashSetOf(), TaskList::listId)
        val sourceTasks = buildList {
            store.getTasks().filter { it.listId in hiddenListIds }.forEach { task ->
                if (task.rawIcs.orEmpty().lineSequence().none { it.trim().equals("X-TODONC-MYDAY:1", ignoreCase = true) }) {
                    return@forEach
                }
                val description = task.notes?.let(::decodeDescription) ?: return@forEach
                if (description.date.isBlank()) return@forEach
                val date = runCatching { LocalDate.parse(description.date) }.getOrNull() ?: return@forEach
                if (store.getTask(description.taskUid)?.listId != description.listId) return@forEach
                add(MyDayEntryEntity(description.taskUid, date))
            }
        }.distinctBy { it.taskUid to it.localDate }
        myDayDao.replaceAll(sourceTasks)
    }

    suspend fun reload() {
        ensureCalendar()
        syncAndRefresh()
    }

    private suspend fun syncAndRefresh() {
        try {
            sync()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Keep the optimistic Room state and pending operation for the next background sync.
        }
        refresh()
    }

    private fun decodeDescription(value: String): EntryDescription? = try {
        json.decodeFromString<EntryDescription>(value)
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: SerializationException) {
        null
    }

    private fun entryUid(taskUid: String, date: LocalDate): String =
        "myday-${date.format(DATE_FORMAT)}-$taskUid@todonc"

    @Serializable
    private data class EntryDescription(val taskUid: String, val listId: String, val date: String)

    private companion object {
        const val MY_DAY_APP = "to-do-nc-myday"
        const val CALENDAR_NAME = "ToDoNC My Day (nicht bearbeiten)"
        const val CALENDAR_COLOR = "#3366FF"
        val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.BASIC_ISO_DATE
        val json = Json { encodeDefaults = true }
    }
}
