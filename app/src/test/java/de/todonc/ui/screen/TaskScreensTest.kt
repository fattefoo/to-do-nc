package de.todonc.ui.screen

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.geometry.Offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import de.todonc.domain.model.Due
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Reminder
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import de.todonc.domain.model.TaskStatus
import de.todonc.data.caldav.Principal
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.StoredAccount
import de.todonc.data.transfer.TransferResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
class TaskScreensTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun deleteStripIsHiddenAtRestAndRevealedBySwipeDistance() {
        var offsetX by mutableFloatStateOf(0f)
        composeRule.setContent {
            Box(Modifier.size(width = 1_000.dp, height = 64.dp)) {
                SwipeDeleteRevealBackground(
                    offsetX = offsetX,
                    rowWidth = 1_000,
                    testTag = "swipe-delete-strip-test",
                )
            }
        }

        val strip = composeRule.onNodeWithTag("swipe-delete-strip-test")
        assertEquals(0, strip.fetchSemanticsNode().size.width)
        composeRule.onNodeWithContentDescription("Aufgabe löschen").assertDoesNotExist()

        composeRule.runOnIdle {
            offsetX = -500f
        }

        assertTrue(strip.fetchSemanticsNode().size.width > 0f)
        composeRule.onNodeWithContentDescription("Aufgabe löschen").assertIsDisplayed()
    }

    @Test
    fun quickAddComposerCreatesTaskFromInlineRow() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var addedTitle: String? = null
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name, list = list, lists = listOf(list),
                    activeTasks = listOf(Task(uid = "visible", listId = list.listId, title = "Schon vorhandene Aufgabe")),
                    filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onQuickAddTask = { title, _, _, _ -> addedTitle = title; true },
                showQuickAddTimingOptions = true,
            )
        }

        composeRule.onNodeWithContentDescription("Neue Aufgabe").performClick()
        composeRule.onNodeWithTag("quick-add-composer").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-title").assertIsFocused()
        composeRule.onNodeWithTag("list-header-title").assertIsDisplayed()
        composeRule.onNodeWithText("Schon vorhandene Aufgabe").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-due").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-reminder").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-repeat").assertIsDisplayed()
        composeRule.onNodeWithText("Aufgabe hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-title").performTextInput(" Milch kaufen ")
        composeRule.onNodeWithContentDescription("Aufgabe hinzufügen").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle { assertEquals("Milch kaufen", addedTitle) }
        composeRule.onNodeWithTag("quick-add-composer").assertDoesNotExist()
    }

    @Test
    fun quickAddComposerUsesOpaqueSurfaceAndCollapsesTimingOptions() {
        var showTimingOptions by mutableStateOf(true)
        var surfaceAlpha = 0f
        composeRule.setContent {
            surfaceAlpha = quickAddComposerSurfaceColor(MaterialTheme.colorScheme).alpha
            QuickAddTaskComposer(
                onDismiss = {},
                onAdd = { _, _, _, _ -> true },
                showTimingOptions = showTimingOptions,
            )
        }

        composeRule.onNodeWithTag("quick-add-composer").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-title").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-timing-row").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(1f, surfaceAlpha, 0f) }

        composeRule.runOnIdle { showTimingOptions = false }

        composeRule.onNodeWithTag("quick-add-title").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-timing-row").assertDoesNotExist()
    }

    @Test
    fun phoneTaskListKeepsInternalComposerWhenQuickAddCallbackIsNull() {
        val list = TaskList("phone-list", "/list/", "Einkauf", "#3366FF", 0)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                onBack = {},
                onCreateTask = {},
                onOpenTask = {},
                onComplete = { _, _ -> },
                onDelete = {},
                onUndoDelete = {},
                onQuickAddRequested = null,
            )
        }

        composeRule.onNodeWithTag("add-task-fab").performClick()

        composeRule.onNodeWithTag("quick-add-composer").assertIsDisplayed()
        composeRule.onNodeWithTag("quick-add-title").assertIsFocused()
        composeRule.onNodeWithTag("add-task-fab").assertDoesNotExist()
    }

    @Test
    fun quickAddTimingRowStartsAtCheckboxLeftEdge() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                showQuickAddTimingOptions = true,
            )
        }

        composeRule.onNodeWithContentDescription("Neue Aufgabe").performClick()

        val checkboxLeft = composeRule.onNodeWithTag("quick-add-checkbox")
            .fetchSemanticsNode().boundsInRoot.left
        val timingRowLeft = composeRule.onNodeWithTag("quick-add-timing-row")
            .fetchSemanticsNode().boundsInRoot.left
        assertEquals(checkboxLeft, timingRowLeft, 0f)
    }

    @Test
    fun quickAddMenusContainRequiredOptionsAndCanSetValues() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var addedDue: Due? = null
        var addedReminder: Reminder? = null
        var addedRrule: String? = null
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onQuickAddTask = { _, due, reminder, rrule ->
                    addedDue = due
                    addedReminder = reminder
                    addedRrule = rrule
                    true
                },
                showQuickAddTimingOptions = true,
            )
        }

        composeRule.onNodeWithContentDescription("Neue Aufgabe").performClick()
        composeRule.onNodeWithTag("quick-add-due").performClick()
        composeRule.onNodeWithText("Heute (${LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("EEEE", java.util.Locale.GERMAN))})").assertIsDisplayed()
        composeRule.onNodeWithText("Morgen", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Nächste Woche", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Datum auswählen").assertIsDisplayed()
        composeRule.onNodeWithText("Nächste Woche", substring = true).performClick()
        composeRule.onNodeWithText("Nächste Woche").assertIsDisplayed()

        composeRule.onNodeWithTag("quick-add-reminder").performClick()
        composeRule.onNodeWithText("Später am Tag", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Morgen 9:00").assertIsDisplayed()
        composeRule.onNodeWithText("Nächste Woche 9:00").assertIsDisplayed()
        composeRule.onNodeWithText("Datum und Uhrzeit auswählen").assertIsDisplayed()
        composeRule.onNodeWithText("Morgen 9:00").performClick()

        composeRule.onNodeWithTag("quick-add-repeat").performClick()
        listOf("Täglich", "Wochentage", "Wöchentlich", "Monatlich", "Jährlich", "Benutzerdefiniert").forEach {
            composeRule.onNodeWithText(it).assertIsDisplayed()
        }
        composeRule.onNodeWithText("Täglich").performClick()
        composeRule.onNodeWithTag("quick-add-title").performTextInput("Termin")
        composeRule.onNodeWithContentDescription("Aufgabe hinzufügen").performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals(Due.AllDay(LocalDate.now().plusDays(6)), addedDue)
            assertEquals(
                LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(9, 0))
                    .atZone(ZoneId.systemDefault()).toInstant(),
                (addedReminder as Reminder.Absolute).instant,
            )
            assertEquals("FREQ=DAILY", addedRrule)
        }
    }

    @Test
    fun quickAddDateAndLaterReminderUseSpecifiedOffsets() {
        val today = LocalDate.of(2026, 12, 8)
        assertEquals(LocalDate.of(2026, 12, 14), quickAddNextWeek(today))
        assertEquals(
            LocalDateTime.of(2026, 12, 8, 14, 0),
            laterTodayReminderTime(LocalDateTime.of(2026, 12, 8, 10, 42)),
        )
    }

    @Test
    fun rendersTaskDetailsAndStepCount() {
        val task = Task(uid = "a", listId = "list", title = "Milch kaufen", due = Due.AllDay(LocalDate.of(2026, 12, 8)), priority = 1)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = "Einkauf",
                    list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0),
                    lists = listOf(TaskList("list", "/list/", "Einkauf", "#3366FF", 0)),
                    activeTasks = listOf(task),
                    stepCounts = mapOf("a" to 2),
                    stepCompletedCounts = mapOf("a" to 1),
                    filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }
        composeRule.onNodeWithText("Einkauf").assertIsDisplayed()
        composeRule.onNodeWithText("Milch kaufen").assertIsDisplayed()
        composeRule.onNodeWithText("08.12.2026").assertIsDisplayed()
        composeRule.onNodeWithText("1 von 2").assertIsDisplayed()
    }

    @Test
    fun sortBarShowsSelectedLabelsTogglesOrderAndCanBeCleared() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val earliest = Task(
            uid = "earliest", listId = list.listId, title = "Zebra", priority = 1,
            due = Due.AllDay(LocalDate.of(2026, 12, 9)),
        )
        val latest = Task(
            uid = "latest", listId = list.listId, title = "Apfel", priority = 4,
            due = Due.AllDay(LocalDate.of(2026, 12, 10)),
        )
        val undated = Task(uid = "undated", listId = list.listId, title = "Mitte", priority = 5)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name, list = list, lists = listOf(list),
                    activeTasks = listOf(latest, undated, earliest), filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        fun selectSort(label: String) {
            composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
            composeRule.onNodeWithText("Sortieren").performClick()
            composeRule.onNodeWithText(label).performClick()
        }
        fun assertOrder(expected: List<String>) {
            expected.forEachIndexed { index, uid ->
                composeRule.onNodeWithTag("task-row-$uid-position-$index").assertIsDisplayed()
            }
        }

        composeRule.onNodeWithTag("sort-bar").assertDoesNotExist()
        selectSort("Wichtigkeit")
        composeRule.onNodeWithText("Sortiert nach Wichtigkeit").assertIsDisplayed()
        selectSort("Titel A–Z")
        composeRule.onNodeWithText("Sortiert nach Titel").assertIsDisplayed()
        selectSort("Fälligkeitsdatum")
        composeRule.onNodeWithText("Sortiert nach Fälligkeitsdatum").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Aufsteigend sortieren").assertIsDisplayed()
        assertOrder(listOf("earliest", "latest", "undated"))

        composeRule.onNodeWithContentDescription("Aufsteigend sortieren").performClick()
        composeRule.onNodeWithContentDescription("Absteigend sortieren").assertIsDisplayed()
        assertOrder(listOf("latest", "earliest", "undated"))

        composeRule.onNodeWithContentDescription("Sortierung entfernen").performClick()
        composeRule.onNodeWithTag("sort-bar").assertDoesNotExist()
    }

    @Test
    fun openAndCompletedTasksShowSubtaskProgressIncludingZero() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val open = Task(uid = "open", listId = list.listId, title = "Offene Aufgabe")
        val completed = Task(uid = "done", listId = list.listId, title = "Erledigte Aufgabe", status = TaskStatus.COMPLETED)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name, list = list, lists = listOf(list),
                    activeTasks = listOf(open), completedTasks = listOf(completed),
                    stepCounts = mapOf("open" to 1, "done" to 1),
                    stepCompletedCounts = mapOf("done" to 1), filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithText("0 von 1").assertIsDisplayed()
        composeRule.onNodeWithText("1 von 1").assertIsDisplayed()
    }

    @Test
    fun tappingTaskOpensItsDetail() {
        val task = Task(uid = "a", listId = "list", title = "Test")
        var opened: Task? = null
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = "Aufgaben", lists = listOf(TaskList("list", "/list/", "Liste", "#3366FF", 0)),
                    activeTasks = listOf(task), filter = TaskViewFilter.TASKS,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = { opened = it }, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }
        composeRule.onNodeWithText("Test").assertIsDisplayed()
        composeRule.onNodeWithText("Test").performClick()
        composeRule.runOnIdle { assertEquals(task, opened) }
    }

    @Test
    fun longPressDragStillReordersTasksWithoutDeleting() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val tasks = listOf(
            Task(uid = "first", listId = list.listId, title = "Erste Aufgabe"),
            Task(uid = "second", listId = list.listId, title = "Zweite Aufgabe"),
        )
        var reordered: List<String>? = null
        var deletedCount = 0
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name, list = list, lists = listOf(list),
                    activeTasks = tasks, filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = { deletedCount++ }, onUndoDelete = {},
                onReorderAll = { reordered = it },
            )
        }

        composeRule.onNodeWithTag("task-row-first-position-0").performTouchInput {
            val start = center
            down(start)
            advanceEventTime(600)
            moveTo(Offset(start.x, start.y + height * 1.5f))
            advanceEventTime(200)
            up()
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(0, deletedCount)
            assertEquals(listOf("second", "first"), reordered)
        }
    }

    @Test
    fun deleteSwipeRequiresHalfRowAndDeletesExactlyOnceAfterThreshold() {
        composeRule.mainClock.autoAdvance = false
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "swipe", listId = list.listId, title = "Wisch-Aufgabe")
        var activeTasks by mutableStateOf(listOf(task))
        var deletedCount = 0
        var undoCount = 0
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name, list = list, lists = listOf(list),
                    activeTasks = activeTasks, filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {
                    deletedCount += 1
                    activeTasks = activeTasks.filterNot { it.uid == task.uid }
                },
                onUndoDelete = {
                    undoCount += 1
                    activeTasks = listOf(task)
                },
            )
        }

        composeRule.onNodeWithTag("swipe-task-swipe").performTouchInput {
            swipeLeft(startX = width * 0.75f, endX = width * 0.45f, durationMillis = 3_000)
        }
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithText("Wisch-Aufgabe").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(0, deletedCount)
        }

        composeRule.onNodeWithTag("swipe-task-swipe").performTouchInput {
            swipeLeft(startX = width * 0.75f, endX = width * 0.24f, durationMillis = 3_000)
        }
        composeRule.mainClock.advanceTimeUntil(5_000) { deletedCount == 1 }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle {
            assertEquals(1, deletedCount)
            assertEquals(emptyList<Task>(), activeTasks)
        }
        composeRule.onNodeWithText("Wisch-Aufgabe").assertDoesNotExist()
        composeRule.onNodeWithText("Aufgabe gelöscht").assertIsDisplayed()
        composeRule.onNodeWithText("Rückgängig").performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle {
            assertEquals(1, undoCount)
            assertEquals(listOf(task), activeTasks)
        }
        composeRule.onNodeWithText("Wisch-Aufgabe").assertIsDisplayed()
    }

    @Test
    fun deleteSnackbarDisappearsWhenLeavingTaskListAndDoesNotReturn() {
        composeRule.mainClock.autoAdvance = false
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "swipe", listId = list.listId, title = "Wisch-Aufgabe")
        var activeTasks by mutableStateOf(listOf(task))
        var deletedCount = 0
        var listVisible by mutableStateOf(true)
        composeRule.setContent {
            if (listVisible) {
                TaskListScreen(
                    state = TaskListUiState(
                        title = list.name, list = list, lists = listOf(list),
                        activeTasks = activeTasks, filter = TaskViewFilter.LIST,
                    ),
                    onBack = { listVisible = false }, onCreateTask = {}, onOpenTask = {},
                    onComplete = { _, _ -> },
                    onDelete = {
                        deletedCount += 1
                        activeTasks = activeTasks.filterNot { it.uid == task.uid }
                    },
                    onUndoDelete = { activeTasks = listOf(task) },
                )
            } else {
                androidx.compose.material3.Text("Aufgabendetail")
            }
        }

        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithTag("swipe-task-swipe").performTouchInput {
            swipeLeft(startX = width * 0.75f, endX = width * 0.24f, durationMillis = 3_000)
        }
        composeRule.mainClock.advanceTimeUntil(5_000) { deletedCount == 1 }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.runOnIdle { assertEquals(emptyList<Task>(), activeTasks) }
        composeRule.onNodeWithText("Aufgabe gelöscht").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Zurück").performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Aufgabendetail").assertIsDisplayed()
        composeRule.onNodeWithText("Aufgabe gelöscht").assertDoesNotExist()

        composeRule.runOnIdle { listVisible = true }
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithText("Aufgabe gelöscht").assertDoesNotExist()
    }

    @Test
    fun completedTasksHaveDeleteSwipeButReadOnlyTasksDoNot() {
        val readOnly = TaskList("readonly", "/readonly/", "Geteilt", "#3366FF", 0, readOnly = true)
        val readOnlyTask = Task(uid = "readonly-task", listId = readOnly.listId, title = "Nur lesen")
        val completedTask = Task(uid = "completed-task", listId = "editable", title = "Erledigt", status = TaskStatus.COMPLETED)
        val editable = TaskList("editable", "/editable/", "Einkauf", "#3366FF", 1)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = "Aufgaben", lists = listOf(readOnly, editable),
                    activeTasks = listOf(readOnlyTask), completedTasks = listOf(completedTask),
                    filter = TaskViewFilter.TASKS,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithTag("swipe-task-readonly-task").assertDoesNotExist()
        composeRule.onNodeWithTag("swipe-task-completed-task").assertExists()
        composeRule.onNodeWithTag("task-row-readonly-task-position-0").assertIsDisplayed()
        composeRule.onNodeWithTag("task-row-completed-task-position-0").assertIsDisplayed()
    }

    @Test
    fun showsMyDayEmptyState() {
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = "Mein Tag", filter = TaskViewFilter.MY_DAY),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }
        composeRule.onNodeWithText("Für heute ist noch nichts geplant").assertIsDisplayed()
    }


    @Test
    fun myDayViewShowsTask() {
        val task = Task(uid = "a", listId = "list", title = "Milch kaufen")
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = "Mein Tag", lists = listOf(TaskList("list", "/list/", "Einkauf", "#3366FF", 0)),
                    activeTasks = listOf(task), myDayTaskUids = setOf(task.uid), filter = TaskViewFilter.MY_DAY,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }
        composeRule.onNodeWithText("Milch kaufen").assertIsDisplayed()
    }

    @Test
    fun listHeaderMenuRenamesListAndExposesRequiredActions() {
        var currentList by mutableStateOf(TaskList("list", "/list/", "Einkauf", "#3366FF", 0, shared = true))
        var listDeleted = false
        var listPrinted = false
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = currentList.name, list = currentList, lists = listOf(currentList), isOwner = true, filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onRenameList = { currentList = currentList.copy(name = it) },
                onDeleteList = { listDeleted = true },
                onPrintList = { listPrinted = true },
            )
        }

        composeRule.onNodeWithTag("list-header-title").assertTextEquals("Einkauf")
        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Umbenennen").assertIsDisplayed()
        composeRule.onNodeWithText("Farbe ändern").assertIsDisplayed()
        composeRule.onNodeWithText("Teilen").assertIsDisplayed()
        composeRule.onNodeWithText("Liste drucken").assertIsDisplayed()
        composeRule.onNodeWithText("Löschen").assertIsDisplayed()
        composeRule.onAllNodesWithText("Sortieren").assertCountEquals(1)
        composeRule.onAllNodesWithText("Umbenennen").assertCountEquals(1)
        composeRule.onAllNodesWithText("Farbe ändern").assertCountEquals(1)
        composeRule.onAllNodesWithText("Teilen").assertCountEquals(1)
        composeRule.onAllNodesWithText("Liste drucken").assertCountEquals(1)
        composeRule.onAllNodesWithText("Löschen").assertCountEquals(1)
        composeRule.onNodeWithText("Liste duplizieren").assertDoesNotExist()

        composeRule.onNodeWithText("Sortieren").performClick()
        composeRule.onNodeWithText("Manuell").assertIsDisplayed()
        composeRule.onNodeWithText("Fälligkeitsdatum").assertIsDisplayed()
        composeRule.onNodeWithText("Wichtigkeit").assertIsDisplayed()
        composeRule.onNodeWithText("Titel A–Z").assertExists()
        composeRule.onNodeWithText("Fälligkeitsdatum").performClick()

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Liste drucken").performClick()
        composeRule.runOnIdle { assertEquals(true, listPrinted) }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Umbenennen").performClick()
        composeRule.onNodeWithTag("list-header-name-field").performTextClearance()
        composeRule.onNodeWithTag("list-header-name-field").performTextInput("Vorräte")
        composeRule.onNodeWithText("Speichern").performClick()

        composeRule.onNodeWithTag("list-header-title").assertTextEquals("Vorräte")
        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Löschen").performClick()
        composeRule.onNodeWithText("Liste löschen?").assertIsDisplayed()
        composeRule.onNodeWithText("Löschen").performClick()
        composeRule.runOnIdle { assertEquals(true, listDeleted) }
    }

    @Test
    fun listHeaderColorActionUpdatesListColor() {
        var currentList by mutableStateOf(TaskList("list", "/list/", "Einkauf", "#3366FF", 0))
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = currentList.name, list = currentList, lists = listOf(currentList), filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onSetColor = { currentList = currentList.copy(color = it) },
            )
        }

        composeRule.onNodeWithContentDescription("Listenmitglieder").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Farbe ändern").performClick()
        composeRule.onNodeWithTag("list-color-#E91E63").performClick()

        composeRule.runOnIdle { assertEquals("#E91E63", currentList.color) }
    }

    @Test
    fun unsharedOwnerCanOpenMembersFromHeaderMenu() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Teilen").performClick()
        composeRule.onNodeWithText("Noch nicht geteilt").assertIsDisplayed()
        composeRule.onNodeWithText("Weitere einladen").assertIsDisplayed()
    }

    @Test
    fun shareeMembersSheetExplainsThatNextcloudHidesOtherMembers() {
        val list = TaskList("shared", "/shared/", "Geteilte Liste", "#3366FF", 0, shared = true, memberCount = 2)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name,
                    list = list,
                    lists = listOf(list),
                    isOwner = false,
                    filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Listenmitglieder").performClick()
        composeRule.onNodeWithText("Du bist Mitglied dieser Liste.").assertIsDisplayed()
        composeRule.onNodeWithText("Nextcloud zeigt die vollständige Mitgliederliste nur dem Eigentümer.").assertIsDisplayed()
        composeRule.onNodeWithText("Noch nicht geteilt").assertDoesNotExist()
    }

    @Test
    fun writableSharedListForShareeKeepsOtherMenuActionsButHidesDelete() {
        val list = TaskList("shared", "/shared/", "Geteilte Liste", "#3366FF", 0, shared = true)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name,
                    list = list,
                    lists = listOf(list),
                    isOwner = false,
                    filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("Sortieren").assertIsDisplayed()
        composeRule.onNodeWithText("Umbenennen").assertIsDisplayed()
        composeRule.onNodeWithText("Farbe ändern").assertIsDisplayed()
        composeRule.onNodeWithText("Teilen").assertIsDisplayed()
        composeRule.onNodeWithText("Liste drucken").assertIsDisplayed()
        composeRule.onNodeWithText("Löschen").assertDoesNotExist()
    }

    @Test
    fun listHeaderShowsMemberCountFromList() {
        val list = TaskList("shared", "/shared/", "Geteilte Liste", "#3366FF", 0, shared = true, memberCount = 3)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(
                    title = list.name,
                    list = list,
                    lists = listOf(list),
                    filter = TaskViewFilter.LIST,
                ),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Listenmitglieder").assertIsDisplayed()
        composeRule.onNodeWithText("3").assertIsDisplayed()
    }

    @Test
    fun readOnlyListHeaderHidesAllListChangeOptions() {
        val list = TaskList("list", "/list/", "Geteilte Liste", "#3366FF", 0, readOnly = true, shared = true)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), isOwner = false, filter = TaskViewFilter.LIST),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Listenmitglieder").assertIsDisplayed()
        composeRule.onNodeWithText("Sortieren").assertDoesNotExist()
        composeRule.onNodeWithText("Liste duplizieren").assertDoesNotExist()
        composeRule.onNodeWithText("Liste drucken").assertDoesNotExist()
        composeRule.onNodeWithText("Umbenennen").assertDoesNotExist()
        composeRule.onNodeWithText("Farbe ändern").assertDoesNotExist()
        composeRule.onNodeWithText("Teilen").assertDoesNotExist()
        composeRule.onNodeWithText("Löschen").assertDoesNotExist()
    }

    @Test
    fun taskDetailLoadsExistingTitleAfterPlaceholderState() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var state by mutableStateOf(
            TaskDetailUiState(task = Task(uid = "task", listId = list.listId, title = ""), lists = listOf(list)),
        )
        composeRule.setContent {
            TaskDetailScreen(
                state = state,
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
            )
        }

        composeRule.onNodeWithTag("task-detail-title").assertIsDisplayed()
        composeRule.onNodeWithText("Aufgabe").assertIsDisplayed()

        composeRule.runOnIdle {
            val loadedTask = Task(uid = "task", listId = list.listId, title = "Milch kaufen")
            state = state.copy(task = loadedTask, original = loadedTask)
        }

        composeRule.onNodeWithTag("task-detail-title").assertTextEquals("Milch kaufen")
        composeRule.onNodeWithText("Aufgabe").assertDoesNotExist()
    }

    @Test
    fun newTaskKeepsEmptyTitleWatermark() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val newTask = Task(uid = "new-task", listId = list.listId, title = "")
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = newTask, lists = listOf(list)),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
            )
        }

        composeRule.onNodeWithTag("task-detail-title").assertIsDisplayed()
        composeRule.onNodeWithText("Aufgabe").assertIsDisplayed()
    }

    @Test
    fun attachmentsAreShownForSavedTasksAndUploadIsHiddenForNewOrReadOnlyTasks() {
        val writable = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val attachment = Attachment("https://cloud.example/file.pdf", "Einkaufsliste.pdf", "application/pdf", 2_048)
        val task = Task(uid = "task", listId = writable.listId, title = "Plan", attachments = listOf(attachment))
        var removed: Attachment? = null
        var opened: Attachment? = null
        var state by mutableStateOf(TaskDetailUiState(task = task, original = task, lists = listOf(writable)))
        composeRule.setContent {
            TaskDetailScreen(
                state = state,
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
                onRemoveAttachment = { removed = it },
                onOpenAttachment = { opened = it },
            )
        }

        composeRule.onNodeWithTag("task-add-file").assertIsDisplayed()
        composeRule.onNodeWithTag("task-detail-list").performScrollToIndex(9)
        composeRule.onNodeWithText("Einkaufsliste.pdf").assertIsDisplayed()
        composeRule.onNodeWithText("2 kB").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Einkaufsliste.pdf öffnen").performClick()
        composeRule.runOnIdle { assertEquals(attachment, opened) }
        composeRule.onNodeWithContentDescription("Einkaufsliste.pdf entfernen").performClick()
        composeRule.runOnIdle { assertEquals(attachment, removed) }

        composeRule.runOnIdle { state = TaskDetailUiState(task = task.copy(attachments = emptyList()), lists = listOf(writable)) }
        composeRule.onNodeWithTag("task-add-file").assertDoesNotExist()

        val readOnly = writable.copy(readOnly = true)
        composeRule.runOnIdle { state = TaskDetailUiState(task = task, original = task, lists = listOf(readOnly)) }
        composeRule.onNodeWithTag("task-add-file").assertDoesNotExist()
        composeRule.onNodeWithTag("task-detail-list").performScrollToIndex(8)
        composeRule.onNodeWithText("Einkaufsliste.pdf").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Einkaufsliste.pdf entfernen").assertDoesNotExist()
    }

    @Test
    fun taskDetailUsesListHeaderAndInlineStepEditorAndPromoteMenu() {
        val list = TaskList("list", "/list/", "Einkauf", "#00BCD4", 0)
        val task = Task(uid = "parent", listId = list.listId, title = "Milch kaufen")
        val step = Task(uid = "step", listId = list.listId, title = "Hafermilch", parentTaskId = task.uid)
        var promoted: Task? = null
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list), children = listOf(step)),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
                onPromoteStep = { promoted = it },
            )
        }

        composeRule.onNodeWithText("Einkauf").assertIsDisplayed()
        composeRule.onNodeWithTag("task-detail-title").assertIsDisplayed()
        composeRule.onNodeWithText("Speichern").assertDoesNotExist()
        composeRule.onNodeWithText("Priorität").assertDoesNotExist()
        composeRule.onNodeWithText("Schritt hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Schrittoptionen").performClick()
        composeRule.onNodeWithText("Zur Aufgabe höherstufen").performClick()
        composeRule.runOnIdle { assertEquals(step, promoted) }
        composeRule.onNodeWithText("Schritt hinzufügen").performClick()
        composeRule.onNodeWithTag("add-step-action").assertDoesNotExist()
        composeRule.onNodeWithTag("step-title-input").assertIsDisplayed()
        composeRule.onNodeWithText("Nächster Schritt").assertIsDisplayed()
    }

    @Test
    fun stepInputStaysOpenAfterAddingAndShowsNextStepHint() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "parent", listId = list.listId, title = "Milch kaufen")
        var children by mutableStateOf(emptyList<Task>())
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list), children = children),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {},
                onAddStep = { title -> children = children + Task(uid = "step", listId = list.listId, title = title, parentTaskId = task.uid) },
                onToggleStep = {}, onDeleteStep = {},
            )
        }

        composeRule.onNodeWithTag("add-step-action").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("add-step-action").assertDoesNotExist()
        composeRule.onNodeWithText("Schritt hinzufügen").assertIsDisplayed()
        composeRule.onNodeWithTag("step-title-input").assertIsFocused().performTextInput("Brot kaufen")
        composeRule.onNodeWithContentDescription("Schritt hinzufügen").performClick()

        composeRule.onNodeWithText("Brot kaufen").assertIsDisplayed()
        composeRule.onNodeWithTag("step-title-input").assertIsFocused()
        composeRule.onNodeWithText("Nächster Schritt").assertIsDisplayed()
        composeRule.onNodeWithTag("add-step-action").assertDoesNotExist()
    }

    @Test
    fun emptyStepInputClosesWhenFocusMovesToTaskTitle() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "parent", listId = list.listId, title = "Milch kaufen")
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list)),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
            )
        }

        composeRule.onNodeWithTag("add-step-action").performClick()
        composeRule.onNodeWithTag("step-title-input").assertIsFocused()
        composeRule.onNodeWithTag("task-detail-title").performClick()

        composeRule.onNodeWithTag("step-title-input").assertDoesNotExist()
        composeRule.onNodeWithTag("add-step-action").assertIsDisplayed()
    }

    @Test
    fun taskDetailNoteStartsInEditModeWhenEmptyAndExistingNoteIsReadOnlyFirst() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "task", listId = list.listId, title = "Milch kaufen")
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list)),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
            )
        }
        composeRule.onNodeWithTag("task-detail-list").performScrollToIndex(9)
        composeRule.onNodeWithTag("task-add-note").performClick()
        composeRule.onNodeWithTag("task-note-editor").assertIsDisplayed()
        composeRule.onNodeWithText("Notiz hinzufügen").assertIsDisplayed()
    }

    @Test
    fun existingTaskNoteOpensReadOnlyAndEntersEditModeOnTap() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "task", listId = list.listId, title = "Milch kaufen", notes = "Hafermilch kaufen")
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list)),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
            )
        }
        composeRule.onNodeWithTag("task-detail-list").performScrollToIndex(9)
        composeRule.onNodeWithTag("task-note-preview").performClick()
        composeRule.onNodeWithTag("task-note-read-only").assertIsDisplayed()
        composeRule.onNodeWithTag("task-note-read-only").performClick()
        composeRule.onNodeWithTag("task-note-editor").assertIsDisplayed()
    }

    @Test
    fun taskDetailAssignmentPickerCanBeOpened() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val task = Task(uid = "task", listId = list.listId, title = "Milch kaufen")
        var selected: Principal? = null
        composeRule.setContent {
            TaskDetailScreen(
                state = TaskDetailUiState(task = task, original = task, lists = listOf(list), principalResults = listOf(Principal("/principals/users/nelly/", "Nelly"))),
                onBack = {}, onEdit = {}, onSave = {}, onDelete = {}, onAddStep = {}, onToggleStep = {}, onDeleteStep = {},
                onAssign = { selected = it },
            )
        }
        composeRule.onNodeWithTag("task-assign").performClick()
        composeRule.onNodeWithTag("assignee-search").assertIsDisplayed()
        composeRule.onNodeWithText("Nelly").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals("Nelly", selected?.displayName) }
    }

    @Test
    fun localListTransferMenuActionIsVisibleOnlyForWritableListInLocalMode() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var localMode by mutableStateOf(false)
        var readOnly by mutableStateOf(false)
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list.copy(readOnly = readOnly), lists = listOf(list), filter = TaskViewFilter.LIST),
                localMode = localMode,
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("In anderes Profil verschieben").assertDoesNotExist()
        composeRule.runOnIdle { localMode = true }
        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("In anderes Profil verschieben").assertIsDisplayed()
        composeRule.onNodeWithText("In anderes Profil verschieben").assertExists()
        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.runOnIdle { readOnly = true }
        composeRule.onNodeWithContentDescription("Weitere Optionen").assertDoesNotExist()
    }

    @Test
    fun transferDialogShowsTargetSelectorAndDefaultOnDeleteSwitch() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val credentials = AccountCredentials("https://cloud.example", "alice", "secret", "Alice")
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                localMode = true,
                transferTargets = listOf(StoredAccount(credentials.accountId, credentials)),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("In anderes Profil verschieben").performClick()
        composeRule.onNodeWithTag("list-transfer-title").assertIsDisplayed()
        composeRule.onNodeWithTag("list-transfer-target-selector").assertIsDisplayed()
        composeRule.onNodeWithTag("list-transfer-delete-source").assertIsOn()
        composeRule.onNodeWithTag("list-transfer-target-selector").performClick()
        composeRule.onAllNodesWithText("Alice").assertCountEquals(2)
    }

    @Test
    fun duplicateTransferOpensRenameDialogAndResubmitsEditedTitle() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        val credentials = AccountCredentials("https://cloud.example", "alice", "secret", "Alice")
        var calls = 0
        var submittedTitle: String? = null
        var completed = false
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                localMode = true,
                transferTargets = listOf(StoredAccount(credentials.accountId, credentials)),
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onTransferList = { _, _, title, _ ->
                    calls++
                    submittedTitle = title
                    if (calls == 1) TransferResult.DuplicateListTitle(title) else TransferResult.Success("target-list")
                },
                onTransferComplete = { completed = it },
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("In anderes Profil verschieben").performClick()
        composeRule.onNodeWithText("Verschieben").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Im Zielprofil gibt es bereits eine Liste mit diesem Namen. Bitte wähle einen anderen Namen.").assertIsDisplayed()
        composeRule.onNodeWithTag("list-transfer-rename-field").performTextClearance()
        composeRule.onNodeWithTag("list-transfer-rename-field").performTextInput("Einkauf neu")
        composeRule.onNodeWithText("Erneut übertragen").performClick()
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertEquals(2, calls)
            assertEquals("Einkauf neu", submittedTitle)
            assertTrue(completed)
        }
    }

    @Test
    fun transferCancelAndMissingTargetDoNotStartTransfer() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var calls = 0
        composeRule.setContent {
            TaskListScreen(
                state = TaskListUiState(title = list.name, list = list, lists = listOf(list), filter = TaskViewFilter.LIST),
                localMode = true,
                onBack = {}, onCreateTask = {}, onOpenTask = {}, onComplete = { _, _ -> },
                onDelete = {}, onUndoDelete = {},
                onTransferList = { _, _, _, _ -> calls++; TransferResult.Success("unexpected") },
            )
        }

        composeRule.onNodeWithContentDescription("Weitere Optionen").performClick()
        composeRule.onNodeWithText("In anderes Profil verschieben").performClick()
        composeRule.onNodeWithText("Kein Nextcloud-Profil vorhanden. Füge zuerst ein Nextcloud-Profil hinzu.").assertIsDisplayed()
        composeRule.onNodeWithText("Verschieben").assertIsNotEnabled()
        composeRule.onNodeWithText("Abbrechen").performClick()
        composeRule.runOnIdle { assertEquals(0, calls) }
    }
}
