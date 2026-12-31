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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.sg303.lifehub.R
import io.github.sg303.lifehub.core.Settings
import io.github.sg303.lifehub.settings.SettingsActivity
import io.github.sg303.lifehub.sync.Sync
import io.github.sg303.lifehub.ui.LifeHubTheme
import io.github.sg303.lifehub.ui.WidgetDark
import io.github.sg303.lifehub.ui.WidgetLight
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
            Sync.reschedule(this@WidgetConfigActivity, widgets = true)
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
        Text(stringResource(R.string.config_title), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.config_intro),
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
            BlockSwitch(stringResource(R.string.tasks), stringResource(R.string.config_tasks_description), tasks) { tasks = it }
            BlockSwitch(stringResource(R.string.chats), stringResource(R.string.config_chats_description), chats) { chats = it }
        }
        Spacer(Modifier.height(12.dp))
        OpacityCard(opacity) { opacity = it }
        if (!hasServer) {
            Spacer(Modifier.height(24.dp))
            Text(
                stringResource(R.string.config_no_server),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onSetupServer) { Text(stringResource(R.string.config_set_up_server)) }
        }
        Spacer(Modifier.height(32.dp))
        Button(onClick = { onSave(WidgetConfig(tasks = tasks, chats = chats, opacity = opacity)) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(if (reconfigure) R.string.save else R.string.config_add))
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
                stringResource(R.string.opacity),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                stringResource(R.string.opacity_value, percent),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Text(
            stringResource(R.string.opacity_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val sliderLabel = stringResource(R.string.opacity)
        Slider(
            value = percent.toFloat(),
            // Snaps to steps of 5 without the tick marks a stepped slider would draw.
            onValueChange = { onChange((it / 5).roundToInt() * 5) },
            valueRange = 0f..100f,
            modifier = Modifier.semantics { contentDescription = sliderLabel },
        )
        OpacityPreview(percent / 100f)
    }
}

/** The widget header over a colorful stand-in wallpaper, in the widget's own colors. */
@Composable
private fun OpacityPreview(alpha: Float) {
    val colors = if (isSystemInDarkTheme()) WidgetDark else WidgetLight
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
                .background(colors.background.copy(alpha = alpha))
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(colors.primary),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                stringResource(R.string.widget_name),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
            Text(stringResource(R.string.preview), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

private val PreviewWallpaper = listOf(Color(0xFFF2B857), Color(0xFF3E8FB0), Color(0xFF2F5D3A), Color(0xFFE46F4E))
