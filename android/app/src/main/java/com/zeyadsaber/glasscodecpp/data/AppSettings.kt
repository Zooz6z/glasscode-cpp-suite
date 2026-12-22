package com.zeyadsaber.glasscodecpp.data

import android.content.Context

enum class ExecutionMode(val label: String, val shortLabel: String) {
    AUTO("Auto (Offline Termux → Cloud → Built-in)", "Auto"),
    OFFLINE_TERMUX("Offline Only (Termux clang++)", "Termux"),
    OFFLINE_BUILTIN("Offline Built-in (No Internet / No Termux)", "Built-in"),
    CLOUD_WANDBOX("Cloud (Wandbox GCC HEAD)", "Wandbox"),
    CLOUD_GODBOLT("Cloud (Godbolt GCC 14.2)", "Godbolt")
}

enum class EditorFontChoice(val label: String) {
    MONOSPACE("Monospace"),
    SANS("Sans-Serif"),
    SERIF("Serif")
}

data class GlassSettings(
    // Theme & UI
    val themeId: String = "obsidian",
    val glassBlurEnabled: Boolean = true,
    val landscapeSplitRatio: Float = 0.56f,
    val autoOpenFullscreenOutput: Boolean = false,
    val showSymbolBar: Boolean = true,
    val keepScreenOn: Boolean = true,
    val customSymbols: String = "{ } ( ) [ ] < > ; :: -> << >> = + - * / & | ! \" ' #include std::",

    // Editor
    val fontSizeSp: Float = 14f,
    val tabSize: Int = 4,
    val useSpaces: Boolean = true,
    val wordWrap: Boolean = false,
    val showLineNumbers: Boolean = true,
    val pinLineNumbers: Boolean = true,
    val highlightCurrentLine: Boolean = true,
    val showWhitespace: Boolean = false,
    val autoIndent: Boolean = true,
    val autoCloseBrackets: Boolean = true,
    val autoCompleteEnabled: Boolean = true,
    val autoSave: Boolean = true,
    val fontFamily: EditorFontChoice = EditorFontChoice.MONOSPACE,

    // Compiler & Offline
    val executionMode: ExecutionMode = ExecutionMode.AUTO,
    val cppStandard: String = "c++23",
    val optLevel: String = "-O2",
    val extraFlags: String = "-Wall -Wextra",
    val termuxBackgroundCapture: Boolean = true,
    val customCompilerPath: String = "",
    val executionTimeoutSec: Int = 20,

    // AI Copilot & Custom Provider
    val aiEnabled: Boolean = true,
    val aiAutoTrigger: Boolean = false,
    val aiDebounceMs: Int = 900,
    val aiProviderPreset: String = "Custom",
    val aiBaseUrl: String = "https://api.openai.com/v1",
    val aiApiKey: String = "",
    val aiModel: String = "gpt-4o-mini",
    val aiTemperature: Float = 0.15f,
    val aiMaxTokens: Int = 160,
    val aiSystemPrompt: String = "You are an expert C++23 inline code completion engine like GitHub Copilot. Return ONLY the exact raw code continuation that fits immediately at the cursor. Never include markdown fences, explanations, or repeat already-typed prefix text."
)

object SettingsRepository {
    private const val PREF_NAME = "glasscode_settings_v3"

    fun load(context: Context): GlassSettings {
        val p = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val execMode = runCatching {
            ExecutionMode.valueOf(p.getString("executionMode", ExecutionMode.AUTO.name) ?: ExecutionMode.AUTO.name)
        }.getOrDefault(ExecutionMode.AUTO)
        val font = runCatching {
            EditorFontChoice.valueOf(p.getString("fontFamily", EditorFontChoice.MONOSPACE.name) ?: EditorFontChoice.MONOSPACE.name)
        }.getOrDefault(EditorFontChoice.MONOSPACE)

        return GlassSettings(
            themeId = p.getString("themeId", "obsidian") ?: "obsidian",
            glassBlurEnabled = p.getBoolean("glassBlurEnabled", true),
            landscapeSplitRatio = p.getFloat("landscapeSplitRatio", 0.56f).coerceIn(0.35f, 0.75f),
            autoOpenFullscreenOutput = p.getBoolean("autoOpenFullscreenOutput", false),
            showSymbolBar = p.getBoolean("showSymbolBar", true),
            keepScreenOn = p.getBoolean("keepScreenOn", true),
            customSymbols = p.getString("customSymbols", GlassSettings().customSymbols) ?: GlassSettings().customSymbols,

            fontSizeSp = p.getFloat("fontSizeSp", 14f).coerceIn(10f, 26f),
            tabSize = p.getInt("tabSize", 4).coerceIn(2, 8),
            useSpaces = p.getBoolean("useSpaces", true),
            wordWrap = p.getBoolean("wordWrap", false),
            showLineNumbers = p.getBoolean("showLineNumbers", true),
            pinLineNumbers = p.getBoolean("pinLineNumbers", true),
            highlightCurrentLine = p.getBoolean("highlightCurrentLine", true),
            showWhitespace = p.getBoolean("showWhitespace", false),
            autoIndent = p.getBoolean("autoIndent", true),
            autoCloseBrackets = p.getBoolean("autoCloseBrackets", true),
            autoCompleteEnabled = p.getBoolean("autoCompleteEnabled", true),
            autoSave = p.getBoolean("autoSave", true),
            fontFamily = font,

            executionMode = execMode,
            cppStandard = p.getString("cppStandard", "c++23") ?: "c++23",
            optLevel = p.getString("optLevel", "-O2") ?: "-O2",
            extraFlags = p.getString("extraFlags", "-Wall -Wextra") ?: "-Wall -Wextra",
            termuxBackgroundCapture = p.getBoolean("termuxBackgroundCapture", true),
            customCompilerPath = p.getString("customCompilerPath", "") ?: "",
            executionTimeoutSec = p.getInt("executionTimeoutSec", 20).coerceIn(5, 60),

            aiEnabled = p.getBoolean("aiEnabled", true),
            aiAutoTrigger = p.getBoolean("aiAutoTrigger", false),
            aiDebounceMs = p.getInt("aiDebounceMs", 900).coerceIn(300, 3000),
            aiProviderPreset = p.getString("aiProviderPreset", "Custom") ?: "Custom",
            aiBaseUrl = p.getString("aiBaseUrl", "https://api.openai.com/v1") ?: "https://api.openai.com/v1",
            aiApiKey = p.getString("aiApiKey", "") ?: "",
            aiModel = p.getString("aiModel", "gpt-4o-mini") ?: "gpt-4o-mini",
            aiTemperature = p.getFloat("aiTemperature", 0.15f).coerceIn(0f, 1f),
            aiMaxTokens = p.getInt("aiMaxTokens", 160).coerceIn(32, 1024),
            aiSystemPrompt = p.getString("aiSystemPrompt", GlassSettings().aiSystemPrompt) ?: GlassSettings().aiSystemPrompt
        )
    }

    fun save(context: Context, s: GlassSettings) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit().apply {
            putString("themeId", s.themeId)
            putBoolean("glassBlurEnabled", s.glassBlurEnabled)
            putFloat("landscapeSplitRatio", s.landscapeSplitRatio)
            putBoolean("autoOpenFullscreenOutput", s.autoOpenFullscreenOutput)
            putBoolean("showSymbolBar", s.showSymbolBar)
            putBoolean("keepScreenOn", s.keepScreenOn)
            putString("customSymbols", s.customSymbols)

            putFloat("fontSizeSp", s.fontSizeSp)
            putInt("tabSize", s.tabSize)
            putBoolean("useSpaces", s.useSpaces)
            putBoolean("wordWrap", s.wordWrap)
            putBoolean("showLineNumbers", s.showLineNumbers)
            putBoolean("pinLineNumbers", s.pinLineNumbers)
            putBoolean("highlightCurrentLine", s.highlightCurrentLine)
            putBoolean("showWhitespace", s.showWhitespace)
            putBoolean("autoIndent", s.autoIndent)
            putBoolean("autoCloseBrackets", s.autoCloseBrackets)
            putBoolean("autoCompleteEnabled", s.autoCompleteEnabled)
            putBoolean("autoSave", s.autoSave)
            putString("fontFamily", s.fontFamily.name)

            putString("executionMode", s.executionMode.name)
            putString("cppStandard", s.cppStandard)
            putString("optLevel", s.optLevel)
            putString("extraFlags", s.extraFlags)
            putBoolean("termuxBackgroundCapture", s.termuxBackgroundCapture)
            putString("customCompilerPath", s.customCompilerPath)
            putInt("executionTimeoutSec", s.executionTimeoutSec)

            putBoolean("aiEnabled", s.aiEnabled)
            putBoolean("aiAutoTrigger", s.aiAutoTrigger)
            putInt("aiDebounceMs", s.aiDebounceMs)
            putString("aiProviderPreset", s.aiProviderPreset)
            putString("aiBaseUrl", s.aiBaseUrl)
            putString("aiApiKey", s.aiApiKey)
            putString("aiModel", s.aiModel)
            putFloat("aiTemperature", s.aiTemperature)
            putInt("aiMaxTokens", s.aiMaxTokens)
            putString("aiSystemPrompt", s.aiSystemPrompt)
            apply()
        }
    }
}
