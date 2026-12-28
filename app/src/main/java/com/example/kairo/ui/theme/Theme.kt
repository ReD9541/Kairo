package com.example.kairo.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.SideEffect
import android.app.Activity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.kairo.data.Extras

// Menus, pickers and pop-ups take the parts not named here from the plain day or night scheme.
private fun orbitColorScheme() = (if (Palettes.now.night) darkColorScheme() else lightColorScheme()).copy(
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
    surfaceContainerLowest = OrbitPanelDeep,
    surfaceContainerLow = OrbitPanel,
    surfaceContainer = OrbitPanel,
    surfaceContainerHigh = OrbitPanel,
    surfaceContainerHighest = OrbitPanelDeep,
    outline = OrbitTrack,
    outlineVariant = OrbitTrack,
    error = OrbitMoon,
    onError = OrbitSpace
)

@Composable
fun KairoTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val changed by Extras.changes.collectAsState()
    val extras = androidx.compose.runtime.remember(context) { Extras(context) }
    val dark = androidx.compose.runtime.remember(changed) { extras.tone }.let { if (it == 0) isSystemInDarkTheme() else it == 2 }
    val look = androidx.compose.runtime.remember(changed) { extras.look }
    val palette = androidx.compose.runtime.remember(look, dark) { Palettes.of(look, dark) }
    Palettes.now = palette
    // Dark status bar icons on the day pages.
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(
        colorScheme = orbitColorScheme(),
        typography = Typography,
        content = content
    )
}
