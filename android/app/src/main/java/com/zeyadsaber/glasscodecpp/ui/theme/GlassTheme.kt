package com.zeyadsaber.glasscodecpp.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

data class GlassThemeSpec(
    val id: String,
    val name: String,
    val isDark: Boolean,
    val bg: Color,
    val editorBg: Color,
    val gutterBg: Color,
    val surface: Color,
    val drawerBg: Color,
    val border: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val accent: Color,
    val currentLine: Color,
    val selectionBg: Color,
    // Syntax tokens
    val syntaxKeyword: Color,
    val syntaxType: Color,
    val syntaxString: Color,
    val syntaxComment: Color,
    val syntaxNumber: Color,
    val syntaxFunction: Color,
    val syntaxPreprocessor: Color,
    val syntaxOperator: Color,
    val isFromVsix: Boolean = false
)

object GlassPalette {
    val Success = Color(0xFF22C55E)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFEF4444)
    val Info = Color(0xFF38BDF8)

    // 6 Curated Optical Liquid Glass Themes (Zero Generic Purple/Indigo, Zero Neon)
    val BuiltInThemes: List<GlassThemeSpec> = listOf(
        GlassThemeSpec(
            id = "obsidian",
            name = "Obsidian Glass",
            isDark = true,
            bg = Color(0xFF0A0D11),
            editorBg = Color(0xFF0D1117),
            gutterBg = Color(0xFF0B0F14),
            surface = Color(0xCC141A22),
            drawerBg = Color(0xF210151C),
            border = Color(0x24FFFFFF),
            textPrimary = Color(0xFFF1F5F9),
            textMuted = Color(0xFF94A3B8),
            accent = Color(0xFF38BDF8),
            currentLine = Color(0xFF161E29),
            selectionBg = Color(0x5538BDF8),
            syntaxKeyword = Color(0xFF60A5FA),
            syntaxType = Color(0xFF2DD4BF),
            syntaxString = Color(0xFF86EFAC),
            syntaxComment = Color(0xFF64748B),
            syntaxNumber = Color(0xFFFBBF24),
            syntaxFunction = Color(0xFF7DD3FC),
            syntaxPreprocessor = Color(0xFFF97316),
            syntaxOperator = Color(0xFFCBD5E1)
        ),
        GlassThemeSpec(
            id = "porcelain",
            name = "Porcelain Glass",
            isDark = false,
            bg = Color(0xFFEAF0F7),
            editorBg = Color(0xFFFBFCFE),
            gutterBg = Color(0xFFF1F5F9),
            surface = Color(0xD9FFFFFF),
            drawerBg = Color(0xF5F4F8FC),
            border = Color(0x220F172A),
            textPrimary = Color(0xFF0F172A),
            textMuted = Color(0xFF475569),
            accent = Color(0xFF0284C7),
            currentLine = Color(0xFFE8F1FA),
            selectionBg = Color(0x440284C7),
            syntaxKeyword = Color(0xFF0369A1),
            syntaxType = Color(0xFF0F766E),
            syntaxString = Color(0xFF15803D),
            syntaxComment = Color(0xFF64748B),
            syntaxNumber = Color(0xFFB45309),
            syntaxFunction = Color(0xFF1D4ED8),
            syntaxPreprocessor = Color(0xFFC2410C),
            syntaxOperator = Color(0xFF334155)
        ),
        GlassThemeSpec(
            id = "arctic",
            name = "Arctic Slate",
            isDark = true,
            bg = Color(0xFF091116),
            editorBg = Color(0xFF0C161D),
            gutterBg = Color(0xFF0A1319),
            surface = Color(0xCC12202A),
            drawerBg = Color(0xF20E1A22),
            border = Color(0x26A5F3FC),
            textPrimary = Color(0xFFECFEFF),
            textMuted = Color(0xFF88A4B3),
            accent = Color(0xFF2DD4BF),
            currentLine = Color(0xFF132530),
            selectionBg = Color(0x552DD4BF),
            syntaxKeyword = Color(0xFF38BDF8),
            syntaxType = Color(0xFF5EEAD4),
            syntaxString = Color(0xFFA7F3D0),
            syntaxComment = Color(0xFF5D7A8A),
            syntaxNumber = Color(0xFFFCD34D),
            syntaxFunction = Color(0xFF67E8F9),
            syntaxPreprocessor = Color(0xFFFB923C),
            syntaxOperator = Color(0xFFBAE6FD)
        ),
        GlassThemeSpec(
            id = "emerald",
            name = "Emerald Carbon",
            isDark = true,
            bg = Color(0xFF090F0C),
            editorBg = Color(0xFF0D1410),
            gutterBg = Color(0xFF0A110D),
            surface = Color(0xCC141F19),
            drawerBg = Color(0xF20F1813),
            border = Color(0x24A7F3D0),
            textPrimary = Color(0xFFECFDF5),
            textMuted = Color(0xFF8AA698),
            accent = Color(0xFF34D399),
            currentLine = Color(0xFF14241C),
            selectionBg = Color(0x5534D399),
            syntaxKeyword = Color(0xFF34D399),
            syntaxType = Color(0xFF6EE7B7),
            syntaxString = Color(0xFFFDE68A),
            syntaxComment = Color(0xFF5F7D6E),
            syntaxNumber = Color(0xFF7DD3FC),
            syntaxFunction = Color(0xFFA7F3D0),
            syntaxPreprocessor = Color(0xFFFB923C),
            syntaxOperator = Color(0xFFD1FAE5)
        ),
        GlassThemeSpec(
            id = "amber",
            name = "Solar Amber",
            isDark = true,
            bg = Color(0xFF120E0A),
            editorBg = Color(0xFF17120D),
            gutterBg = Color(0xFF130F0B),
            surface = Color(0xCC211912),
            drawerBg = Color(0xF21A140E),
            border = Color(0x26FDE68A),
            textPrimary = Color(0xFFFEF3C7),
            textMuted = Color(0xFFA89882),
            accent = Color(0xFFF59E0B),
            currentLine = Color(0xFF261D15),
            selectionBg = Color(0x55F59E0B),
            syntaxKeyword = Color(0xFFF59E0B),
            syntaxType = Color(0xFF38BDF8),
            syntaxString = Color(0xFF86EFAC),
            syntaxComment = Color(0xFF7A6D5D),
            syntaxNumber = Color(0xFFFDA4AF),
            syntaxFunction = Color(0xFFFCD34D),
            syntaxPreprocessor = Color(0xFFFB923C),
            syntaxOperator = Color(0xFFE7D8C3)
        ),
        GlassThemeSpec(
            id = "ivory",
            name = "Paper Ivory",
            isDark = false,
            bg = Color(0xFFF4EFE6),
            editorBg = Color(0xFFFCF9F2),
            gutterBg = Color(0xFFF2ECE0),
            surface = Color(0xD9FFFDF8),
            drawerBg = Color(0xF5F6F1E7),
            border = Color(0x22292524),
            textPrimary = Color(0xFF1C1917),
            textMuted = Color(0xFF57534E),
            accent = Color(0xFF1E40AF),
            currentLine = Color(0xFFEEE8DA),
            selectionBg = Color(0x3D1E40AF),
            syntaxKeyword = Color(0xFF1D4ED8),
            syntaxType = Color(0xFF0F766E),
            syntaxString = Color(0xFF166534),
            syntaxComment = Color(0xFF78716C),
            syntaxNumber = Color(0xFFB45309),
            syntaxFunction = Color(0xFF0369A1),
            syntaxPreprocessor = Color(0xFF9A3412),
            syntaxOperator = Color(0xFF44403C)
        )
    )

    fun resolveTheme(themeId: String, importedThemes: List<GlassThemeSpec>): GlassThemeSpec {
        return importedThemes.firstOrNull { it.id == themeId }
            ?: BuiltInThemes.firstOrNull { it.id == themeId }
            ?: BuiltInThemes.first()
    }
}

/**
 * Factory function instead of EditorColorScheme subclassing to avoid Java superclass constructor
 * calling overridden applyDefault() before Kotlin initializes subclass fields.
 */
fun createGlassSoraColorScheme(
    theme: GlassThemeSpec,
    highlightCurrentLine: Boolean = true
): EditorColorScheme {
    return object : EditorColorScheme(theme.isDark) {}.apply {
        setColor(EditorColorScheme.WHOLE_BACKGROUND, theme.editorBg.toArgb())
        setColor(EditorColorScheme.TEXT_NORMAL, theme.textPrimary.toArgb())
        setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, theme.gutterBg.toArgb())
        setColor(EditorColorScheme.LINE_NUMBER, theme.textMuted.toArgb())
        setColor(EditorColorScheme.LINE_NUMBER_CURRENT, theme.accent.toArgb())
        setColor(EditorColorScheme.LINE_DIVIDER, theme.border.toArgb())
        setColor(
            EditorColorScheme.CURRENT_LINE,
            if (highlightCurrentLine) theme.currentLine.toArgb() else theme.editorBg.toArgb()
        )
        setColor(EditorColorScheme.SELECTION_INSERT, theme.accent.toArgb())
        setColor(EditorColorScheme.SELECTION_HANDLE, theme.accent.toArgb())
        setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, theme.selectionBg.toArgb())
        setColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, theme.accent.copy(alpha = 0.28f).toArgb())

        // Syntax highlighting tokens
        setColor(EditorColorScheme.KEYWORD, theme.syntaxKeyword.toArgb())
        setColor(EditorColorScheme.IDENTIFIER_VAR, theme.syntaxType.toArgb())
        setColor(EditorColorScheme.IDENTIFIER_NAME, theme.textPrimary.toArgb())
        setColor(EditorColorScheme.LITERAL, theme.syntaxString.toArgb())
        setColor(EditorColorScheme.COMMENT, theme.syntaxComment.toArgb())
        setColor(EditorColorScheme.FUNCTION_NAME, theme.syntaxFunction.toArgb())
        setColor(EditorColorScheme.ANNOTATION, theme.syntaxPreprocessor.toArgb())
        setColor(EditorColorScheme.OPERATOR, theme.syntaxOperator.toArgb())

        // Auto-completion popup window matching Liquid Glass
        setColor(EditorColorScheme.COMPLETION_WND_BACKGROUND, theme.drawerBg.toArgb())
        setColor(EditorColorScheme.COMPLETION_WND_TEXT_PRIMARY, theme.textPrimary.toArgb())
        setColor(EditorColorScheme.COMPLETION_WND_TEXT_SECONDARY, theme.textMuted.toArgb())
        setColor(EditorColorScheme.COMPLETION_WND_ITEM_CURRENT, theme.accent.copy(alpha = 0.22f).toArgb())
        setColor(EditorColorScheme.COMPLETION_WND_CORNER, theme.border.toArgb())
        setColor(EditorColorScheme.NON_PRINTABLE_CHAR, theme.textMuted.copy(alpha = 0.45f).toArgb())
        setColor(EditorColorScheme.BLOCK_LINE, theme.border.toArgb())
        setColor(EditorColorScheme.BLOCK_LINE_CURRENT, theme.accent.copy(alpha = 0.65f).toArgb())
    }
}

@Composable
fun GlassCodeTheme(theme: GlassThemeSpec, content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !theme.isDark
            controller.isAppearanceLightNavigationBars = !theme.isDark
        }
    }

    val scheme = if (theme.isDark) {
        darkColorScheme(
            primary = theme.accent,
            background = theme.bg,
            surface = theme.surface,
            surfaceVariant = theme.drawerBg,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary,
            error = GlassPalette.Danger
        )
    } else {
        lightColorScheme(
            primary = theme.accent,
            background = theme.bg,
            surface = theme.surface,
            surfaceVariant = theme.drawerBg,
            onBackground = theme.textPrimary,
            onSurface = theme.textPrimary,
            error = GlassPalette.Danger
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
