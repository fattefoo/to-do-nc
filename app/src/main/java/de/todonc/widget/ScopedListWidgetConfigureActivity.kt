package de.todonc.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import de.todonc.ui.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import de.todonc.ToDoNCApp
import de.todonc.ui.theme.ToDoNCTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ScopedListWidgetConfigureActivity : ComponentActivity() {
    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        enableEdgeToEdge()
        val container = (application as ToDoNCApp).container
        setContent {
            ToDoNCTheme(container.settingsStore) {
                ScopedWidgetConfigScreen(
                    loadOptions = { WidgetRepository(container.database).loadScopeOptions() },
                    onSelect = ::saveScope,
                    onCancel = ::finish,
                )
            }
        }
    }

    private fun saveScope(scopeId: String) {
        lifecycleScope.launch {
            try {
                val manager = GlanceAppWidgetManager(this@ScopedListWidgetConfigureActivity)
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                ScopedListWidget.setScope(
                    this@ScopedListWidgetConfigureActivity,
                    appWidgetId,
                    scopeId,
                )
                ScopedListWidget().update(this@ScopedListWidgetConfigureActivity, glanceId)
                setResult(
                    RESULT_OK,
                    Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                )
                finish()
                sendBroadcast(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
                        component = ComponentName(
                            this@ScopedListWidgetConfigureActivity,
                            ScopedListWidgetReceiver::class.java,
                        )
                        putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, intArrayOf(appWidgetId))
                    },
                )
                // The configuration activity is leaving; give Glance a fresh process-independent
                // refresh tick so the newly selected scope is visible immediately.
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    delay(800)
                    WidgetUpdater.update(applicationContext)
                }
            } catch (_: Exception) {
                finish()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScopedWidgetConfigScreen(
    loadOptions: suspend () -> List<WidgetScopeOption>,
    onSelect: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var options by remember { mutableStateOf<List<WidgetScopeOption>?>(null) }
    LaunchedEffect(Unit) {
        options = withContext(Dispatchers.IO) { loadOptions() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Widget") },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Liste auswählen",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium,
            )
            val available = options
            if (available == null) {
                Text("Bitte warten …", Modifier.padding(16.dp))
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(available, key = { it.scopeId }) { option ->
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .clickable { onSelect(option.scopeId) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                Modifier
                                    .size(14.dp)
                                    .background(parseColor(option.color), CircleShape),
                            ) {}
                            Text(
                                option.name,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun parseColor(value: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(value)) }.getOrDefault(Color(0xFF6D28D9))
