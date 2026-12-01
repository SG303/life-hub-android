package io.github.sg303.lifehub.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.settings.SettingsActivity
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.LifeHubTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Chooses the blocks of one widget instance, on placement and on "reconfigure". */
class WidgetConfigActivity : ComponentActivity() {
    private val appWidgetId by lazy {
        intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Leaving without saving must not place the widget.
        setResult(RESULT_CANCELED, resultIntent())
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val settings = Settings(this)
        lifecycleScope.launch {
            val existing = settings.widgetConfig(appWidgetId).first()
            val hasServer = settings.origin() != null
            setContent {
                LifeHubTheme {
                    ConfigScreen(
                        initial = existing ?: WidgetConfig(),
                        reconfigure = existing != null,
                        hasServer = hasServer,
                        onSetupServer = { startActivity(Intent(this@WidgetConfigActivity, SettingsActivity::class.java)) },
                        onSave = ::save,
                    )
                }
            }
        }
    }

    private fun save(config: WidgetConfig) {
        lifecycleScope.launch {
            val settings = Settings(this@WidgetConfigActivity)
            settings.setWidgetConfig(appWidgetId, config)
            val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
            HeuteWidget().update(this@WidgetConfigActivity, glanceId)
            Sync.schedulePeriodic(this@WidgetConfigActivity, settings.refreshMinutes())
            Sync.refreshSoon(this@WidgetConfigActivity)
            setResult(RESULT_OK, resultIntent())
            finish()
        }
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
}

@Composable
private fun ConfigScreen(
    initial: WidgetConfig,
    reconfigure: Boolean,
    hasServer: Boolean,
    onSetupServer: () -> Unit,
    onSave: (WidgetConfig) -> Unit,
) {
    var tasks by rememberSaveable { mutableStateOf(initial.tasks) }
    var chats by rememberSaveable { mutableStateOf(initial.chats) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
    ) {
        Text("Widget «Heute»", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            "Oben stehen immer Agent-Status, ungelesene Chats und der Stand. Wähle, was darunter erscheint.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            BlockSwitch("Aufgaben", "Überfällig, heute und die nächsten drei", tasks) { tasks = it }
            BlockSwitch("Chats", "Ungelesene, angeheftete und aktive Chats", chats) { chats = it }
        }
        if (!hasServer) {
            Spacer(Modifier.height(24.dp))
            Text(
                "Die App kennt deinen Server noch nicht. Bis du ihn einrichtest, bleibt das Widget leer.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onSetupServer) { Text("Server einrichten") }
        }
        Spacer(Modifier.height(32.dp))
        Button(onClick = { onSave(WidgetConfig(tasks = tasks, chats = chats)) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (reconfigure) "Speichern" else "Widget hinzufügen")
        }
    }
}

@Composable
private fun BlockSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
