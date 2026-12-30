package com.app.adblock.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Locked Warm Light Material 3 Expressive palette derived directly from the 1:1 AdBlock icon:
 * - Canvas: #F4F3EF (warm off-white)
 * - Medallion: #115E59 (forest teal)
 * - Shield/Check: #A7F3D0 (pastel mint)
 * Always light and never overridden by wallpaper Dynamic Color so UI matches the icon 100%.
 */
private val AdBlockLightColorScheme = lightColorScheme(
    primary = Color(0xFF115E59),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA7F3D0),
    onPrimaryContainer = Color(0xFF063733),
    secondary = Color(0xFF28665E),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6ECE5),
    onSecondaryContainer = Color(0xFF0D3530),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFDE68A),
    onTertiaryContainer = Color(0xFF422600),
    background = Color(0xFFF4F3EF),
    onBackground = Color(0xFF102422),
    surface = Color(0xFFF4F3EF),
    onSurface = Color(0xFF102422),
    surfaceVariant = Color(0xFFE2E6E0),
    onSurfaceVariant = Color(0xFF465A56),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFECECE6),
    surfaceContainer = Color(0xFFE6EAE4),
    surfaceContainerHigh = Color(0xFFDEE4DD),
    surfaceContainerHighest = Color(0xFFD4DDD6),
    outline = Color(0xFF6F827E),
    outlineVariant = Color(0xFFC3D0CB),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

@Composable
fun AdBlockTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AdBlockLightColorScheme,
        content = content
    )
}
