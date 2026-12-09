package de.todonc.widget

import android.content.Context
import android.content.Intent
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.action.clickable
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.todonc.EXTRA_LIST_ID
import de.todonc.EXTRA_TASK_UID
import de.todonc.ToDoNCApp
import de.todonc.MainActivity
import de.todonc.R
import de.todonc.data.settings.SettingsStore
import de.todonc.ui.AppStrings
import de.todonc.ui.resolveLanguage
import de.todonc.domain.model.Due
import java.time.format.DateTimeFormatter

class TaskWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val database = (context.applicationContext as ToDoNCApp).container.database
        val data = WidgetRepository(database).load()
        provideContent {
            TaskWidgetContent(
                data = data,
                context = context,
                title = widgetText(context, "Aufgaben"),
                emptyMessage = widgetText(context, "Keine offenen Aufgaben"),
            )
        }
    }
}

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}

@androidx.compose.runtime.Composable
private fun TaskWidgetContent(data: WidgetData, context: Context, title: String, emptyMessage: String) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(ColorProvider(Color.White))
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            title,
            modifier = GlanceModifier.clickable(actionStartActivity<MainActivity>()),
            style = TextStyle(fontSize = 18.sp),
        )
        Spacer(GlanceModifier.height(6.dp))
        if (data.tasks.isEmpty()) {
            Text(emptyMessage, style = TextStyle(fontSize = 14.sp))
        } else {
            data.tasks.take(5).forEach { task ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = GlanceModifier.size(34.dp).clickable(
                            actionRunCallback<CompleteTaskAction>(
                                actionParametersOf(CompleteTaskAction.taskUidKey to task.uid),
                            ),
                        ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("☐", style = TextStyle(fontSize = 18.sp))
                    }
                    Column(
                        modifier = GlanceModifier.padding(start = 8.dp).clickable(
                            actionStartActivity(taskWidgetIntent(context, task.listId, task.uid)),
                        ),
                    ) {
                        Text(task.title, maxLines = 2, style = TextStyle(fontSize = 14.sp))
                        val detail = task.due?.let { "${task.listName} · ${it.widgetLabel(context)}" } ?: task.listName
                        Text(detail, maxLines = 1, style = TextStyle(fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

private fun taskWidgetIntent(context: Context, listId: String, taskUid: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        putExtra(EXTRA_LIST_ID, listId)
        putExtra(EXTRA_TASK_UID, taskUid)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

private fun widgetText(context: Context, german: String): String {
    val language = resolveLanguage(SettingsStore(context).settings.value.language)
    return AppStrings.translate(german, language)
}

private fun Due.widgetLabel(context: Context): String {
    val locale = AppStrings.locale(resolveLanguage(SettingsStore(context).settings.value.language))
    return when (this) {
        is Due.AllDay -> date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", locale))
        is Due.AtTime -> dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", locale))
    }
}
