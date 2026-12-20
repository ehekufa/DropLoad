package dev.ehekufa.dropload.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DropLoadColors = darkColorScheme(
    primary = Color(0xFF7FD1AE),
    onPrimary = Color(0xFF06281C),
    primaryContainer = Color(0xFF15382C),
    onPrimaryContainer = Color(0xFFB8F2DC),
    secondary = Color(0xFF9BC7FF),
    onSecondary = Color(0xFF06213A),
    secondaryContainer = Color(0xFF16324B),
    onSecondaryContainer = Color(0xFFD3E4FF),
    tertiary = Color(0xFFFFD48A),
    onTertiary = Color(0xFF3A2600),
    background = Color(0xFF0B0F12),
    onBackground = Color(0xFFE6EDF3),
    surface = Color(0xFF11171C),
    onSurface = Color(0xFFE6EDF3),
    surfaceVariant = Color(0xFF1B2530),
    onSurfaceVariant = Color(0xFFA9B7C0),
    outline = Color(0xFF2C3A44),
    outlineVariant = Color(0xFF22303A),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0A08),
    errorContainer = Color(0xFF3B1512),
    onErrorContainer = Color(0xFFFFDAD5),
)

@Composable
fun DropLoadTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DropLoadColors, content = content)
}
