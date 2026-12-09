package de.todonc.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import de.todonc.data.local.entity.TaskListEntity
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TaskSearchTest {
    @Test
    fun searchesTitlesAndNotesAndPlacesActiveTasksBeforeCompleted() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, ToDoNCDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            database.taskListDao().insert(TaskListEntity("groceries", "/groceries/", "Einkauf", "#3366FF", 0, null, null, null, false, false, null, null, null))
            database.taskDao().insert(Task("active", "groceries", "Milch kaufen").toEntity())
            database.taskDao().insert(Task("notes", "groceries", "Sonstiges", notes = "Hafermilch").toEntity())
            database.taskDao().insert(Task("done", "groceries", "Milch gekauft", status = TaskStatus.COMPLETED).toEntity())

            val results = database.taskDao().search("Milch").first()

            assertEquals(listOf("active", "notes", "done"), results.map { it.task.uid })
            assertEquals(listOf("Einkauf", "Einkauf", "Einkauf"), results.map { it.listName })
        } finally {
            database.close()
        }
    }
}
