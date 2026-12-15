package com.alif.downloader.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SnaptubeRed = Color(0xFFFF2E54)
val SnaptubeYellow = Color(0xFFFFC107)
val DarkBg = Color(0xFF0D0E14)
val DarkSurface = Color(0xFF171923)
val DarkCard = Color(0xFF212433)
val TextPrimary = Color(0xFFF5F6FA)
val TextSecondary = Color(0xFF9CA3AF)
val SuccessGreen = Color(0xFF10B981)

private val AlifColorScheme = darkColorScheme(
    primary = SnaptubeRed,
    secondary = SnaptubeYellow,
    background = DarkBg,
    surface = DarkSurface,
    surfaceVariant = DarkCard,
    onPrimary = Color.White,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary
)

@Composable
fun AlifsDownloaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AlifColorScheme,
        content = content
    )
}
