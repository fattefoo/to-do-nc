package de.todonc.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.action.clickable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.todonc.ToDoNCApp
import de.todonc.MainActivity
import de.todonc.R
import de.todonc.data.settings.SettingsStore
import de.todonc.ui.resolveEnglish
import de.todonc.domain.model.Due
import java.time.format.DateTimeFormatter
import java.util.Locale

class TaskWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val database = (context.applicationContext as ToDoNCApp).container.database
        val data = WidgetRepository(database).load()
        provideContent {
            TaskWidgetContent(
                data = data,
                title = widgetText(context, "Aufgaben", "Tasks"),
                emptyMessage = widgetText(context, "Keine offenen Aufgaben", "No open tasks"),
            )
        }
    }
}

class TaskWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TaskWidget()
}

@androidx.compose.runtime.Composable
private fun TaskWidgetContent(data: WidgetData, title: String, emptyMessage: String) {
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
            Text(emptyMessage, style = TextStyle(fontSize = 14.sp))
        } else {
            data.tasks.take(5).forEach { task ->
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Text("☐", style = TextStyle(fontSize = 16.sp))
                    Column(modifier = GlanceModifier.padding(start = 8.dp)) {
                        Text(task.title, maxLines = 2, style = TextStyle(fontSize = 14.sp))
                        val detail = task.due?.let { "${task.listName} · ${it.widgetLabel()}" } ?: task.listName
                        Text(detail, maxLines = 1, style = TextStyle(fontSize = 11.sp))
                    }
                }
                Spacer(GlanceModifier.height(5.dp))
            }
        }
    }
}

private fun widgetText(context: Context, german: String, english: String): String =
    if (resolveEnglish(SettingsStore(context).settings.value.language)) english else german

private fun Due.widgetLabel(): String = when (this) {
    is Due.AllDay -> date.format(DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMAN))
    is Due.AtTime -> dateTime.format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.GERMAN))
}
