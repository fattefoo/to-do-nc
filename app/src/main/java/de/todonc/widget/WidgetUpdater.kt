package de.todonc.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException

object WidgetUpdater {
    suspend fun update(context: Context) {
        try {
            TaskWidget().updateAll(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A widget rendering issue must not prevent startup or a successful sync.
        }
        try {
            ListWidget().updateAll(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The other widget can still be refreshed independently.
        }
        try {
            ScopedListWidget().updateAll(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The scoped widget can still be refreshed independently.
        }
    }
}
