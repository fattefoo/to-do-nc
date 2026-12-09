package de.todonc.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import de.todonc.data.settings.AppLanguage

class AppStringsTest {
    @Test
    fun englishTranslatesStaticAndPluralLabels() {
        assertEquals("Tasks", AppStrings.translate("Aufgaben", AppLanguage.ENGLISH))
        assertEquals("Completed (3)", AppStrings.translate("Erledigt (3)", AppLanguage.ENGLISH))
        assertEquals("Delete 2 task(s)?", AppStrings.translate("2 Aufgabe(n) löschen?", AppLanguage.ENGLISH))
        assertEquals("Today (Montag)", AppStrings.translate("Heute (Montag)", AppLanguage.ENGLISH))
        assertEquals("Owner: Alex", AppStrings.translate("Eigentümer: Alex", AppLanguage.ENGLISH))
    }

    @Test
    fun germanLeavesSourceUnchanged() {
        assertEquals("Aufgaben", AppStrings.translate("Aufgaben", AppLanguage.GERMAN))
        assertEquals("Unbekannter Freitext", AppStrings.translate("Unbekannter Freitext", AppLanguage.ENGLISH))
    }

    @Test
    fun translatesPortugueseFrenchAndSpanishLabelsAndPatterns() {
        assertEquals("Tarefas", AppStrings.translate("Aufgaben", AppLanguage.PORTUGUESE))
        assertEquals("Eliminar 2 tarefa(s)?", AppStrings.translate("2 Aufgabe(n) löschen?", AppLanguage.PORTUGUESE))
        assertEquals("Tâches", AppStrings.translate("Aufgaben", AppLanguage.FRENCH))
        assertEquals("Supprimer 2 tâche(s) ?", AppStrings.translate("2 Aufgabe(n) löschen?", AppLanguage.FRENCH))
        assertEquals("Tareas", AppStrings.translate("Aufgaben", AppLanguage.SPANISH))
        assertEquals("¿Eliminar 2 tarea(s)?", AppStrings.translate("2 Aufgabe(n) löschen?", AppLanguage.SPANISH))
    }
}
