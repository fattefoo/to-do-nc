package de.todonc.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskListOwnershipTest {
    private val shared = TaskList(
        listId = "shared",
        href = "/calendar/shared/",
        name = "Shared",
        color = "#3366FF",
        order = 0,
        shared = true,
        ownerPrincipal = "https://cloud.example/remote.php/dav/principals/users/Alice%40Example/?from=sync#principal",
    )

    @Test
    fun ownerMatchesLastPathSegmentIgnoringCaseAndUrlEncoding() {
        assertTrue(shared.isOwnedBy("alice@example"))
        assertTrue(shared.isOwnedBy("https://other.example/users/alice%40example/"))
    }

    @Test
    fun differentOwnerIsAViewOnlySharee() {
        assertFalse(shared.isOwnedBy("bob"))
    }

    @Test
    fun nullOwnerMeansLocalOrLegacyAndIsOwned() {
        assertTrue(shared.copy(ownerPrincipal = null).isOwnedBy("any-account"))
    }

    @Test
    fun nonNullOwnerCannotMatchMissingLogin() {
        assertFalse(shared.isOwnedBy(null))
        assertFalse(shared.isOwnedBy("  "))
    }
}
