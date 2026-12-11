package de.todonc.ui.screen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import android.net.Uri
import de.todonc.data.attachment.AttachmentApi
import de.todonc.data.attachment.AttachmentTooLargeException
import de.todonc.data.caldav.Principal
import de.todonc.data.repo.ListRepository
import de.todonc.data.repo.TaskRepository
import de.todonc.data.share.SharingRepository
import de.todonc.data.share.PrincipalSearchApi
import de.todonc.data.mday.MyDayRepository
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Due
import de.todonc.domain.model.Importance
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Share
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.isOwnedBy
import de.todonc.domain.model.TaskStatus
import de.todonc.domain.validation.TaskValidator
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.io.File

enum class TaskViewFilter { LIST, TASKS, PLANNED, IMPORTANT, MY_DAY }

data class TaskListUiState(
    val title: String = "Aufgaben",
    val list: TaskList? = null,
    val lists: List<TaskList> = emptyList(),
    val activeTasks: List<Task> = emptyList(),
    val completedTasks: List<Task> = emptyList(),
    val stepCounts: Map<String, Int> = emptyMap(),
    val stepCompletedCounts: Map<String, Int> = emptyMap(),
    val filter: TaskViewFilter = TaskViewFilter.TASKS,
    val myDayTaskUids: Set<String> = emptySet(),
    val myDayDate: LocalDate = LocalDate.now(),
    val myDayError: String? = null,
    val quickAddError: String? = null,
    val shares: List<Share> = emptyList(),
    val isOwner: Boolean = true,
    val shareSearchResults: List<Principal> = emptyList(),
    val shareBusy: Boolean = false,
    val shareError: String? = null,
)

private data class ShareUi(
    val shares: List<Share> = emptyList(),
    val searchResults: List<Principal> = emptyList(),
    val busy: Boolean = false,
    val error: String? = null,
)


@OptIn(ExperimentalCoroutinesApi::class)
class TaskListViewModel(
    private val repository: TaskRepository,
    private val listId: String?,
    private val filter: TaskViewFilter,
    private val myDayRepository: MyDayRepository? = null,
    private val sharingRepository: SharingRepository? = null,
    private val listRepository: ListRepository? = null,
    private val currentUserLogin: String? = null,
) : ViewModel() {
    private val today = MutableStateFlow(LocalDate.now())
    private val myDayError = MutableStateFlow<String?>(null)
    private val quickAddError = MutableStateFlow<String?>(null)
    private val shares = MutableStateFlow<List<Share>>(emptyList())
    private val shareSearchResults = MutableStateFlow<List<Principal>>(emptyList())
    private val shareBusy = MutableStateFlow(false)
    private val shareError = MutableStateFlow<String?>(null)
    private val shareUi = combine(shares, shareSearchResults, shareBusy, shareError) { s, r, b, e ->
        ShareUi(s, r, b, e)
    }
    private val myDayEntries = myDayRepository?.let { repo ->
        today.flatMapLatest { date -> repo.observeEntries(date).map { date to it } }
    } ?: flowOf(LocalDate.now() to emptyList())
    val state = combine(
        combine(
            combine(repository.observeAllTasks(), repository.observeLists()) { tasks, lists -> tasks to lists },
            myDayEntries,
        ) { (tasks, lists), (date, entries) ->
            projectTaskListState(tasks, lists, listId, filter, entries.mapTo(linkedSetOf()) { it.taskUid }, date)
        },
        myDayError,
    ) { uiState, error -> uiState.copy(myDayError = error) }
        .combine(shareUi) { uiState, share ->
            uiState.copy(
                shares = share.shares,
                isOwner = uiState.list?.isOwnedBy(currentUserLogin) ?: true,
                shareSearchResults = share.searchResults,
                shareBusy = share.busy,
                shareError = share.error,
            )
        }
        .combine(quickAddError) { uiState, error -> uiState.copy(quickAddError = error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaskListUiState(filter = filter))

    init {
        if (filter == TaskViewFilter.MY_DAY) refreshMyDayFromRoom()
        if (listId != null) refreshShares()
    }

    private val deletedForUndo = MutableStateFlow<List<Task>?>(null)

    fun setCompleted(task: Task, completed: Boolean) {
        viewModelScope.launch {
            val now = if (completed) Instant.now() else null
            repository.updateTask(
                task.copy(
                    status = if (completed) TaskStatus.COMPLETED else TaskStatus.NEEDS_ACTION,
                    completedAt = now,
                    percentComplete = if (completed) 100 else 0,
                ),
                setOf(DirtyField.STATUS, DirtyField.COMPLETED_AT, DirtyField.PERCENT_COMPLETE),
            )
        }
    }

    suspend fun addQuickTask(title: String, due: Due?, reminder: Reminder?, rrule: String?): Boolean {
        val normalizedTitle = title.trim()
        if (normalizedTitle.isEmpty()) return false
        val targetList = if (listId != null) {
            state.value.list?.takeIf { !it.readOnly }
        } else {
            state.value.lists.firstOrNull { !it.readOnly && !it.isMyDay }
        }
        if (targetList == null) {
            quickAddError.value = "Keine beschreibbare Liste für die Aufgabe verfügbar."
            return false
        }
        return try {
            val order = (repository.observeTasks(targetList.listId).first().maxOfOrNull(Task::sortOrder) ?: 0) + 1024
            repository.createTask(
                targetList,
                Task(
                    uid = UUID.randomUUID().toString(),
                    listId = targetList.listId,
                    title = normalizedTitle,
                    due = due,
                    reminder = reminder,
                    rrule = rrule,
                    sortOrder = order,
                ),
            )
            quickAddError.value = null
            true
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            quickAddError.value = "Aufgabe konnte nicht angelegt werden. Bitte erneut versuchen."
            false
        }
    }

    fun delete(task: Task) {
        viewModelScope.launch {
            val all = repository.observeAllTasks().stateIn(viewModelScope).value
            val descendants = descendantsOf(task, all)
            val snapshot = descendants + task
            deletedForUndo.value = snapshot.asReversed()
            repository.deleteTasks(snapshot)
        }
    }

    fun undoDelete() {
        val snapshot = deletedForUndo.value ?: return
        viewModelScope.launch {
            repository.restoreTasks(snapshot)
            deletedForUndo.value = null
        }
    }

    fun setCompletedMany(tasks: List<Task>, completed: Boolean) {
        viewModelScope.launch {
            val now = if (completed) Instant.now() else null
            tasks.forEach { task ->
                repository.updateTask(
                    task.copy(
                        status = if (completed) TaskStatus.COMPLETED else TaskStatus.NEEDS_ACTION,
                        completedAt = now,
                        percentComplete = if (completed) 100 else 0,
                    ),
                    setOf(DirtyField.STATUS, DirtyField.COMPLETED_AT, DirtyField.PERCENT_COMPLETE),
                )
            }
        }
    }

    fun setDue(tasks: List<Task>, due: Due?) {
        viewModelScope.launch {
            tasks.forEach { task ->
                val reminder = if (due == null) null else task.reminder
                val dirty = buildSet {
                    add(DirtyField.DUE)
                    if (reminder != task.reminder) add(DirtyField.REMINDER)
                }
                repository.updateTask(task.copy(due = due, reminder = reminder), dirty)
            }
        }
    }

    fun setImportant(tasks: List<Task>) {
        viewModelScope.launch {
            tasks.forEach { task -> repository.updateTask(task.copy(priority = 1), setOf(DirtyField.PRIORITY)) }
        }
    }

    fun toggleImportant(task: Task) {
        viewModelScope.launch {
            repository.updateTask(
                task.copy(priority = if (task.priority in 1..4) 0 else 1),
                setOf(DirtyField.PRIORITY),
            )
        }
    }

    fun deleteMany(tasks: List<Task>) {
        viewModelScope.launch {
            val all = repository.observeAllTasks().first()
            val snapshot = buildList {
                tasks.forEach { task ->
                    add(task)
                    addAll(descendantsOf(task, all))
                }
            }
            deletedForUndo.value = snapshot.asReversed()
            repository.deleteTasks(snapshot)
        }
    }

    fun moveTasks(tasks: List<Task>, targetListId: String) {
        viewModelScope.launch {
            val target = state.value.lists.firstOrNull { it.listId == targetListId } ?: return@launch
            if (target.readOnly || target.isMyDay) return@launch
            val all = repository.observeAllTasks().first()
            tasks.filter { it.parentTaskId == null }.forEach { task ->
                val moved = repository.moveTask(task, target)
                all.filter { it.parentTaskId == task.uid }.forEach { child ->
                    repository.copyTask(child, target, parentTaskId = moved.uid)
                    repository.deleteTask(child)
                }
            }
        }
    }

    fun copyTasks(tasks: List<Task>, targetListId: String) {
        viewModelScope.launch {
            val target = state.value.lists.firstOrNull { it.listId == targetListId } ?: return@launch
            if (target.readOnly || target.isMyDay) return@launch
            val all = repository.observeAllTasks().first()
            tasks.filter { it.parentTaskId == null }.forEach { task ->
                val copy = repository.copyTask(task, target)
                all.filter { it.parentTaskId == task.uid }.forEach { child ->
                    repository.copyTask(child, target, parentTaskId = copy.uid)
                }
            }
        }
    }

    fun toggleMyDayMany(tasks: List<Task>, add: Boolean) {
        val repo = myDayRepository ?: return
        viewModelScope.launch {
            try {
                tasks.forEach { task -> if (add) repo.add(task, today.value) else repo.remove(task, today.value) }
                myDayError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                myDayError.value = "Mein Tag konnte nicht aktualisiert werden."
            }
        }
    }

    fun refreshShares() {
        val repo = sharingRepository ?: return
        viewModelScope.launch {
            val list = repository.observeLists().first().firstOrNull { it.listId == listId } ?: return@launch
            runCatching { repo.loadShares(list) }
                .onSuccess { shares.value = it; shareError.value = null }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it else shareError.value = it.message ?: "Freigaben konnten nicht geladen werden." }
        }
    }

    private var shareSearchJob: Job? = null

    fun searchPrincipals(query: String) {
        val repo = sharingRepository ?: return
        shareSearchJob?.cancel()
        shareSearchJob = viewModelScope.launch {
            delay(300)
            shareBusy.value = true
            try {
                shareSearchResults.value = repo.search(query)
                shareError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                shareSearchResults.value = emptyList()
                shareError.value = failure.message ?: "Benutzersuche fehlgeschlagen."
            } finally {
                shareBusy.value = false
            }
        }
    }

    fun sharePerson(principal: Principal, readOnly: Boolean) {
        val repo = sharingRepository ?: return
        viewModelScope.launch {
            val list = state.value.list ?: return@launch
            shareBusy.value = true
            try {
                repo.share(list, principal.href, readOnly, recursive = false)
                shares.value = repo.loadShares(list)
                shareError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                shareError.value = failure.message ?: "Freigabe fehlgeschlagen."
            } finally {
                shareBusy.value = false
            }
        }
    }

    fun unsharePerson(share: Share) {
        val repo = sharingRepository ?: return
        viewModelScope.launch {
            val list = state.value.list ?: return@launch
            shareBusy.value = true
            try {
                repo.unshare(list, share.principalHref, recursive = false)
                shares.value = repo.loadShares(list)
                shareError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                shareError.value = failure.message ?: "Freigabe konnte nicht entfernt werden."
            } finally {
                shareBusy.value = false
            }
        }
    }

    fun leaveList(loginName: String?) {
        val repo = sharingRepository ?: return
        val name = loginName ?: return
        viewModelScope.launch {
            val list = state.value.list ?: return@launch
            shareBusy.value = true
            try {
                repo.leave(list, name)
                shareError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                shareError.value = failure.message ?: "Liste konnte nicht verlassen werden."
            } finally {
                shareBusy.value = false
            }
        }
    }

    fun reorderAll(orderedUids: List<String>) {
        viewModelScope.launch {
            persistTaskOrder(repository, state.value.activeTasks, orderedUids)
        }
    }

    fun toggleMyDay(task: Task, add: Boolean) {
        val repo = myDayRepository ?: return
        viewModelScope.launch {
            try {
                if (add) repo.add(task, today.value) else repo.remove(task, today.value)
                myDayError.value = null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                myDayError.value = "Mein Tag konnte nicht aktualisiert werden."
            }
        }
    }

    fun refreshMyDay() {
        val repo = myDayRepository ?: return
        today.value = LocalDate.now()
        viewModelScope.launch {
            try {
                repo.reload()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Room keeps the last known My Day index available offline.
            }
        }
    }

    private fun refreshMyDayFromRoom() {
        val repo = myDayRepository ?: return
        viewModelScope.launch {
            try {
                repo.ensureCalendar()
                repo.refresh()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Room keeps the last known My Day index available offline.
            }
        }
    }

    private fun descendantsOf(parent: Task, tasks: List<Task>): List<Task> {
        val visited = mutableSetOf(parent.uid)
        fun collect(parentUid: String): List<Task> {
            val children = tasks.filter { it.parentTaskId == parentUid && visited.add(it.uid) }
            return children.flatMap { collect(it.uid) } + children
        }
        return collect(parent.uid)
    }

}

internal suspend fun persistTaskOrder(repository: TaskRepository, tasks: List<Task>, orderedUids: List<String>) {
    val byUid = tasks.associateBy { it.uid }
    val ordered = orderedUids.mapNotNull(byUid::get)
    ordered.forEachIndexed { index, task ->
        val order = (index + 1) * 1024
        if (task.sortOrder != order) {
            repository.updateTask(task.copy(sortOrder = order), setOf(DirtyField.SORT_ORDER))
        }
    }
}

fun projectTaskListState(
    tasks: List<Task>,
    lists: List<TaskList>,
    listId: String?,
    filter: TaskViewFilter,
    myDayTaskUids: Set<String> = emptySet(),
    myDayDate: LocalDate = LocalDate.now(),
): TaskListUiState {
    val list = lists.firstOrNull { it.listId == listId }
    val readOnlyListIds = lists.filter(TaskList::readOnly).mapTo(mutableSetOf()) { it.listId }
    val candidates = when (filter) {
        TaskViewFilter.LIST -> tasks.filter { it.listId == listId }
        TaskViewFilter.TASKS -> tasks.filterNot { it.listId in readOnlyListIds }
        TaskViewFilter.PLANNED -> tasks.filter { it.due != null && it.status !in setOf(TaskStatus.COMPLETED, TaskStatus.CANCELLED) }
        TaskViewFilter.IMPORTANT -> tasks.filter { it.priority in 1..4 }
        TaskViewFilter.MY_DAY -> tasks.filter { it.uid in myDayTaskUids }
    }.filter { it.parentTaskId == null }
    val visible = candidates.filter { it.status != TaskStatus.CANCELLED }.let { filtered ->
        if (filter == TaskViewFilter.PLANNED) {
            filtered.sortedWith(compareBy<Task>({ dueSortValue(it) }, { it.sortOrder }, { it.title.lowercase() }, { it.uid }))
        } else {
            filtered.sortedWith(compareBy<Task>({ it.sortOrder }, { dueSortValue(it) }, { it.title.lowercase() }, { it.uid }))
        }
    }
    return TaskListUiState(
        title = when (filter) {
            TaskViewFilter.LIST -> list?.name ?: "Aufgaben"
            TaskViewFilter.TASKS -> "Aufgaben"
            TaskViewFilter.PLANNED -> "Geplant"
            TaskViewFilter.IMPORTANT -> "Wichtig"
            TaskViewFilter.MY_DAY -> "Mein Tag"
        },
        list = list,
        lists = lists.filterNot(TaskList::isMyDay),
        activeTasks = visible.filterNot(Task::isCompleted),
        completedTasks = visible.filter(Task::isCompleted),
        stepCounts = tasks.filter { it.parentTaskId != null }.groupingBy { it.parentTaskId!! }.eachCount(),
        stepCompletedCounts = tasks.filter { it.parentTaskId != null && it.isCompleted }
            .groupingBy { it.parentTaskId!! }.eachCount(),
        filter = filter,
        myDayTaskUids = myDayTaskUids,
        myDayDate = myDayDate,
    )
}

private fun dueSortValue(task: Task): String = when (val due = task.due) {
    is Due.AllDay -> due.date.toString()
    is Due.AtTime -> due.dateTime.toString()
    null -> "9999"
}

class TaskListViewModelFactory(
    private val repository: TaskRepository,
    private val listId: String?,
    private val filter: TaskViewFilter,
    private val myDayRepository: MyDayRepository? = null,
    private val sharingRepository: SharingRepository? = null,
    private val listRepository: ListRepository? = null,
    private val currentUserLogin: String? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        TaskListViewModel(repository, listId, filter, myDayRepository, sharingRepository, listRepository, currentUserLogin) as T
}

data class TaskDetailUiState(
    val task: Task,
    val original: Task? = null,
    val lists: List<TaskList> = emptyList(),
    val children: List<Task> = emptyList(),
    val promotedSteps: List<Task> = emptyList(),
    val validationMessage: String? = null,
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val isInMyDay: Boolean = false,
    val myDayError: String? = null,
    val principalResults: List<Principal> = emptyList(),
    val principalSearchError: String? = null,
    val currentUserName: String? = null,
    val currentUserEmail: String? = null,
    val attachmentBusy: Boolean = false,
    val attachmentError: String? = null,
    val openedAttachmentFile: File? = null,
    val openedAttachmentMimeType: String? = null,
)

class TaskDetailViewModel(
    private val repository: TaskRepository,
    private val requestedListId: String,
    private val taskUid: String?,
    private val myDayRepository: MyDayRepository? = null,
    private val principalSearchApi: PrincipalSearchApi? = null,
    currentUserName: String? = null,
    currentUserEmail: String? = null,
    private val attachmentApi: AttachmentApi? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        TaskDetailUiState(
            task = Task(uid = taskUid ?: UUID.randomUUID().toString(), listId = requestedListId, title = ""),
            currentUserName = currentUserName,
            currentUserEmail = currentUserEmail,
        ),
    )
    val state = mutableState.asStateFlow()
    private var initialized = taskUid == null
    private var autoSaveJob: Job? = null
    private val saveMutex = Mutex()

    init {
        viewModelScope.launch {
            repository.observeLists().collect { lists -> mutableState.value = mutableState.value.copy(lists = lists) }
        }
        viewModelScope.launch {
            repository.observeAllTasks().collect { tasks ->
                if (!initialized && taskUid != null) {
                    val loaded = tasks.firstOrNull { it.uid == taskUid }
                    if (loaded != null) {
                        initialized = true
                        mutableState.value = mutableState.value.copy(task = loaded, original = loaded)
                    }
                }
                val current = mutableState.value
                if (current.original != null) {
                    mutableState.value = current.copy(children = tasks.filter { it.parentTaskId == current.task.uid }.sortedBy(Task::sortOrder))
                }
            }
        }
        if (taskUid != null) viewModelScope.launch {
            repository.getTask(taskUid)?.let { loaded ->
                initialized = true
                mutableState.value = mutableState.value.copy(task = loaded, original = loaded)
            }
        }
        if (taskUid != null) myDayRepository?.let { repo ->
            viewModelScope.launch {
                repo.observeIsInMyDay(taskUid, LocalDate.now()).collect { inMyDay ->
                    mutableState.value = mutableState.value.copy(isInMyDay = inMyDay)
                }
            }
        }
    }

    fun edit(transform: (Task) -> Task) {
        mutableState.value = mutableState.value.copy(
            task = transform(mutableState.value.task), validationMessage = null, saved = false,
        )
        scheduleAutoSave()
    }

    fun searchPrincipals(query: String) {
        val api = principalSearchApi ?: return
        viewModelScope.launch {
            if (query.isBlank()) {
                mutableState.value = mutableState.value.copy(principalResults = emptyList(), principalSearchError = null)
                return@launch
            }
            try {
                val results = api.searchPrincipals(query.trim())
                mutableState.value = mutableState.value.copy(principalResults = results, principalSearchError = null)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(principalResults = emptyList(), principalSearchError = "Benutzer konnten nicht gesucht werden.")
            }
        }
    }

    fun assign(principal: Principal?) {
        edit { task -> task.copy(
            assigneeEmail = principal?.href?.trimEnd('/')?.substringAfterLast('/')?.takeIf(String::isNotBlank),
            assigneeName = principal?.displayName,
        ) }
        mutableState.value = mutableState.value.copy(principalResults = emptyList())
    }

    fun addAttachment(uri: Uri) {
        val current = mutableState.value
        val list = current.lists.firstOrNull { it.listId == current.task.listId }
        val api = attachmentApi ?: return
        if (current.original == null || list?.readOnly != false || current.attachmentBusy) return
        mutableState.value = current.copy(attachmentBusy = true, attachmentError = null)
        viewModelScope.launch {
            try {
                val attachment = api.upload(current.task.listId, current.task.uid, uri)
                edit { task -> task.copy(attachments = task.attachments + attachment) }
                mutableState.value = mutableState.value.copy(attachmentBusy = false)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: AttachmentTooLargeException) {
                mutableState.value = mutableState.value.copy(attachmentBusy = false, attachmentError = "Dateien dürfen höchstens 25 MiB groß sein.")
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(attachmentBusy = false, attachmentError = "Datei konnte nicht hochgeladen werden.")
            }
        }
    }

    fun removeAttachment(attachment: Attachment) {
        val current = mutableState.value
        val list = current.lists.firstOrNull { it.listId == current.task.listId }
        if (current.original == null || list?.readOnly != false) return
        edit { task -> task.copy(attachments = task.attachments - attachment) }
    }

    fun openAttachment(attachment: Attachment) {
        val api = attachmentApi ?: return
        if (mutableState.value.attachmentBusy) return
        mutableState.value = mutableState.value.copy(attachmentBusy = true, attachmentError = null)
        viewModelScope.launch {
            try {
                val file = api.download(attachment)
                mutableState.value = mutableState.value.copy(
                    attachmentBusy = false,
                    openedAttachmentFile = file,
                    openedAttachmentMimeType = attachment.mimeType,
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(attachmentBusy = false, attachmentError = "Datei konnte nicht geöffnet werden.")
            }
        }
    }

    fun clearOpenedAttachment() {
        mutableState.value = mutableState.value.copy(openedAttachmentFile = null, openedAttachmentMimeType = null)
    }

    fun reportAttachmentOpenFailure() {
        mutableState.value = mutableState.value.copy(
            openedAttachmentFile = null,
            openedAttachmentMimeType = null,
            attachmentError = "Für diesen Dateityp ist keine App zum Öffnen verfügbar.",
        )
    }

    fun toggleMyDay(task: Task, add: Boolean) {
        val repo = myDayRepository ?: return
        viewModelScope.launch {
            try {
                if (add) repo.add(task) else repo.remove(task)
                mutableState.value = mutableState.value.copy(myDayError = null)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = mutableState.value.copy(myDayError = "Mein Tag konnte nicht aktualisiert werden.")
            }
        }
    }

    fun save(closeAfterSave: Boolean = true) {
        autoSaveJob?.cancel()
        persist(closeAfterSave)
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(450)
            persist(closeAfterSave = false)
        }
    }

    private fun persist(closeAfterSave: Boolean) {
        viewModelScope.launch {
            saveMutex.withLock {
            val state = mutableState.value
            if (state.original == null && state.task.title.isBlank()) {
                if (closeAfterSave) mutableState.value = state.copy(saved = true)
                return@withLock
            }
            val task = state.task.copy(title = state.task.title.trim(), notes = state.task.notes?.trim()?.ifEmpty { null })
            val errors = TaskValidator.validate(task)
            if (errors.isNotEmpty()) {
                mutableState.value = state.copy(task = task, validationMessage = errors.first().let(::validationText))
                return@withLock
            }
            val targetList = state.lists.firstOrNull { it.listId == task.listId }
            if (targetList == null || targetList.readOnly) {
                mutableState.value = state.copy(validationMessage = if (targetList == null) "Bitte eine gültige Liste wählen." else "Diese Liste ist schreibgeschützt.")
                return@withLock
            }
            val original = state.original
            if (original == null) {
                val lastOrder = repository.observeTasks(task.listId).stateIn(viewModelScope).value.maxOfOrNull(Task::sortOrder) ?: 0
                val persistedParent = task.copy(sortOrder = lastOrder + 1024)
                repository.createTask(targetList, persistedParent)
                state.children.forEach { child -> repository.createTask(targetList, child.copy(listId = task.listId, parentTaskId = task.uid)) }
                state.promotedSteps.forEachIndexed { index, promoted ->
                    repository.createTask(targetList, promoted.copy(listId = task.listId, parentTaskId = null, sortOrder = lastOrder + (index + 2) * 1024))
                }
            } else {
                val changedFields = changedFields(original, task)
                if (changedFields.isNotEmpty()) repository.updateTask(task, changedFields)
            }
            val latest = mutableState.value
            val changedDuringSave = latest.task != state.task
            mutableState.value = latest.copy(
                task = if (changedDuringSave) latest.task else task,
                original = task,
                saved = closeAfterSave && !changedDuringSave,
                validationMessage = null,
            )
            if (changedDuringSave) {
                if (closeAfterSave) persist(closeAfterSave = true) else scheduleAutoSave()
            }
            }
        }
    }

    fun delete() {
        viewModelScope.launch {
            val all = repository.observeAllTasks().stateIn(viewModelScope).value
            val current = mutableState.value.task
            val descendants = all.filter { it.parentTaskId == current.uid }
            repository.deleteTasks(descendants.asReversed() + current)
            mutableState.value = mutableState.value.copy(deleted = true)
        }
    }

    fun addStep(title: String) {
        val state = mutableState.value
        val text = title.trim()
        val parent = state.task
        val list = state.lists.firstOrNull { it.listId == parent.listId } ?: return
        if (text.isEmpty() || list.readOnly) return
        if (state.original == null) {
            val step = Task(
                uid = UUID.randomUUID().toString(), listId = parent.listId, title = text,
                parentTaskId = parent.uid, sortOrder = ((state.children.maxOfOrNull(Task::sortOrder) ?: 0) + 1024),
            )
            mutableState.value = state.copy(children = state.children + step)
            return
        }
        viewModelScope.launch {
            repository.createTask(
                list,
                Task(
                    uid = UUID.randomUUID().toString(), listId = parent.listId, title = text,
                    parentTaskId = parent.uid, sortOrder = ((state.children.maxOfOrNull(Task::sortOrder) ?: 0) + 1024),
                ),
            )
        }
    }

    fun toggleStep(step: Task) {
        if (mutableState.value.original == null) {
            val completed = !step.isCompleted
            mutableState.value = mutableState.value.copy(children = mutableState.value.children.map {
                if (it.uid == step.uid) it.copy(
                    status = if (completed) TaskStatus.COMPLETED else TaskStatus.NEEDS_ACTION,
                    percentComplete = if (completed) 100 else 0,
                    completedAt = if (completed) Instant.now() else null,
                ) else it
            })
            return
        }
        viewModelScope.launch {
            val completed = !step.isCompleted
            repository.updateTask(
                step.copy(status = if (completed) TaskStatus.COMPLETED else TaskStatus.NEEDS_ACTION,
                    percentComplete = if (completed) 100 else 0, completedAt = if (completed) Instant.now() else null),
                setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT),
            )
        }
    }

    fun deleteStep(step: Task) {
        if (mutableState.value.original == null) {
            mutableState.value = mutableState.value.copy(children = mutableState.value.children.filterNot { it.uid == step.uid })
            return
        }
        viewModelScope.launch { repository.deleteTask(step) }
    }

    fun promoteStep(step: Task) {
        if (mutableState.value.original == null) {
            mutableState.value = mutableState.value.copy(
                children = mutableState.value.children.filterNot { it.uid == step.uid },
                promotedSteps = mutableState.value.promotedSteps + step.copy(parentTaskId = null),
            )
            return
        }
        viewModelScope.launch {
            repository.updateTask(step.copy(parentTaskId = null), setOf(DirtyField.PARENT_TASK_ID))
        }
    }

    private fun changedFields(before: Task, after: Task): Set<DirtyField> = buildSet {
        if (before.title != after.title) add(DirtyField.TITLE)
        if (before.notes != after.notes) add(DirtyField.NOTES)
        if (before.due != after.due) add(DirtyField.DUE)
        if (before.reminder != after.reminder) add(DirtyField.REMINDER)
        if (before.rrule != after.rrule) add(DirtyField.RRULE)
        if (before.priority != after.priority) add(DirtyField.PRIORITY)
        if (before.status != after.status) add(DirtyField.STATUS)
        if (before.percentComplete != after.percentComplete) add(DirtyField.PERCENT_COMPLETE)
        if (before.completedAt != after.completedAt) add(DirtyField.COMPLETED_AT)
        if (before.parentTaskId != after.parentTaskId) add(DirtyField.PARENT_TASK_ID)
        if (before.assigneeEmail != after.assigneeEmail) add(DirtyField.ASSIGNEE_EMAIL)
        if (before.assigneeName != after.assigneeName) add(DirtyField.ASSIGNEE_NAME)
        if (before.sortOrder != after.sortOrder) add(DirtyField.SORT_ORDER)
        if (before.attachments != after.attachments) add(DirtyField.ATTACHMENTS)
    }

    private fun validationText(error: de.todonc.domain.validation.ValidationError): String = when (error) {
        de.todonc.domain.validation.ValidationError.EmptyTitle -> "Bitte einen Titel eingeben."
        de.todonc.domain.validation.ValidationError.TitleTooLong -> "Der Titel ist zu lang."
        de.todonc.domain.validation.ValidationError.NotesTooLong -> "Die Notizen sind zu lang."
        de.todonc.domain.validation.ValidationError.ReminderWithoutDue -> "Eine relative Erinnerung benötigt ein Fälligkeitsdatum."
        de.todonc.domain.validation.ValidationError.ReminderAfterDue -> "Die Erinnerung liegt nach dem Fälligkeitstermin."
        else -> "Die Aufgabe enthält ungültige Angaben."
    }
}

class TaskDetailViewModelFactory(
    private val repository: TaskRepository,
    private val listId: String,
    private val taskUid: String?,
    private val myDayRepository: MyDayRepository? = null,
    private val principalSearchApi: PrincipalSearchApi? = null,
    private val currentUserName: String? = null,
    private val currentUserEmail: String? = null,
    private val attachmentApi: AttachmentApi? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = TaskDetailViewModel(
        repository, listId, taskUid, myDayRepository, principalSearchApi, currentUserName, currentUserEmail, attachmentApi,
    ) as T
}

fun dueFromFields(date: String, time: String, allDay: Boolean): Due? {
    if (date.isBlank()) return null
    return if (allDay || time.isBlank()) Due.AllDay(LocalDate.parse(date))
    else Due.AtTime(LocalDateTime.parse("${date}T$time"), java.time.ZoneId.systemDefault().id)
}

fun reminderFromChoice(choice: String, dateTime: String = ""): Reminder? = when (choice) {
    "due" -> Reminder.Relative(Duration.ZERO)
    "5" -> Reminder.Relative(Duration.ofMinutes(-5))
    "15" -> Reminder.Relative(Duration.ofMinutes(-15))
    "60" -> Reminder.Relative(Duration.ofMinutes(-60))
    "absolute" -> dateTime.takeIf(String::isNotBlank)?.let { Reminder.Absolute(LocalDateTime.parse(it).atZone(java.time.ZoneId.systemDefault()).toInstant()) }
    else -> null
}

fun priorityForImportance(importance: Importance): Int = when (importance) {
    Importance.NONE -> 0
    Importance.LOW -> 9
    Importance.NORMAL -> 5
    Importance.HIGH -> 1
}
