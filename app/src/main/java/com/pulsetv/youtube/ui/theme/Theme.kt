package com.pulsetv.youtube.ui.theme

import androidx.compose.runtime.Composable
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

private val PulseDarkColorScheme = darkColorScheme(
    primary = PulseColors.Accent,
    onPrimary = PulseColors.Background,
    primaryContainer = PulseColors.AccentContainer,
    onPrimaryContainer = PulseColors.TextPrimary,
    secondary = PulseColors.AccentSoft,
    onSecondary = PulseColors.Background,
    background = PulseColors.Background,
    onBackground = PulseColors.TextPrimary,
    surface = PulseColors.Surface,
    onSurface = PulseColors.TextPrimary,
    surfaceVariant = PulseColors.SurfaceElevated,
    onSurfaceVariant = PulseColors.TextSecondary,
    border = PulseColors.GlassBorder,
    error = PulseColors.LiveCrimson,
    onError = PulseColors.TextPrimary,
)

@Composable
fun PulseYtTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PulseDarkColorScheme,
        typography = PulseTypography,
        content = content,
    )
}
