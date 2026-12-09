package de.todonc.ui.screen

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.todonc.AppContainer
import de.todonc.data.attachment.AttachmentApi
import de.todonc.data.attachment.AttachmentTooLargeException
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.local.toEntity
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskList
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@kotlinx.coroutines.ExperimentalCoroutinesApi
class TaskDetailAttachmentViewModelTest {
    @After fun resetMainDispatcher() = Dispatchers.resetMain()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun uploadErrorsAreShownAndRemovingAttachmentIsPersistedAsDirtyField() = runBlocking {
        val scheduler = TestCoroutineScheduler()
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val container = AppContainer(context, "attachment-vm-${UUID.randomUUID()}.db", InMemoryCredentialStore())
        try {
            val list = TaskList("list", "/list/", "Einkauf", "#3366FF", 0)
            val attachment = Attachment("https://cloud.example/file", "datei.pdf", "application/pdf", 42)
            val task = Task(uid = "task", listId = list.listId, title = "Plan", attachments = listOf(attachment))
            container.database.taskListDao().insert(list.toEntity())
            container.taskRepository.createTask(list, task)
            val api = FakeAttachmentApi().apply { uploadFailure = AttachmentTooLargeException() }
            val viewModel = TaskDetailViewModel(container.taskRepository, list.listId, task.uid, attachmentApi = api)
            withTimeout(20_000) { viewModel.state.first { it.original != null && it.lists.isNotEmpty() } }

            viewModel.addAttachment(Uri.parse("content://files/large"))
            assertEquals("Dateien dürfen höchstens 25 MiB groß sein.", viewModel.state.value.attachmentError)

            api.uploadFailure = IllegalStateException("network")
            viewModel.addAttachment(Uri.parse("content://files/error"))
            assertEquals("Datei konnte nicht hochgeladen werden.", viewModel.state.value.attachmentError)

            viewModel.removeAttachment(attachment)
            assertTrue(viewModel.state.value.task.attachments.isEmpty())
            scheduler.advanceTimeBy(500)
            scheduler.runCurrent()
            withTimeout(20_000) { viewModel.state.first { it.original?.attachments?.isEmpty() == true } }
            val saved = withTimeout(20_000) { container.taskRepository.getTask(task.uid) }
            assertTrue(saved!!.attachments.isEmpty())
            assertTrue(DirtyField.ATTACHMENTS in saved.dirtyMask)
        } finally {
            container.close()
        }
    }

    private class FakeAttachmentApi : AttachmentApi {
        var uploadFailure: Exception? = null
        override suspend fun upload(listId: String, taskUid: String, uri: Uri): Attachment =
            uploadFailure?.let { throw it } ?: Attachment("https://cloud.example/upload", "file")

        override suspend fun download(attachment: Attachment): File = error("Not used in this test")
    }
}
