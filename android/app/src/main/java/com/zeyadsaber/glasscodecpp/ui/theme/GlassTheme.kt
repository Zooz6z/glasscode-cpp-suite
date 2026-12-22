package com.zeyadsaber.glasscodecpp.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object GlassPalette {
    // Obsidian Dark (Graphite + Precision Cobalt-Cyan — Zero Purple)
    val DarkBg = Color(0xFF0A0D11)
    val DarkEditor = Color(0xFF0D1116)
    val DarkSurface = Color(0xCC141920)
    val DarkBorder = Color(0x22FFFFFF)
    val DarkText = Color(0xFFF1F5F9)
    val DarkMuted = Color(0xFF94A3B8)
    val AccentDark = Color(0xFF38BDF8)

    // Porcelain Light (Architectural Frosted Glass)
    val LightBg = Color(0xFFE9EFF6)
    val LightEditor = Color(0xFFFCFDFF)
    val LightSurface = Color(0xCCFFFFFF)
    val LightBorder = Color(0x220F172A)
    val LightText = Color(0xFF0F172A)
    val LightMuted = Color(0xFF475569)
    val AccentLight = Color(0xFF0284C7)

    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
}

private val ObsidianScheme = darkColorScheme(
    primary = GlassPalette.AccentDark,
    background = GlassPalette.DarkBg,
    surface = GlassPalette.DarkSurface,
    onBackground = GlassPalette.DarkText,
    onSurface = GlassPalette.DarkText,
    error = GlassPalette.Danger
)

private val PorcelainScheme = lightColorScheme(
    primary = GlassPalette.AccentLight,
    background = GlassPalette.LightBg,
    surface = GlassPalette.LightSurface,
    onBackground = GlassPalette.LightText,
    onSurface = GlassPalette.LightText,
    error = GlassPalette.Danger
)

@Composable
fun GlassCodeTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) ObsidianScheme else PorcelainScheme,
        content = content
    )
}
