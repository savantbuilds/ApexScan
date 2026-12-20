package com.apexscan.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0A0E14)
val SlateSurface = Color(0xFF131922)
val SlateCard = Color(0xFF1B2330)
val SlateBorder = Color(0xFF283446)
val EmeraldAccent = Color(0xFF10E89D)
val EmeraldDim = Color(0xFF0A4A36)
val CyanAccent = Color(0xFF38BDF8)
val DangerRed = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val ApexColorScheme = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF041F15),
    primaryContainer = EmeraldDim,
    onPrimaryContainer = EmeraldAccent,
    secondary = CyanAccent,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateCard,
    onSurfaceVariant = TextSecondary,
    error = DangerRed
)

@Composable
fun ApexScanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ApexColorScheme,
        content = content
    )
}
