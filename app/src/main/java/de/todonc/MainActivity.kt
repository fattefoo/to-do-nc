package de.todonc

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import de.todonc.ui.navigation.ToDoNCNavHost
import de.todonc.ui.theme.ToDoNCTheme

/** A target requested by a widget tap. A fresh request id makes repeated taps navigate again. */
data class WidgetTarget(
    val listId: String,
    val taskUid: String?,
    val requestId: Long = System.nanoTime(),
) {
    companion object {
        fun from(intent: Intent?): WidgetTarget? {
            val listId = intent?.getStringExtra(EXTRA_LIST_ID)?.takeIf(String::isNotBlank) ?: return null
            return WidgetTarget(
                listId = listId,
                taskUid = intent.getStringExtra(EXTRA_TASK_UID)?.takeIf(String::isNotBlank),
            )
        }
    }
}

const val EXTRA_LIST_ID = "de.todonc.extra.LIST_ID"
const val EXTRA_TASK_UID = "de.todonc.extra.TASK_UID"

class MainActivity : ComponentActivity() {
    private var widgetTarget by mutableStateOf<WidgetTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgetTarget = WidgetTarget.from(intent)
        val app = application as ToDoNCApp
        setContent {
            val generation by app.containerGeneration.collectAsState()
            val container = app.container
            key(generation) {
                ToDoNCTheme(container.settingsStore) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        ToDoNCNavHost(container = container, widgetTarget = widgetTarget)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetTarget = WidgetTarget.from(intent)
    }
}
