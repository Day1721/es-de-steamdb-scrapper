package com.esde.steamscraper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SteamBgDark = Color(0xFF0E141B)
val SteamSurface = Color(0xFF17212C)
val SteamSurfaceHigh = Color(0xFF202F3F)
val SteamBlue = Color(0xFF66C0F4)
val SteamBlueStrong = Color(0xFF1A9FFF)
val SteamGreen = Color(0xFF5CB85C)
val SteamAmber = Color(0xFFF0AD4E)
val SteamRed = Color(0xFFE05A5A)
val SteamTextPrimary = Color(0xFFEBF2F7)
val SteamTextMuted = Color(0xFF8FA3B5)

private val SteamDarkColorScheme = darkColorScheme(
    primary = SteamBlue,
    onPrimary = Color(0xFF062032),
    primaryContainer = Color(0xFF1B3B55),
    onPrimaryContainer = Color(0xFFD2EEFF),
    secondary = SteamBlueStrong,
    onSecondary = Color(0xFF041D30),
    secondaryContainer = Color(0xFF223648),
    onSecondaryContainer = SteamTextPrimary,
    background = SteamBgDark,
    onBackground = SteamTextPrimary,
    surface = SteamSurface,
    onSurface = SteamTextPrimary,
    surfaceVariant = SteamSurfaceHigh,
    onSurfaceVariant = SteamTextMuted,
    outline = Color(0xFF33475B),
    error = SteamRed,
    onError = Color.White
)

@Composable
fun EsDeSteamScraperTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SteamDarkColorScheme,
        content = content
    )
}
