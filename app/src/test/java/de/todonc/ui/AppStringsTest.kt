package de.todonc.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AppStringsTest {
    @Test
    fun englishTranslatesStaticAndPluralLabels() {
        assertEquals("Tasks", AppStrings.translate("Aufgaben", english = true))
        assertEquals("Completed (3)", AppStrings.translate("Erledigt (3)", english = true))
        assertEquals("Delete 2 task(s)?", AppStrings.translate("2 Aufgabe(n) löschen?", english = true))
        assertEquals("Today (Montag)", AppStrings.translate("Heute (Montag)", english = true))
        assertEquals("Owner: Alex", AppStrings.translate("Eigentümer: Alex", english = true))
    }

    @Test
    fun germanLeavesSourceUnchanged() {
        assertEquals("Aufgaben", AppStrings.translate("Aufgaben", english = false))
        assertEquals("Unbekannter Freitext", AppStrings.translate("Unbekannter Freitext", english = true))
    }
}
