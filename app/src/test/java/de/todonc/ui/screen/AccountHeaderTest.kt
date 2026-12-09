package de.todonc.ui.screen

import org.junit.Assert.assertEquals
import org.junit.Test

class AccountHeaderTest {
    @Test
    fun initialsUseFirstAndLastPartsOfFullName() {
        assertEquals("AE", accountInitials("Alex Example"))
        assertEquals("AE", accountInitials("  Alex van Example  "))
        assertEquals("AL", accountInitials("alex"))
    }
}
