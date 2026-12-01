package io.github.sg303.lifehub.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// life-hub's own palette (web/src/app.css), so native screens read as the same app.
private val Light = lightColorScheme(
    primary = Color(0xFF56652A),
    onPrimary = Color(0xFFF7F8EF),
    primaryContainer = Color(0xFFDDE1CD),
    onPrimaryContainer = Color(0xFF2C3413),
    secondaryContainer = Color(0xFFDDE1CD),
    onSecondaryContainer = Color(0xFF2C3413),
    background = Color(0xFFE6E7E1),
    onBackground = Color(0xFF252623),
    surface = Color(0xFFF9F9F6),
    onSurface = Color(0xFF252623),
    surfaceVariant = Color(0xFFEEEFE9),
    onSurfaceVariant = Color(0xFF5D6058),
    surfaceContainerHighest = Color(0xFFF9F9F6),
    outline = Color(0xFF8A8D83),
    outlineVariant = Color(0xFFCBCDC4),
    error = Color(0xFF9A5418),
    onError = Color(0xFFFFFFFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8D9A4E),
    onPrimary = Color(0xFF101306),
    primaryContainer = Color(0xFF353B25),
    onPrimaryContainer = Color(0xFFD9DFB8),
    secondaryContainer = Color(0xFF353B25),
    onSecondaryContainer = Color(0xFFD9DFB8),
    background = Color(0xFF191A18),
    onBackground = Color(0xFFEFEFE9),
    surface = Color(0xFF232522),
    onSurface = Color(0xFFEFEFE9),
    surfaceVariant = Color(0xFF2C2E2A),
    onSurfaceVariant = Color(0xFF9FA197),
    surfaceContainerHighest = Color(0xFF232522),
    outline = Color(0xFF6E7168),
    outlineVariant = Color(0xFF3A3C37),
    error = Color(0xFFD99A5E),
    onError = Color(0xFF2A1F07),
)

@Composable
fun LifeHubTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
