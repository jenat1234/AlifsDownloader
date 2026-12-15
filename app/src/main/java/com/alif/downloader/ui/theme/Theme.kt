package com.alif.downloader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SnaptubeRed = Color(0xFFFF2E54)
val SnaptubeYellow = Color(0xFFFFC107)
val SuccessGreen = Color(0xFF10B981)

// Light palette (matching classic Snaptube My Files & Me)
val LightBg = Color(0xFFFFFFFF)
val LightSurface = Color(0xFFF4F5F7)
val LightCard = Color(0xFFEBECEF)
val LightTextPrimary = Color(0xFF111827)
val LightTextSecondary = Color(0xFF6B7280)

// Dark palette
val DarkBg = Color(0xFF0D0E14)
val DarkSurface = Color(0xFF171923)
val DarkCard = Color(0xFF212433)
val DarkTextPrimary = Color(0xFFF5F6FA)
val DarkTextSecondary = Color(0xFF9CA3AF)

private val AlifLightColorScheme = lightColorScheme(
    primary = SnaptubeRed,
    secondary = SnaptubeYellow,
    background = LightBg,
    surface = LightSurface,
    surfaceVariant = LightCard,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = LightTextPrimary,
    onSurface = LightTextPrimary,
    onSurfaceVariant = LightTextSecondary
)

private val AlifDarkColorScheme = darkColorScheme(
    primary = SnaptubeRed,
    secondary = SnaptubeYellow,
    background = DarkBg,
    surface = DarkSurface,
    surfaceVariant = DarkCard,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = DarkTextPrimary,
    onSurface = DarkTextPrimary,
    onSurfaceVariant = DarkTextSecondary
)

@Composable
fun AlifsDownloaderTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) AlifDarkColorScheme else AlifLightColorScheme,
        content = content
    )
}
