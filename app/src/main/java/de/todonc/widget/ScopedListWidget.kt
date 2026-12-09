package de.todonc.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.glance.text.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import de.todonc.EXTRA_LIST_ID
import de.todonc.MainActivity
import de.todonc.ToDoNCApp
import de.todonc.data.settings.SettingsStore
import de.todonc.ui.AppStrings
import de.todonc.ui.resolveLanguage

class ScopedListWidget : GlanceAppWidget() {
    override val stateDefinition = PreferencesGlanceStateDefinition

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
    val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val background = if (dark) Color(0xFF1C1B1F) else Color(0xFFF7F2FA)
    val foreground = if (dark) Color(0xFFE6E1E5) else Color(0xFF1B1B1F)
    val secondary = if (dark) Color(0xFFCAC4D0) else Color(0xFF49454F)
    val accent = parseColor(data.color)
    val title = data.title.ifBlank { AppStrings.translate("Liste", language) }
    val countText = if (data.openTaskCount == 0) {
        AppStrings.translate("Keine offenen Aufgaben", language)
    } else {
        "${data.openTaskCount} ${AppStrings.translate("Aufgaben", language)}"
    }
    val modifier = GlanceModifier.fillMaxSize()
        .background(ColorProvider(background))
        .cornerRadius(20.dp)
        .padding(16.dp)
        .let { base ->
            data.scopeId?.let { scopeId ->
                base.clickable(actionStartActivity(listIntent(context, scopeId)))
            } ?: base
        }

    Column(modifier = modifier, verticalAlignment = Alignment.Top) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.size(10.dp).background(ColorProvider(accent))) {}
            Spacer(GlanceModifier.width(8.dp))
            Text(
                title,
                maxLines = 2,
                style = TextStyle(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = ColorProvider(foreground),
                ),
            )
        }
        Spacer(GlanceModifier.height(10.dp))
        Text(
            countText,
            style = TextStyle(fontSize = 14.sp, color = ColorProvider(secondary)),
        )
        Spacer(GlanceModifier.height(14.dp))
        Text(
            AppStrings.translate("Öffnen", language),
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = ColorProvider(accent),
            ),
        )
    }
}

private fun listIntent(context: Context, listId: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        putExtra(EXTRA_LIST_ID, listId)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

private fun parseColor(value: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(Color(0xFF6D28D9))
