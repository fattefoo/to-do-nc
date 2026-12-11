package de.todonc.ui.screen

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import de.todonc.domain.model.TaskList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(org.robolectric.RobolectricTestRunner::class)
class MainScreenTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun overviewSmartViewRowsOpenAllFourDestinations() {
        val openedViews = mutableListOf<TaskViewFilter>()
        composeRule.setContent {
            MainScreen(
                lists = emptyList(),
                accountName = "Testkonto",
                onSync = {},
                onOpenSmartView = { openedViews.add(it) },
            )
        }

        val destinations = listOf(
            TaskViewFilter.MY_DAY,
            TaskViewFilter.TASKS,
            TaskViewFilter.PLANNED,
            TaskViewFilter.IMPORTANT,
        )
        destinations.forEach { filter ->
            composeRule.onNodeWithTag("smart-view-${filter.name}").performClick()
        }

        assertEquals(destinations, openedViews)
        composeRule.onNodeWithText("Listen").assertExists()
        composeRule.onNodeWithText("Mein Tag").assertExists()
        composeRule.onNodeWithText("Neue Liste").assertExists()
    }

    @Test
    fun accountHeaderOpensAnimatedInlineMenuAndHeaderClosesIt() {
        var settingsOpened = false
        composeRule.setContent {
            MainScreen(
                lists = emptyList(),
                accountName = "Alex Example",
                accountUrl = "cloud.example.com",
                onSync = {},
                onOpenSettings = { settingsOpened = true },
            )
        }

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Alex Example").assertCountEquals(1)
        composeRule.onNodeWithTag("account-header").assertExists()
        composeRule.onNodeWithContentDescription("Suche öffnen").assertDoesNotExist()
        composeRule.onNodeWithText("Konto hinzufügen").assertExists()
        composeRule.onNodeWithText("Konten verwalten").assertExists()
        val headerBounds = composeRule.onNodeWithTag("account-header").fetchSemanticsNode().boundsInRoot
        val overlayBounds = composeRule.onNodeWithTag("account-menu-overlay").fetchSemanticsNode().boundsInRoot
        assertTrue("Menu must begin at the profile header bottom", kotlin.math.abs(overlayBounds.top - headerBounds.bottom) <= 1f)
        assertTrue("Menu width must match the measured profile header", kotlin.math.abs(overlayBounds.width - headerBounds.width) <= 1f)
        composeRule.onNodeWithTag("account-menu-settings").performClick()
        assert(settingsOpened)
        composeRule.onNodeWithText("Konto hinzufügen").assertDoesNotExist()
    }

    @Test
    fun accountMenuRowsMatchSmartViewPositionAndPitch() {
        composeRule.setContent {
            MainScreen(lists = emptyList(), accountName = "Alex Example", onSync = {})
        }

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.waitForIdle()

        val menuRows = listOf("account-menu-add", "account-menu-manage", "account-menu-settings")
            .map { composeRule.onNodeWithTag(it).fetchSemanticsNode().boundsInRoot }
        val overviewRows = listOf("MY_DAY", "TASKS", "PLANNED")
            .map { composeRule.onNodeWithTag("smart-view-$it").fetchSemanticsNode().boundsInRoot }
        val density = composeRule.density.density
        val expectedHeightPx = with(composeRule.density) { 48.dp.toPx() }

        assertEquals("First account row starts with Mein Tag", overviewRows[0].top, menuRows[0].top, 1f)
        menuRows.forEach { assertEquals("Account row has 48 dp height", expectedHeightPx, it.height, 1f) }
        overviewRows.forEach { assertEquals("Smart-view row has 48 dp height", expectedHeightPx, it.height, 1f) }
        assertEquals("Account menu pitch is 48 dp", 48f, (menuRows[1].top - menuRows[0].top) / density, 0.1f)
        assertEquals("Account menu pitch remains 48 dp", 48f, (menuRows[2].top - menuRows[1].top) / density, 0.1f)
        assertEquals("Mein Tag to Aufgaben pitch is 48 dp", 48f, (overviewRows[1].top - overviewRows[0].top) / density, 0.1f)
        assertEquals("Aufgaben to Geplant pitch is 48 dp", 48f, (overviewRows[2].top - overviewRows[1].top) / density, 0.1f)
    }

    @Test
    fun accountMenuCloseGlyphClosesInlineOverlay() {
        composeRule.setContent {
            MainScreen(lists = emptyList(), accountName = "Alex Example", onSync = {})
        }

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").assertExists()
        composeRule.onNodeWithTag("account-menu-close").performClick()
        composeRule.onNodeWithContentDescription("Suche öffnen").assertExists()
        composeRule.onNodeWithText("Konto hinzufügen").assertDoesNotExist()
    }

    @Test
    fun tappingAccountHeaderClosesOpenMenu() {
        composeRule.setContent {
            MainScreen(lists = emptyList(), accountName = "Alex Example", onSync = {})
        }

        composeRule.onNodeWithContentDescription("Kontomenü öffnen").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").assertExists()
        composeRule.onNodeWithTag("account-header-toggle").performClick()
        composeRule.onNodeWithText("Konto hinzufügen").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Suche öffnen").assertExists()
    }

    @Test
    fun overviewHidesReadOnlyListsAndShowsOpenTaskCountAndSharing() {
        val lists = listOf(
            TaskList("parent", "/parent/", "Family", "#3366FF", 0),
            TaskList("child", "/child/", "Nur Lesen", "#33AA66", 0, parentListId = "parent", readOnly = true, shared = true),
            TaskList("shared", "/shared/", "Geteilt", "#33AA66", 1, shared = true, memberCount = 4),
        )
        var opened: TaskList? = null
        composeRule.setContent {
            MainScreen(
                lists = lists,
                openTaskCounts = mapOf("parent" to 2, "shared" to 0),
                accountName = "Testkonto",
                onSync = {},
                onOpenList = { opened = it },
            )
        }
        composeRule.onNodeWithTag("list-tree").performScrollToNode(hasText("Family"))
        composeRule.onAllNodesWithText("Family").assertCountEquals(1)
        composeRule.onNodeWithTag("list-tree").performScrollToNode(hasText("Geteilt"))
        composeRule.onNodeWithText("Nur Lesen").assertDoesNotExist()
        composeRule.onNodeWithText("2").assertExists()
        composeRule.onNodeWithContentDescription("Geteilt").assertExists()
        composeRule.onNodeWithText("4").assertDoesNotExist()
        composeRule.onAllNodesWithContentDescription("Aktionen für Family").assertCountEquals(0)
        composeRule.onNodeWithText("Geteilt").performClick()
        assertEquals("shared", opened?.listId)
    }

    @Test
    fun unsharedListDoesNotShowSharingIcon() {
        val list = TaskList("private", "/private/", "Privat", "#3366FF", 0, memberCount = 1)
        composeRule.setContent {
            MainScreen(lists = listOf(list), accountName = "Testkonto", onSync = {})
        }

        composeRule.onNodeWithTag("list-tree").performScrollToNode(hasText("Privat"))
        composeRule.onNodeWithText("Privat").assertExists()
        composeRule.onAllNodesWithContentDescription("Geteilt").assertCountEquals(0)
    }

    @Test
    fun trashEntryIsAlwaysVisibleAboveSyncStatusAndOpensTrash() {
        var opened = false
        composeRule.setContent {
            MainScreen(
                lists = emptyList(),
                accountName = "Testkonto",
                onSync = {},
                trashCount = 3,
                onOpenTrash = { opened = true },
            )
        }

        composeRule.onNodeWithTag("trash-entry").assertExists()
        composeRule.onNodeWithText("Papierkorb").assertExists()
        composeRule.onNodeWithText("3").assertExists()
        composeRule.onNodeWithTag("trash-entry").performClick()
        assert(opened)
    }

    @Test
    fun showsPersistentSyncErrorAndLastSuccessfulSyncWhileRunning() {
        composeRule.setContent {
            MainScreen(
                state = MainUiState(
                    isSyncing = true,
                    lastSyncAt = Instant.parse("2026-12-07T10:00:00Z"),
                    lastError = "Anmeldung prüfen",
                ),
                lists = emptyList(),
                accountName = "Testkonto",
                onSync = {},
            )
        }

        composeRule.onNodeWithText("Synchronisierung läuft …").assertExists()
        composeRule.onNodeWithText("Anmeldung prüfen").assertExists()
        composeRule.onNodeWithText("Zuletzt synchronisiert:", substring = true).assertExists()
    }

    @Test
    fun createDialogUsesSelectedPaletteColorAndAlwaysCreatesTopLevelList() {
        val lists = mutableStateListOf<TaskList>()
        var created: Triple<String, String, String?>? = null
        composeRule.setContent {
            MainScreen(
                lists = lists,
                accountName = "Testkonto",
                onSync = {},
                onCreateList = { name, color, parent ->
                    created = Triple(name, color, parent)
                    lists += TaskList("created", "/created/", name, color, 0, parentListId = parent)
                },
            )
        }

        composeRule.onAllNodesWithText("Neue Liste")[0].performClick()
        composeRule.onAllNodesWithText("Elternliste", substring = true).assertCountEquals(0)
        composeRule.onNodeWithTag("list-name-field").performTextInput("Einkauf")
        composeRule.onNodeWithTag("list-color-#E91E63").performClick()
        composeRule.onNodeWithContentDescription("Farbe #E91E63").assertExists()
        composeRule.onNodeWithText("Anlegen").performClick()

        composeRule.onNodeWithTag("list-tree").performScrollToNode(hasText("Einkauf"))
        composeRule.onAllNodesWithText("Einkauf").assertCountEquals(1)
        assertEquals(Triple("Einkauf", "#E91E63", null), created)
        assertEquals(null, lists.single().parentListId)
    }

    @Test
    fun colorDialogUsesSamePalettePicker() {
        val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
        var selectedColor: String? = null
        composeRule.setContent {
            ListManagementDialog(
                dialog = ListDialog.Color(list),
                lists = listOf(list),
                onDismiss = {},
                onCreate = { _, _, _ -> },
                onRename = { _, _ -> },
                onColor = { _, color -> selectedColor = color },
                onMove = { _, _ -> },
                onDelete = {},
            )
        }

        composeRule.onNodeWithTag("list-color-#4CAF50").performClick()
        composeRule.onNodeWithText("Speichern").performClick()
        assertEquals("#4CAF50", selectedColor)
    }

    @Test
    fun moveDialogStillOffersParentListSelection() {
        val parent = TaskList("parent", "/parent/", "Elternliste", "#3366FF", 0)
        val child = TaskList("child", "/child/", "Unterliste", "#E91E63", 1, parentListId = "parent")
        composeRule.setContent {
            ListManagementDialog(
                dialog = ListDialog.Move(child),
                lists = listOf(parent, child),
                onDismiss = {},
                onCreate = { _, _, _ -> },
                onRename = { _, _ -> },
                onColor = { _, _ -> },
                onMove = { _, _ -> },
                onDelete = {},
            )
        }

        composeRule.onNodeWithText("Elternliste: Elternliste ▾").assertExists().performClick()
        composeRule.onNodeWithText("Keine (oberste Ebene)").assertExists()
        composeRule.onNodeWithText("Elternliste").assertExists()
    }

}
