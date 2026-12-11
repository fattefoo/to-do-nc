package de.todonc.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import de.todonc.data.local.ToDoNCDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch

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

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    internal fun refreshOnLocalDatabaseChanges(
        scope: CoroutineScope,
        database: ToDoNCDatabase,
        emitInitialState: Boolean = false,
        refresh: suspend () -> Unit,
    ): Job = scope.launch {
        database.invalidationTracker
            .createFlow("task_lists", "tasks", emitInitialState = emitInitialState)
            .debounce(250L)
            .collect { refresh() }
    }
}
