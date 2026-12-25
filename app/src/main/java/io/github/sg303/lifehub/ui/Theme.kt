package io.github.sg303.lifehub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.glance.material3.ColorProviders

// life-hub's own palette (web/src/app.css), so native screens read as the same app:
// graphite surfaces, near-black or near-white primary actions, ochre for problems.
private val Light = lightColorScheme(
    primary = Color(0xFF1D1E1C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDDFD2),
    onPrimaryContainer = Color(0xFF1D1E1C),
    secondaryContainer = Color(0xFFE4E4DF),
    onSecondaryContainer = Color(0xFF1D1E1C),
    background = Color(0xFFF0F0ED),
    onBackground = Color(0xFF1D1E1C),
    surface = Color(0xFFFBFBF9),
    onSurface = Color(0xFF1D1E1C),
    surfaceVariant = Color(0xFFFBFBF9),
    onSurfaceVariant = Color(0xFF5D5F59),
    surfaceContainerHighest = Color(0xFFE4E4DF),
    outline = Color(0xFF8A8C85),
    outlineVariant = Color(0xFFD3D3CF),
    error = Color(0xFF8A4A12),
    onError = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFF1F1EC),
    onPrimary = Color(0xFF191A18),
    primaryContainer = Color(0xFF2E3122),
    onPrimaryContainer = Color(0xFFF1F1EC),
    secondaryContainer = Color(0xFF2E302C),
    onSecondaryContainer = Color(0xFFF1F1EC),
    background = Color(0xFF191A18),
    onBackground = Color(0xFFF1F1EC),
    surface = Color(0xFF222321),
    onSurface = Color(0xFFF1F1EC),
    surfaceVariant = Color(0xFF222321),
    onSurfaceVariant = Color(0xFFA0A19A),
    surfaceContainerHighest = Color(0xFF2E302C),
    outline = Color(0xFF6E7068),
    outlineVariant = Color(0xFF3A3B38),
    error = Color(0xFFE2B067),
    onError = Color(0xFF2A1F07),
)

/** The widget's colors: `primary` marks small signals there (agent dot, «Neu», checkboxes), so it is olive. */
val WidgetLight: ColorScheme = Light.copy(primary = Color(0xFF56652A), onPrimary = Color(0xFFF7F8EF))
val WidgetDark: ColorScheme = Dark.copy(primary = Color(0xFF99A75A), onPrimary = Color(0xFF101306))
val WidgetColors = ColorProviders(light = WidgetLight, dark = WidgetDark)

@Composable
fun LifeHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
