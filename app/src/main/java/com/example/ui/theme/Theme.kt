package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

private val StudioDarkColorScheme = darkColorScheme(
    primary = CinemaCrimson,
    onPrimary = CinemaOnCrimson,
    primaryContainer = CinemaCrimsonContainer,
    onPrimaryContainer = InkPrimary,
    secondary = TelemetryCyan,
    onSecondary = StudioObsidian,
    secondaryContainer = TelemetryCyanContainer,
    onSecondaryContainer = TelemetryCyan,
    tertiary = TurboAmber,
    onTertiary = StudioObsidian,
    tertiaryContainer = TurboAmberContainer,
    onTertiaryContainer = TurboAmber,
    background = StudioObsidian,
    onBackground = InkPrimary,
    surface = StudioSurface,
    onSurface = InkPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = StudioObsidian,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHighest,
    outline = StudioBorder,
    outlineVariant = StudioSurfaceHighest,
    error = ErrorRose,
    onError = StudioObsidian,
    errorContainer = ErrorRoseContainer,
    onErrorContainer = InkPrimary
)

private val StudioLightColorScheme = lightColorScheme(
    primary = LightCrimson,
    onPrimary = LightSurface,
    primaryContainer = LightCrimsonContainer,
    onPrimaryContainer = LightInk,
    secondary = LightCyan,
    onSecondary = LightSurface,
    secondaryContainer = LightCyanContainer,
    onSecondaryContainer = LightInk,
    tertiary = TurboAmber,
    onTertiary = LightInk,
    background = LightCanvas,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightInkSecondary
)

val StudioShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun Html2Mp4StudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) StudioDarkColorScheme else StudioLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
