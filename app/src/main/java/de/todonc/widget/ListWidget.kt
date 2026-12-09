package de.todonc.widget

import android.graphics.Color.parseColor
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.todonc.ToDoNCApp
import de.todonc.MainActivity
import de.todonc.R
import de.todonc.data.settings.SettingsStore
import de.todonc.ui.AppStrings
import de.todonc.ui.resolveLanguage

class ListWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val database = (context.applicationContext as ToDoNCApp).container.database
        val data = WidgetRepository(database).load()
        provideContent {
            ListWidgetContent(
                data = data,
                title = widgetText(context, "Listen"),
                emptyMessage = widgetText(context, "Keine Listen"),
            )
        }
    }
}

class ListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ListWidget()
}

@Composable
private fun ListWidgetContent(data: WidgetData, title: String, emptyMessage: String) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(ColorProvider(Color.White))
            .clickable(actionStartActivity<MainActivity>())
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(title, style = TextStyle(fontSize = 18.sp))
        Spacer(GlanceModifier.height(6.dp))
        if (data.lists.isEmpty()) {
            Text(emptyMessage, style = TextStyle(fontSize = 14.sp))
        } else {
            data.lists.take(6).forEach { list ->
                Row(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("●", style = TextStyle(color = list.color.asColorProvider(), fontSize = 15.sp))
                    Column(modifier = GlanceModifier.defaultWeight().padding(start = 8.dp)) {
                        Text(list.name, maxLines = 1, style = TextStyle(fontSize = 14.sp))
                    }
                    Text(list.openTaskCount.toString(), style = TextStyle(fontSize = 14.sp))
                }
            }
        }
    }
}

private fun widgetText(context: Context, german: String): String {
    val language = resolveLanguage(SettingsStore(context).settings.value.language)
    return AppStrings.translate(german, language)
}

private fun String.asColorProvider(): ColorProvider {
    val color = runCatching { Color(parseColor(this)) }.getOrDefault(Color(0xFF6D28D9))
    return ColorProvider(color)
}
