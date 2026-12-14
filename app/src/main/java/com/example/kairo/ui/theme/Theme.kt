package com.example.kairo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OrbitColorScheme = darkColorScheme(
    primary = OrbitHalo,
    onPrimary = OrbitSpace,
    primaryContainer = OrbitTrack,
    onPrimaryContainer = OrbitStarlight,
    secondary = OrbitStarlight,
    onSecondary = OrbitSpace,
    secondaryContainer = OrbitPanelDeep,
    onSecondaryContainer = OrbitStarlight,
    tertiary = OrbitMoon,
    onTertiary = OrbitSpace,
    background = Color.Transparent, // the sky is drawn by AnimatedStarsBackground
    onBackground = OrbitStarlight,
    surface = OrbitPanel,
    onSurface = OrbitStarlight,
    surfaceVariant = OrbitPanelDeep,
    onSurfaceVariant = OrbitMuted,
    surfaceContainerHigh = OrbitPanel,
    surfaceContainerHighest = OrbitPanelDeep,
    outline = OrbitTrack,
    outlineVariant = OrbitTrack,
    error = OrbitMoon,
    onError = OrbitSpace
)

@Composable
fun KairoTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = OrbitColorScheme,
        typography = Typography,
        content = content
    )
}
