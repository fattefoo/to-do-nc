package de.todonc.domain.conflict

import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Attachment
import de.todonc.domain.model.Task
import de.todonc.domain.model.TaskStatus
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConflictMergerTest {
    private val base = Task(uid = "task-1", listId = "list-1", title = "Base", etag = "base-etag")

    @Test
    fun attachmentChangesMergeAsTheirOwnDirtyField() {
        val attachment = Attachment("https://cloud.example/file", "file.pdf")
        val local = base.copy(attachments = listOf(attachment))

        val result = ConflictMerger.merge(base, local, base, setOf(DirtyField.ATTACHMENTS))

        assertEquals(listOf(attachment), result.merged?.attachments)
        assertEquals(setOf(DirtyField.ATTACHMENTS), result.merged?.dirtyMask)
        assertFalse(result.conflict)
    }

    @Test
    fun noChangesUsesServerAndKeepsServerMetadata() {
        val server = base.copy(etag = "server-etag", rawIcs = "server-ics", sequence = 8)

        val result = ConflictMerger.merge(base, base, server, emptySet())

        assertEquals(server, result.merged)
        assertNull(result.conflictCopy)
        assertFalse(result.conflict)
    }

    @Test
    fun onlyLocalChangeIsMergedAndRemainsDirtyForPush() {
        val local = base.copy(title = "Local")

        val result = ConflictMerger.merge(base, local, base.copy(etag = "new-etag"), setOf(DirtyField.TITLE))

        assertEquals("Local", result.merged?.title)
        assertEquals(setOf(DirtyField.TITLE), result.merged?.dirtyMask)
        assertEquals("new-etag", result.merged?.etag)
        assertFalse(result.conflict)
        assertNull(result.conflictCopy)
    }

    @Test
    fun onlyServerChangeWinsForCleanFields() {
        val server = base.copy(title = "Server")

        val result = ConflictMerger.merge(base, base, server, emptySet())

        assertEquals("Server", result.merged?.title)
        assertTrue(result.merged?.dirtyMask.isNullOrEmpty())
        assertFalse(result.conflict)
    }

    @Test
    fun equalLocalAndServerChangesResolveWithoutConflict() {
        val changed = base.copy(title = "Same")

        val result = ConflictMerger.merge(base, changed, changed.copy(etag = "server"), setOf(DirtyField.TITLE))

        assertEquals("Same", result.merged?.title)
        assertTrue(result.merged?.dirtyMask.isNullOrEmpty())
        assertFalse(result.conflict)
        assertNull(result.conflictCopy)
    }

    @Test
    fun localValueRevertedToBaseDoesNotConflictWithServerChange() {
        val server = base.copy(title = "Server")

        val result = ConflictMerger.merge(base, base, server, setOf(DirtyField.TITLE))

        assertEquals("Server", result.merged?.title)
        assertTrue(result.merged?.dirtyMask.isNullOrEmpty())
        assertFalse(result.conflict)
        assertNull(result.conflictCopy)
    }

    @Test
    fun divergentChangesUseServerAndCreateLocalConflictCopy() {
        val local = base.copy(title = "Local", notes = "local notes")
        val server = base.copy(title = "Server", notes = "Server notes", etag = "server-etag", rawIcs = "server-ics")

        val result = ConflictMerger.merge(base, local, server, setOf(DirtyField.TITLE, DirtyField.NOTES))
        val copy = result.conflictCopy!!

        assertEquals("Server", result.merged?.title)
        assertEquals("Server notes", result.merged?.notes)
        assertTrue(result.merged?.dirtyMask.isNullOrEmpty())
        assertTrue(result.conflict)
        assertNotEquals(local.uid, copy.uid)
        assertEquals("list-1", copy.listId)
        assertEquals("Local (Konflikt)", copy.title)
        val copyNotes = copy.notes.orEmpty()
        assertTrue(copyNotes.contains("local notes"))
        assertTrue(copyNotes.contains("TITLE=Local"))
        assertTrue(copyNotes.contains("NOTES=local notes"))
        assertEquals(DirtyField.entries.toSet(), copy.dirtyMask)
        assertNull(copy.etag)
        assertNull(copy.rawIcs)
        assertEquals("server-etag", result.merged?.etag)
        assertEquals("server-ics", result.merged?.rawIcs)
    }

    @Test
    fun independentFieldsMergeAndOnlyUnresolvedLocalFieldsStayDirty() {
        val local = base.copy(title = "Local title")
        val server = base.copy(notes = "Server notes")

        val result = ConflictMerger.merge(
            base,
            local,
            server,
            setOf(DirtyField.TITLE),
        )

        assertEquals("Local title", result.merged?.title)
        assertEquals("Server notes", result.merged?.notes)
        assertEquals(setOf(DirtyField.TITLE), result.merged?.dirtyMask)
        assertFalse(result.conflict)
        assertNull(result.conflictCopy)
    }

    @Test
    fun serverDeletionDropsUneditedLocalButCopiesDirtyLocal() {
        val unchanged = ConflictMerger.merge(base, base, null, emptySet())
        val edited = ConflictMerger.merge(base, base.copy(title = "Local"), null, setOf(DirtyField.TITLE))

        assertNull(unchanged.merged)
        assertFalse(unchanged.conflict)
        assertNull(edited.merged)
        assertTrue(edited.conflict)
        assertEquals("Local (Konflikt)", edited.conflictCopy?.title)
    }

    @Test
    fun localDeletionWinsUnlessServerChanged() {
        val unchanged = ConflictMerger.merge(base, null, base.copy(etag = "server"), emptySet())
        val changed = ConflictMerger.merge(base, null, base.copy(title = "Server"), emptySet())

        assertNull(unchanged.merged)
        assertFalse(unchanged.conflict)
        assertEquals("Server", changed.merged?.title)
        assertTrue(changed.conflict)
        assertNull(changed.conflictCopy)
    }

    @Test
    fun bothDeletedReturnsNoConflict() {
        assertEquals(MergeResult(null, null, false), ConflictMerger.merge(base, null, null, emptySet()))
    }

    @Test
    fun newLocalTaskWithCollidingUidLeavesServerAndCopiesLocal() {
        val local = base.copy(title = "New local")
        val server = base.copy(title = "Existing server", etag = "server-etag")

        val result = ConflictMerger.merge(null, local, server, setOf(DirtyField.TITLE))

        assertEquals("Existing server", result.merged?.title)
        assertEquals("server-etag", result.merged?.etag)
        assertEquals("New local (Konflikt)", result.conflictCopy?.title)
        assertNotEquals(local.uid, result.conflictCopy?.uid)
        assertTrue(result.conflict)
    }

    @Test
    fun mergesStatusPercentAndCompletionTimestampAsSeparateFields() {
        val timestamp = Instant.parse("2026-12-07T10:00:00Z")
        val local = base.copy(status = TaskStatus.COMPLETED, percentComplete = 100, completedAt = timestamp)
        val result = ConflictMerger.merge(
            base,
            local,
            base,
            setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT),
        )

        assertEquals(TaskStatus.COMPLETED, result.merged?.status)
        assertEquals(100, result.merged?.percentComplete)
        assertEquals(timestamp, result.merged?.completedAt)
        assertEquals(setOf(DirtyField.STATUS, DirtyField.PERCENT_COMPLETE, DirtyField.COMPLETED_AT), result.merged?.dirtyMask)
    }
}
