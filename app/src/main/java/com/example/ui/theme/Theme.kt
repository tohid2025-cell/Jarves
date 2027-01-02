package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val JarvisDarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = BgObsidian,
    primaryContainer = CyanDeep.copy(alpha = 0.30f),
    onPrimaryContainer = CyanPulse,
    secondary = VioletAccent,
    onSecondary = BgObsidian,
    secondaryContainer = VioletAccent.copy(alpha = 0.22f),
    onSecondaryContainer = VioletAccent,
    tertiary = SkyAccent,
    onTertiary = BgObsidian,
    background = BgObsidian,
    onBackground = TextPrimary,
    surface = SurfaceNavy,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLow = SurfaceNavy,
    surfaceContainer = SurfaceCard,
    surfaceContainerHigh = SurfaceElevated,
    outline = BorderSubtle,
    outlineVariant = BorderSubtle.copy(alpha = 0.6f),
    error = RoseAlert,
    onError = Color(0xFF1F060B)
)

@Composable
fun JarvisTheme(
    isBengali: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = if (isBengali) JarvisBengaliTypography else JarvisTypography,
        content = content
    )
}
