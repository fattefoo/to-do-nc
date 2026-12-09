package de.todonc.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException

object WidgetUpdater {
    suspend fun update(context: Context) {
        try {
            ScopedListWidget().updateAll(context)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // The scoped widget can still be refreshed independently.
        }
    }
}
