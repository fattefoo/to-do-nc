package de.todonc.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SyncStatusStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun persistsRunningSuccessAndFailureStatus() {
        context.getSharedPreferences("sync_status", Context.MODE_PRIVATE).edit().clear().commit()
        val store = SyncStatusStore(context)
        val attempted = Instant.parse("2026-12-07T10:00:00Z")
        val succeeded = Instant.parse("2026-12-07T10:01:00Z")

        store.markStarted(attempted)
        assertTrue(store.status.value.isRunning)
        assertEquals(attempted, store.status.value.lastAttemptAt)

        store.markSucceeded(succeeded)
        val restored = SyncStatusStore(context).status.value
        assertFalse(restored.isRunning)
        assertEquals(attempted, restored.lastAttemptAt)
        assertEquals(succeeded, restored.lastSuccessAt)
        assertNull(restored.lastError)

        store.markFailed("Anmeldung prüfen")
        val failed = SyncStatusStore(context).status.value
        assertEquals(succeeded, failed.lastSuccessAt)
        assertEquals("Anmeldung prüfen", failed.lastError)
        assertFalse(failed.isRunning)
    }
}
