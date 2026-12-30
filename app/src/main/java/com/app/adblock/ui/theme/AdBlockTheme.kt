package com.app.adblock.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val PixelTealLight = lightColorScheme(
    primary = Color(0xFF115E59),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA7F3D0),
    onPrimaryContainer = Color(0xFF063733),
    secondary = Color(0xFF2D6A62),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD3E7E1),
    onSecondaryContainer = Color(0xFF13352F),
    tertiary = Color(0xFF8C5A00),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFDE68A),
    onTertiaryContainer = Color(0xFF452800),
    background = Color(0xFFF5F7F5),
    onBackground = Color(0xFF141D1B),
    surface = Color(0xFFF5F7F5),
    onSurface = Color(0xFF141D1B),
    surfaceVariant = Color(0xFFDCE5E1),
    onSurfaceVariant = Color(0xFF465450),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFEFF3F0),
    surfaceContainer = Color(0xFFE7EEEB),
    surfaceContainerHigh = Color(0xFFDFEAE5),
    surfaceContainerHighest = Color(0xFFD5E2DD),
    outline = Color(0xFF748480),
    outlineVariant = Color(0xFFC2D0CB),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val PixelTealDark = darkColorScheme(
    primary = Color(0xFF6EE7B7),
    onPrimary = Color(0xFF00382C),
    primaryContainer = Color(0xFF115E59),
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = Color(0xFF9CD1C5),
    onSecondary = Color(0xFF0D3730),
    secondaryContainer = Color(0xFF243C37),
    onSecondaryContainer = Color(0xFFCBE8DF),
    tertiary = Color(0xFFFCD34D),
    onTertiary = Color(0xFF3E2400),
    tertiaryContainer = Color(0xFF4D3806),
    onTertiaryContainer = Color(0xFFFDE68A),
    background = Color(0xFF101514),
    onBackground = Color(0xFFE3ECE9),
    surface = Color(0xFF101514),
    onSurface = Color(0xFFE3ECE9),
    surfaceVariant = Color(0xFF34413E),
    onSurfaceVariant = Color(0xFFA7B7B2),
    surfaceContainerLowest = Color(0xFF0B100F),
    surfaceContainerLow = Color(0xFF171D1C),
    surfaceContainer = Color(0xFF1C2321),
    surfaceContainerHigh = Color(0xFF242D2B),
    surfaceContainerHighest = Color(0xFF2E3835),
    outline = Color(0xFF798984),
    outlineVariant = Color(0xFF384542),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF731010),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun AdBlockTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> PixelTealDark
        else -> PixelTealLight
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
