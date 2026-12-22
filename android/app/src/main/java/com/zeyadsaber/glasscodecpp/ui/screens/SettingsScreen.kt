package com.zeyadsaber.glasscodecpp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeyadsaber.glasscodecpp.ai.AiCopilotEngine
import com.zeyadsaber.glasscodecpp.data.EditorFontChoice
import com.zeyadsaber.glasscodecpp.data.ExecutionMode
import com.zeyadsaber.glasscodecpp.data.GlassSettings
import com.zeyadsaber.glasscodecpp.extensions.InstalledVsixExtension
import com.zeyadsaber.glasscodecpp.ui.theme.GlassPalette
import com.zeyadsaber.glasscodecpp.ui.theme.GlassThemeSpec
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    theme: GlassThemeSpec,
    settings: GlassSettings,
    allThemes: List<GlassThemeSpec>,
    installedExtensions: List<InstalledVsixExtension>,
    onUpdateSettings: (GlassSettings) -> Unit,
    onPickVsixFile: () -> Unit,
    onToggleExtension: (String, Boolean) -> Unit,
    onDeleteExtension: (String) -> Unit,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(0) }
    var showApiKey by remember { mutableStateOf(false) }
    var aiTestResult by remember { mutableStateOf<String?>(null) }
    var aiTesting by remember { mutableStateOf(false) }

    val tabs = listOf("Editor", "Compiler", "AI Copilot", "Themes", "VSIX")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.surface)
                    .border(0.5.dp, theme.border)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = theme.textPrimary)
                    }
                    Text("GlassCode Settings", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = theme.textPrimary)
                }
                Text("v3.0 Pro", fontSize = 11.sp, color = theme.accent, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
            }

            // Tab Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.drawerBg)
                    .border(0.5.dp, theme.border)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    val selected = activeTab == idx
                    Surface(
                        onClick = { activeTab = idx },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) theme.accent.copy(alpha = 0.20f) else theme.surface,
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, if (selected) theme.accent else theme.border)
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) theme.accent else theme.textMuted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Tab Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    0 -> {
                        SectionTitle(theme, "Editor Appearance & Behavior")
                        SliderSettingRow(
                            theme = theme,
                            title = "Editor Font Size",
                            valueLabel = "${settings.fontSizeSp.toInt()} sp",
                            value = settings.fontSizeSp,
                            range = 10f..26f,
                            onChange = { onUpdateSettings(settings.copy(fontSizeSp = it)) }
                        )
                        SliderSettingRow(
                            theme = theme,
                            title = "Tab Size",
                            valueLabel = "${settings.tabSize} spaces",
                            value = settings.tabSize.toFloat(),
                            range = 2f..8f,
                            onChange = { onUpdateSettings(settings.copy(tabSize = it.toInt())) }
                        )
                        SliderSettingRow(
                            theme = theme,
                            title = "Landscape Split Ratio (Editor %)",
                            valueLabel = "${(settings.landscapeSplitRatio * 100).toInt()}%",
                            value = settings.landscapeSplitRatio,
                            range = 0.35f..0.75f,
                            onChange = { onUpdateSettings(settings.copy(landscapeSplitRatio = it)) }
                        )

                        ChoiceRow(
                            theme = theme,
                            title = "Font Family",
                            options = EditorFontChoice.entries.map { it.label },
                            selected = settings.fontFamily.label,
                            onSelect = { lbl ->
                                val f = EditorFontChoice.entries.first { it.label == lbl }
                                onUpdateSettings(settings.copy(fontFamily = f))
                            }
                        )

                        ToggleRow(theme, "Auto-Complete (Offline C++ & VSIX)", settings.autoCompleteEnabled) {
                            onUpdateSettings(settings.copy(autoCompleteEnabled = it))
                        }
                        ToggleRow(theme, "Word Wrap", settings.wordWrap) {
                            onUpdateSettings(settings.copy(wordWrap = it))
                        }
                        ToggleRow(theme, "Show Line Numbers", settings.showLineNumbers) {
                            onUpdateSettings(settings.copy(showLineNumbers = it))
                        }
                        ToggleRow(theme, "Pin Line Numbers on Scroll", settings.pinLineNumbers) {
                            onUpdateSettings(settings.copy(pinLineNumbers = it))
                        }
                        ToggleRow(theme, "Highlight Active Line", settings.highlightCurrentLine) {
                            onUpdateSettings(settings.copy(highlightCurrentLine = it))
                        }
                        ToggleRow(theme, "Show Whitespace Characters", settings.showWhitespace) {
                            onUpdateSettings(settings.copy(showWhitespace = it))
                        }
                        ToggleRow(theme, "Auto-Indent & Smart Braces", settings.autoIndent) {
                            onUpdateSettings(settings.copy(autoIndent = it))
                        }
                        ToggleRow(theme, "Auto-Save Files to Disk", settings.autoSave) {
                            onUpdateSettings(settings.copy(autoSave = it))
                        }
                        ToggleRow(theme, "Show Quick Symbol Bar", settings.showSymbolBar) {
                            onUpdateSettings(settings.copy(showSymbolBar = it))
                        }
                        ToggleRow(theme, "Auto-Open Full-Screen Output on Run", settings.autoOpenFullscreenOutput) {
                            onUpdateSettings(settings.copy(autoOpenFullscreenOutput = it))
                        }
                        ToggleRow(theme, "Keep Screen On While Coding", settings.keepScreenOn) {
                            onUpdateSettings(settings.copy(keepScreenOn = it))
                        }
                        ToggleRow(theme, "Liquid Glass Blur Effects (Haze)", settings.glassBlurEnabled) {
                            onUpdateSettings(settings.copy(glassBlurEnabled = it))
                        }
                    }

                    1 -> {
                        SectionTitle(theme, "Execution Engine & Offline Mode")
                        ExecutionMode.entries.forEach { mode ->
                            val sel = settings.executionMode == mode
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (sel) theme.accent.copy(alpha = 0.16f) else theme.surface)
                                    .border(0.5.dp, if (sel) theme.accent else theme.border, RoundedCornerShape(10.dp))
                                    .clickable { onUpdateSettings(settings.copy(executionMode = mode)) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = sel, onClick = { onUpdateSettings(settings.copy(executionMode = mode)) })
                                Spacer(Modifier.width(8.dp))
                                Text(mode.label, fontSize = 13.sp, color = theme.textPrimary)
                            }
                        }

                        ToggleRow(theme, "Capture Termux Offline Output inside App", settings.termuxBackgroundCapture) {
                            onUpdateSettings(settings.copy(termuxBackgroundCapture = it))
                        }

                        ChoiceRow(
                            theme = theme,
                            title = "C++ Standard",
                            options = listOf("c++23", "c++20", "c++17", "c++14", "c++11"),
                            selected = settings.cppStandard,
                            onSelect = { onUpdateSettings(settings.copy(cppStandard = it)) }
                        )
                        ChoiceRow(
                            theme = theme,
                            title = "Optimization Level",
                            options = listOf("-O0", "-O1", "-O2", "-O3", "-Ofast"),
                            selected = settings.optLevel,
                            onSelect = { onUpdateSettings(settings.copy(optLevel = it)) }
                        )

                        OutlinedTextField(
                            value = settings.extraFlags,
                            onValueChange = { onUpdateSettings(settings.copy(extraFlags = it)) },
                            label = { Text("Extra Compiler Flags") },
                            placeholder = { Text("-Wall -Wextra -DLOCAL") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = settings.customCompilerPath,
                            onValueChange = { onUpdateSettings(settings.copy(customCompilerPath = it)) },
                            label = { Text("Custom Local Compiler Path (Optional)") },
                            placeholder = { Text("/data/data/com.termux/files/usr/bin/clang++") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        SliderSettingRow(
                            theme = theme,
                            title = "Execution Timeout",
                            valueLabel = "${settings.executionTimeoutSec}s",
                            value = settings.executionTimeoutSec.toFloat(),
                            range = 5f..60f,
                            onChange = { onUpdateSettings(settings.copy(executionTimeoutSec = it.toInt())) }
                        )
                    }

                    2 -> {
                        SectionTitle(theme, "AI Copilot Inline Ghost-Text (Tab to Accept)")
                        ToggleRow(theme, "Enable AI Copilot", settings.aiEnabled) {
                            onUpdateSettings(settings.copy(aiEnabled = it))
                        }
                        ToggleRow(theme, "Auto-Trigger While Typing (Debounced)", settings.aiAutoTrigger) {
                            onUpdateSettings(settings.copy(aiAutoTrigger = it))
                        }
                        SliderSettingRow(
                            theme = theme,
                            title = "Auto-Trigger Delay",
                            valueLabel = "${settings.aiDebounceMs} ms",
                            value = settings.aiDebounceMs.toFloat(),
                            range = 300f..3000f,
                            onChange = { onUpdateSettings(settings.copy(aiDebounceMs = it.toInt())) }
                        )

                        SectionTitle(theme, "Custom AI Provider (OpenAI-Compatible)")
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AiCopilotEngine.PRESETS.forEach { preset ->
                                val active = settings.aiProviderPreset == preset.name
                                FilterChip(
                                    selected = active,
                                    onClick = {
                                        onUpdateSettings(
                                            settings.copy(
                                                aiProviderPreset = preset.name,
                                                aiBaseUrl = preset.baseUrl,
                                                aiModel = preset.defaultModel
                                            )
                                        )
                                    },
                                    label = { Text(preset.name, fontSize = 11.sp) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = settings.aiBaseUrl,
                            onValueChange = { onUpdateSettings(settings.copy(aiBaseUrl = it)) },
                            label = { Text("Base URL (OpenAI / Custom Provider)") },
                            placeholder = { Text("https://your-provider.com/v1") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        OutlinedTextField(
                            value = settings.aiApiKey,
                            onValueChange = { onUpdateSettings(settings.copy(aiApiKey = it)) },
                            label = { Text("API Key") },
                            placeholder = { Text("sk-...") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                    Icon(
                                        if (showApiKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle API Key"
                                    )
                                }
                            }
                        )

                        OutlinedTextField(
                            value = settings.aiModel,
                            onValueChange = { onUpdateSettings(settings.copy(aiModel = it)) },
                            label = { Text("Model ID") },
                            placeholder = { Text("deepseek-coder / gpt-4o-mini / custom-model") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        SliderSettingRow(
                            theme = theme,
                            title = "Temperature",
                            valueLabel = String.format("%.2f", settings.aiTemperature),
                            value = settings.aiTemperature,
                            range = 0f..1f,
                            onChange = { onUpdateSettings(settings.copy(aiTemperature = it)) }
                        )

                        SliderSettingRow(
                            theme = theme,
                            title = "Max Completion Tokens",
                            valueLabel = "${settings.aiMaxTokens}",
                            value = settings.aiMaxTokens.toFloat(),
                            range = 32f..512f,
                            onChange = { onUpdateSettings(settings.copy(aiMaxTokens = it.toInt())) }
                        )

                        Button(
                            onClick = {
                                if (aiTesting) return@Button
                                aiTesting = true
                                aiTestResult = "Testing connection..."
                                scope.launch {
                                    val r = AiCopilotEngine.testConnection(settings)
                                    aiTestResult = r.getOrElse { "Error: ${it.message}" }
                                    aiTesting = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.WifiTethering, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (aiTesting) "Testing..." else "Test Custom AI Provider Connection")
                        }

                        if (aiTestResult != null) {
                            Text(
                                text = aiTestResult.orEmpty(),
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                color = if (aiTestResult!!.startsWith("Connected")) GlassPalette.Success else GlassPalette.Danger
                            )
                        }
                    }

                    3 -> {
                        SectionTitle(theme, "Optical Liquid Glass & Imported .vsix Themes")
                        allThemes.forEach { t ->
                            val selected = settings.themeId == t.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) theme.accent.copy(alpha = 0.16f) else theme.surface)
                                    .border(1.dp, if (selected) theme.accent else theme.border, RoundedCornerShape(12.dp))
                                    .clickable { onUpdateSettings(settings.copy(themeId = t.id)) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(t.editorBg).border(1.dp, theme.border, CircleShape))
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(t.accent))
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(t.syntaxKeyword))
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(t.syntaxString))
                                    }
                                    Column {
                                        Text(t.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = theme.textPrimary)
                                        Text(
                                            if (t.isDark) "Dark Mode" else "Light Mode",
                                            fontSize = 11.sp,
                                            color = theme.textMuted
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Active", tint = theme.accent)
                                }
                            }
                        }
                    }

                    4 -> {
                        SectionTitle(theme, "VS Code Extensions (.vsix) Manager")
                        Text(
                            text = "Install real .vsix packages directly from your phone storage. Color Themes & Code Snippets activate immediately inside Sora Editor. Note: Node.js desktop-only JS extensions require the Windows VSCodium edition.",
                            fontSize = 12.sp,
                            color = theme.textMuted
                        )
                        Button(
                            onClick = onPickVsixFile,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.Extension, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Import .vsix Extension from Storage")
                        }

                        if (installedExtensions.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(theme.surface)
                                    .border(0.5.dp, theme.border, RoundedCornerShape(12.dp))
                                    .padding(18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("No .vsix extensions installed yet.", fontSize = 13.sp, color = theme.textMuted)
                            }
                        } else {
                            installedExtensions.forEach { ext ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(theme.surface)
                                        .border(0.5.dp, theme.border, RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(ext.displayName, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = theme.textPrimary)
                                            Text("${ext.publisher} • v${ext.version}", fontSize = 11.sp, color = theme.textMuted)
                                        }
                                        Switch(checked = ext.enabled, onCheckedChange = { onToggleExtension(ext.id, it) })
                                        IconButton(onClick = { onDeleteExtension(ext.id) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Uninstall", tint = GlassPalette.Danger)
                                        }
                                    }
                                    if (ext.description.isNotBlank()) {
                                        Text(ext.description, fontSize = 12.sp, color = theme.textMuted)
                                    }
                                    Text(
                                        "Themes: ${ext.themeCount} • Snippets: ${ext.snippetCount} • Grammars: ${ext.grammarCount}" +
                                            if (ext.hasNodeRuntimeMain) " • (Contains Node.js desktop code)" else "",
                                        fontSize = 11.sp,
                                        color = theme.accent,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(theme: GlassThemeSpec, text: String) {
    Text(text, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = theme.accent)
}

@Composable
private fun ToggleRow(theme: GlassThemeSpec, title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(theme.surface)
            .border(0.5.dp, theme.border, RoundedCornerShape(10.dp))
            .clickable { onChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 13.sp, color = theme.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SliderSettingRow(
    theme: GlassThemeSpec,
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(theme.surface)
            .border(0.5.dp, theme.border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, fontSize = 13.sp, color = theme.textPrimary)
            Text(valueLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = theme.accent, fontFamily = FontFamily.Monospace)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun ChoiceRow(
    theme: GlassThemeSpec,
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = theme.textMuted)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { opt ->
                FilterChip(
                    selected = opt == selected,
                    onClick = { onSelect(opt) },
                    label = { Text(opt, fontSize = 12.sp) }
                )
            }
        }
    }
}
