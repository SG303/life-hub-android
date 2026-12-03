package io.github.sg303.lifehub.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.settings.SettingsActivity
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.LifeHubTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Chooses the blocks and the opacity of one widget instance, on placement and on "reconfigure". */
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
    var opacity by rememberSaveable { mutableIntStateOf(initial.opacity.coerceIn(0, 100)) }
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
        Spacer(Modifier.height(12.dp))
        OpacityCard(opacity) { opacity = it }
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
        Button(onClick = { onSave(WidgetConfig(tasks = tasks, chats = chats, opacity = opacity)) }, modifier = Modifier.fillMaxWidth()) {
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

@Composable
private fun OpacityCard(percent: Int, onChange: (Int) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Deckkraft",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                "$percent %",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            "Wie stark der Hintergrund des Widgets deckt. Text bleibt immer voll sichtbar.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Slider(
            value = percent.toFloat(),
            // Snaps to steps of 5 without the tick marks a stepped slider would draw.
            onValueChange = { onChange((it / 5).roundToInt() * 5) },
            valueRange = 0f..100f,
            modifier = Modifier.semantics { contentDescription = "Deckkraft" },
        )
        OpacityPreview(percent / 100f)
    }
}

/**
 * The widget header over a colorful stand-in wallpaper, in the widget's own colors: the
 * system (Material You) colors GlanceTheme uses for widgetBackground, primary, onSurface
 * and onSurfaceVariant.
 */
@Composable
private fun OpacityPreview(alpha: Float) {
    val dark = isSystemInDarkTheme()
    fun system(day: Int, night: Int) = if (dark) night else day
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(PreviewWallpaper))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .background(colorResource(system(android.R.color.system_accent2_50, android.R.color.system_accent2_800)).copy(alpha = alpha))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(colorResource(system(android.R.color.system_accent1_600, android.R.color.system_accent1_200))),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "Heute",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colorResource(system(android.R.color.system_neutral1_900, android.R.color.system_neutral1_100)),
            )
            Text(
                "Vorschau",
                style = MaterialTheme.typography.bodySmall,
                color = colorResource(system(android.R.color.system_neutral2_700, android.R.color.system_neutral2_200)),
            )
        }
    }
}

private val PreviewWallpaper = listOf(Color(0xFFF2B857), Color(0xFF3E8FB0), Color(0xFF2F5D3A), Color(0xFFE46F4E))
