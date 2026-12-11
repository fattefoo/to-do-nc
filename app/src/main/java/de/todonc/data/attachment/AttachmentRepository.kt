package de.todonc.data.attachment

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import de.todonc.data.caldav.DavClient
import de.todonc.data.security.CredentialStore
import de.todonc.domain.model.Attachment
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

interface AttachmentApi {
    suspend fun upload(listId: String, taskUid: String, uri: Uri): Attachment
    suspend fun download(attachment: Attachment): File
}

class AttachmentTooLargeException : IOException("Attachment exceeds 25 MiB")

class AttachmentRepository(
    context: Context,
    private val credentialStore: CredentialStore,
    httpClient: OkHttpClient,
) : AttachmentApi {
    private val remote = NextcloudAttachmentRepository(context, credentialStore, httpClient)
    private val local = LocalAttachmentRepository(context, credentialStore)

    override suspend fun upload(listId: String, taskUid: String, uri: Uri): Attachment {
        val account = credentialStore.load() ?: throw IOException("No account is signed in")
        return (if (account.isLocal) local else remote).upload(listId, taskUid, uri)
    }

    override suspend fun download(attachment: Attachment): File {
        val account = credentialStore.load() ?: throw IOException("No account is signed in")
        return (if (account.isLocal) local else remote).download(attachment)
    }
}

class LocalAttachmentRepository(
    context: Context,
    private val credentialStore: CredentialStore,
) : AttachmentApi {
    private val applicationContext = context.applicationContext

    override suspend fun upload(listId: String, taskUid: String, uri: Uri): Attachment {
        val account = credentialStore.load()?.takeIf { it.isLocal } ?: throw IOException("No local profile is active")
        val resolver = applicationContext.contentResolver
        var displayName: String? = null
        var declaredSize: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                displayName = nameIndex.takeIf { it >= 0 }?.let(cursor::getString)
                declaredSize = sizeIndex.takeIf { it >= 0 }?.let(cursor::getLong)?.takeIf { it >= 0 }
            }
        }
        if (declaredSize?.let { it > MAX_ATTACHMENT_BYTES } == true) throw AttachmentTooLargeException()
        val bytes = resolver.openInputStream(uri)?.use(::readBounded)
            ?: throw IOException("The selected file could not be opened")
        val safeName = sanitizeName(displayName ?: uri.lastPathSegment ?: "attachment")
        val file = File(localDirectory(account.accountId), "${UUID.randomUUID()}-$safeName")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        return Attachment(
            "local-attachment://${file.name}",
            safeName,
            resolver.getType(uri)?.takeIf(String::isNotBlank) ?: "application/octet-stream",
            bytes.size.toLong(),
        )
    }

    override suspend fun download(attachment: Attachment): File {
        val account = credentialStore.load()?.takeIf { it.isLocal } ?: throw IOException("No local profile is active")
        val name = attachment.url.removePrefix("local-attachment://").substringBefore('/')
        if (name.isBlank() || name.contains("..")) throw IOException("Invalid local attachment URL")
        val file = File(localDirectory(account.accountId), name)
        if (!file.isFile) throw IOException("Attachment not found")
        if (file.length() > MAX_ATTACHMENT_BYTES) throw AttachmentTooLargeException()
        return file
    }

    private fun localDirectory(accountId: String) = File(applicationContext.filesDir, "attachments/$accountId")

    private fun sanitizeName(value: String): String = value
        .substringAfterLast('/').substringAfterLast('\\')
        .replace(Regex("[\\u0000-\\u001f\\u007f]"), "_")
        .replace(Regex("""[<>:"|?*]"""), "_")
        .trim('.', ' ').take(120).ifBlank { "attachment" }

    private fun readBounded(input: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_ATTACHMENT_BYTES) throw AttachmentTooLargeException()
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object { const val MAX_ATTACHMENT_BYTES = 25L * 1024 * 1024 }
}

private class NextcloudAttachmentRepository(
    context: Context,
    private val credentialStore: CredentialStore,
    private val httpClient: OkHttpClient,
) : AttachmentApi {
    private val applicationContext = context.applicationContext

    override suspend fun upload(listId: String, taskUid: String, uri: Uri): Attachment {
        val account = credentialStore.load() ?: throw IOException("No account is signed in")
        val resolver = applicationContext.contentResolver
        var displayName: String? = null
        var declaredSize: Long? = null
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                displayName = nameIndex.takeIf { it >= 0 }?.let(cursor::getString)
                declaredSize = sizeIndex.takeIf { it >= 0 }?.let(cursor::getLong)?.takeIf { it >= 0 }
            }
        }
        if (declaredSize?.let { it > MAX_ATTACHMENT_BYTES } == true) throw AttachmentTooLargeException()
        val bytes = resolver.openInputStream(uri)?.use(::readBounded)
            ?: throw IOException("The selected file could not be opened")
        val size = bytes.size.toLong()
        val mimeType = resolver.getType(uri)?.takeIf(String::isNotBlank) ?: "application/octet-stream"
        val safeName = sanitizeName(displayName ?: uri.lastPathSegment ?: "attachment")
        val fileName = "${UUID.randomUUID()}-$safeName"
        val baseUrl = account.serverUrl.toHttpUrl()
        val paths = filesFolderUrls(baseUrl, account.loginName, listId, taskUid)
        val fileUrl = paths.last().newBuilder().addPathSegment(fileName).build()
        val client = DavClient(httpClient, baseUrl) { account }
        paths.forEach { folderUrl ->
            try {
                client.mkcol(folderUrl.toString())
            } catch (error: de.todonc.data.caldav.DavException) {
                if (error.status != 405) throw error
            }
        }
        client.putBytes(fileUrl.encodedPath, bytes, mimeType)
        return Attachment(fileUrl.toString(), safeName, mimeType, size)
    }

    override suspend fun download(attachment: Attachment): File {
        val account = credentialStore.load() ?: throw IOException("No account is signed in")
        val baseUrl = account.serverUrl.toHttpUrl()
        val client = DavClient(httpClient, baseUrl) { account }
        val bytes = client.getBytes(attachment.url)
        if (bytes.size.toLong() > MAX_ATTACHMENT_BYTES) throw AttachmentTooLargeException()
        val directory = File(applicationContext.cacheDir, "attachments").apply { mkdirs() }
        val file = File(directory, "${UUID.randomUUID()}-${sanitizeName(attachment.name)}")
        file.outputStream().use { it.write(bytes) }
        return file
    }

    private fun filesFolderUrls(baseUrl: HttpUrl, loginName: String, listId: String, taskUid: String): List<HttpUrl> {
        val builder = baseUrl.newBuilder().encodedPath("/")
            .addPathSegments("remote.php/dav/files")
            .addPathSegment(loginName)
        return buildList {
            add(builder.build())
            add(builder.addPathSegment("To Do NC").build())
            add(builder.addPathSegment(listId).build())
            add(builder.addPathSegment(taskUid).build())
        }
    }

    private fun sanitizeName(value: String): String = value
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex("[\\u0000-\\u001f\\u007f]"), "_")
        .replace(Regex("[<>:\"|?*]"), "_")
        .trim('.', ' ')
        .take(120)
        .ifBlank { "attachment" }

    private fun readBounded(input: java.io.InputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > MAX_ATTACHMENT_BYTES) throw AttachmentTooLargeException()
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private companion object {
        const val MAX_ATTACHMENT_BYTES = 25L * 1024 * 1024
    }
}
