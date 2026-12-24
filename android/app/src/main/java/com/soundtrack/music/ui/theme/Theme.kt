package com.soundtrack.music.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val AppLightColors = lightColorScheme(
    primary = Gold,
    onPrimary = OnGold,
    primaryContainer = PanelHighest,
    onPrimaryContainer = GoldLight,
    secondary = Coral,
    onSecondary = OnGold,
    tertiary = Sky,
    onTertiary = OnGold,
    background = Bg,
    onBackground = Cream,
    surface = Panel,
    onSurface = Cream,
    surfaceVariant = PanelHighest,
    onSurfaceVariant = Muted,
    surfaceContainer = Panel,
    surfaceContainerHigh = PanelElevated,
    surfaceContainerHighest = PanelHighest,
    outline = OutlineSoft,
    outlineVariant = Outline,
    error = ErrorWarm,
    onError = OnGold,
    scrim = Color(0xFF0C2A24),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun SoundtrackTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AppLightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
