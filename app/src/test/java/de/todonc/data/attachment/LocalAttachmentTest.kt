package de.todonc.data.attachment

import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import de.todonc.data.security.AccountCredentials
import de.todonc.data.security.InMemoryCredentialStore
import de.todonc.data.transfer.deleteLocalAttachmentDirectory
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.RandomAccessFile

@RunWith(RobolectricTestRunner::class)
class LocalAttachmentTest {
    @Test
    fun profileAttachmentCleanupOnlyAcceptsAndRemovesTheLocalProfileDirectory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.filesDir, "attachments/${AccountCredentials.LOCAL_ACCOUNT_ID}")
        File(directory, "nested/file.pdf").apply { parentFile?.mkdirs(); writeBytes(byteArrayOf(1, 2, 3)) }

        deleteLocalAttachmentDirectory(context, AccountCredentials.LOCAL_ACCOUNT_ID)

        assertFalse(directory.exists())
    }

    @Test
    fun localUploadAndDownloadStayOnDeviceAndEnforceSizeLimit() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val attachmentsDir = File(context.cacheDir, "attachments").apply { mkdirs() }
        val source = File(attachmentsDir, "local-source.txt").apply { writeBytes("local bytes".toByteArray()) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", source)
        val repository = AttachmentRepository(context, InMemoryCredentialStore().apply {
            save(AccountCredentials.Local)
        }, OkHttpClient())
        val attachment = repository.upload("list-id", "task-id", uri)
        assertTrue(attachment.url.startsWith("local-attachment://"))
        assertArrayEquals(source.readBytes(), repository.download(attachment).readBytes())

        val tooLarge = File(attachmentsDir, "too-large.bin")
        RandomAccessFile(tooLarge, "rw").use { it.setLength(25L * 1024 * 1024 + 1) }
        val largeUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tooLarge)
        try {
            repository.upload("list-id", "task-id", largeUri)
            throw AssertionError("Expected the local upload size limit to reject the file")
        } catch (_: AttachmentTooLargeException) {
            // Expected: declared size is checked before reading/copying the file.
        }
    }
}
