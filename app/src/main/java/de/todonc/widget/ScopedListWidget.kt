package de.todonc.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.todonc.MainActivity
import de.todonc.ToDoNCApp
import de.todonc.data.sync.SyncScheduler
import de.todonc.data.settings.SettingsStore
import de.todonc.domain.model.DirtyField
import de.todonc.domain.model.Due
import de.todonc.domain.model.TaskStatus
import de.todonc.ui.AppStrings
import de.todonc.ui.resolveLanguage
import java.time.Instant
import java.time.format.DateTimeFormatter

class ScopedListWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = (id as? AppWidgetId)?.appWidgetId
        val scopeId = appWidgetId?.let { scope(context, it) }
        val database = (context.applicationContext as ToDoNCApp).container.database
        val data = WidgetRepository(database).loadScope(scopeId)
        provideContent {
            ScopedListWidgetContent(data = data, context = context)
        }
    }

    companion object {
        private const val PREFS = "scoped_widget_state"
        private fun key(appWidgetId: Int) = "scope_$appWidgetId"

        fun scope(context: Context, appWidgetId: Int): String? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(key(appWidgetId), null)

        fun setScope(context: Context, appWidgetId: Int, scopeId: String) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(key(appWidgetId), scopeId)
                .commit()
        }
    }
}

class ScopedListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScopedListWidget()
}

@androidx.compose.runtime.Composable
private fun ScopedListWidgetContent(data: ScopedWidgetData, context: Context) {
    val language = resolveLanguage(SettingsStore(context).settings.value.language)
    val title = if (data.title == "Mein Tag") {
        AppStrings.translate("Mein Tag", language)
    } else {
        data.title.ifBlank { AppStrings.translate("Liste", language) }
    }
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(ColorProvider(Color.White))
            .clickable(actionStartActivity<MainActivity>())
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(title, style = TextStyle(fontSize = 18.sp))
        Spacer(GlanceModifier.height(6.dp))
        if (data.tasks.isEmpty()) {
            Text(
                AppStrings.translate("Keine offenen Aufgaben", language),
                style = TextStyle(fontSize = 14.sp),
            )
        } else {
            data.tasks.take(5).forEach { task ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (data.canComplete) {
                        CheckBox(
                            checked = false,
                            onCheckedChange = actionRunCallback<CompleteTaskAction>(
                                actionParametersOf(CompleteTaskAction.taskUidKey to task.uid),
                            ),
                        )
                    } else {
                        Text("☐", style = TextStyle(fontSize = 16.sp))
                    }
                    Column(modifier = GlanceModifier.padding(start = 8.dp)) {
                        Text(task.title, maxLines = 2, style = TextStyle(fontSize = 14.sp))
                        val detail = task.due?.let { "${task.listName} · ${it.widgetLabel(language)}" } ?: task.listName
                        if (detail.isNotBlank()) {
                            Text(detail, maxLines = 1, style = TextStyle(fontSize = 11.sp))
                        }
                    }
                }
            }
        }
    }
}

class CompleteTaskAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val uid = parameters[taskUidKey] ?: return
        val container = (context.applicationContext as ToDoNCApp).container
        val task = container.taskRepository.getTask(uid) ?: return
        try {
            container.taskRepository.updateTask(
                task.copy(
                    status = TaskStatus.COMPLETED,
                    completedAt = Instant.now(),
                    percentComplete = 100,
                ),
                setOf(DirtyField.STATUS, DirtyField.COMPLETED_AT, DirtyField.PERCENT_COMPLETE),
            )
            SyncScheduler.enqueueOneTime(context)
            try {
                ScopedListWidget().updateAll(context)
            } catch (_: Exception) {
                // A widget refresh failure must not revert the completed task.
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // A read-only list or a transient database error must not crash the widget.
        }
    }

    companion object {
        val taskUidKey = ActionParameters.Key<String>("task_uid")
    }
}

private fun Due.widgetLabel(language: de.todonc.data.settings.AppLanguage): String {
    val locale = AppStrings.locale(language)
    return when (this) {
        is Due.AllDay -> date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", locale))
        is Due.AtTime -> dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", locale))
    }
}
