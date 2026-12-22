package com.zeyadsaber.glasscodecpp.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeyadsaber.glasscodecpp.compiler.CompileResult
import com.zeyadsaber.glasscodecpp.ui.theme.GlassPalette
import com.zeyadsaber.glasscodecpp.ui.theme.GlassThemeSpec

@Composable
fun OutputFullScreen(
    theme: GlassThemeSpec,
    activeFile: String,
    result: CompileResult?,
    isRunning: Boolean,
    stdinText: String,
    onStdinChange: (String) -> Unit,
    onRunAgain: () -> Unit,
    onClearOutput: () -> Unit,
    onSaveOutputToFile: (String) -> Unit,
    onAskAiFix: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    var fontSize by remember { mutableStateOf(13f) }
    var wordWrap by remember { mutableStateOf(true) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showStdinBox by remember { mutableStateOf(false) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    val fullText = remember(result) {
        if (result == null) "" else buildString {
            if (result.compilerDiagnostics.isNotBlank()) {
                append("=== Diagnostics ===\n").append(result.compilerDiagnostics.trimEnd()).append("\n\n")
            }
            if (result.stdout.isNotBlank()) {
                append(result.stdout)
            }
            if (result.stderr.isNotBlank()) {
                append("\n=== Stderr ===\n").append(result.stderr)
            }
        }
    }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toastMsg = "Copied $label (${text.length} chars)"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(theme.bg, theme.editorBg))
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Liquid Glass Top Header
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
                    Column {
                        Text(
                            text = "Output Console",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = theme.textPrimary
                        )
                        Text(
                            text = activeFile,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = theme.textMuted
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search Output", tint = theme.textPrimary)
                    }
                    IconButton(onClick = { showStdinBox = !showStdinBox }) {
                        Icon(
                            Icons.Rounded.Input,
                            contentDescription = "Quick Stdin",
                            tint = if (showStdinBox) theme.accent else theme.textPrimary
                        )
                    }
                    Button(
                        onClick = onRunAgain,
                        enabled = !isRunning,
                        colors = ButtonDefaults.buttonColors(containerColor = GlassPalette.Success),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isRunning) "..." else "Re-Run", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Action Toolbar Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(theme.drawerBg)
                    .border(0.5.dp, theme.border)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SmallActionChip(theme, Icons.Rounded.ContentCopy, "Copy Output") {
                    copyToClipboard("Output", result?.stdout.orEmpty().ifBlank { fullText })
                }
                SmallActionChip(theme, Icons.Rounded.CopyAll, "Copy All") {
                    copyToClipboard("Full Console", fullText)
                }
                SmallActionChip(theme, Icons.Rounded.Share, "Share") {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "GlassCode C++ Output ($activeFile)")
                        putExtra(Intent.EXTRA_TEXT, fullText)
                    }
                    context.startActivity(Intent.createChooser(shareIntent, "Share Output"))
                }
                SmallActionChip(theme, Icons.Rounded.Save, "Save .txt") {
                    if (fullText.isNotBlank()) {
                        onSaveOutputToFile(fullText)
                        toastMsg = "Saved to output.txt"
                    }
                }
                SmallActionChip(theme, Icons.Rounded.WrapText, if (wordWrap) "Wrap: ON" else "Wrap: OFF") {
                    wordWrap = !wordWrap
                }
                SmallActionChip(theme, Icons.Rounded.TextDecrease, "A-") {
                    fontSize = (fontSize - 1f).coerceAtLeast(9f)
                }
                SmallActionChip(theme, Icons.Rounded.TextIncrease, "A+") {
                    fontSize = (fontSize + 1f).coerceAtMost(24f)
                }
                SmallActionChip(theme, Icons.Rounded.DeleteSweep, "Clear") {
                    onClearOutput()
                }
                if (result != null && (result.exitCode != 0 || result.compilerDiagnostics.isNotBlank())) {
                    SmallActionChip(theme, Icons.Rounded.AutoAwesome, "AI Fix Error", highlight = true) {
                        onAskAiFix()
                    }
                }
            }

            if (toastMsg != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(theme.accent.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(toastMsg.orEmpty(), fontSize = 12.sp, color = theme.accent, fontWeight = FontWeight.Medium)
                    TextButton(onClick = { toastMsg = null }, contentPadding = PaddingValues(0.dp)) {
                        Text("OK", fontSize = 11.sp, color = theme.accent)
                    }
                }
            }

            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    placeholder = { Text("Filter / search output lines...", fontSize = 12.sp) },
                    singleLine = true,
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    }
                )
            }

            if (showStdinBox) {
                OutlinedTextField(
                    value = stdinText,
                    onValueChange = onStdinChange,
                    modifier = Modifier.fillMaxWidth().height(92.dp).padding(horizontal = 10.dp, vertical = 4.dp),
                    label = { Text("stdin (input for std::cin)", fontSize = 11.sp) },
                    textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                )
            }

            // Status Summary Badge
            if (result != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(theme.surface)
                        .border(0.5.dp, theme.border, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = result.engineName,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = theme.accent
                    )
                    Text(
                        text = "Exit ${result.exitCode} • ${result.elapsedMs} ms • ${result.stdout.lines().size} lines",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (result.exitCode == 0) GlassPalette.Success else GlassPalette.Danger
                    )
                }
            }

            // Main Scrollable Selectable Output Body
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()
            val bodyMod = if (wordWrap) {
                Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll).padding(14.dp)
            } else {
                Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll).horizontalScroll(hScroll).padding(14.dp)
            }

            SelectionContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier = bodyMod) {
                    if (isRunning) {
                        Text(
                            "Compiling & running $activeFile...",
                            color = theme.accent,
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp
                        )
                    } else if (result == null) {
                        Text(
                            "No output yet. Tap Re-Run to execute your C++ program.",
                            color = theme.textMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSize.sp
                        )
                    } else {
                        val filterActive = searchQuery.isNotBlank()
                        fun filterLines(src: String): String {
                            if (!filterActive) return src
                            return src.lines().filter { it.contains(searchQuery, ignoreCase = true) }.joinToString("\n")
                        }

                        if (result.compilerDiagnostics.isNotBlank()) {
                            Text("COMPILER DIAGNOSTICS", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GlassPalette.Warning)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = filterLines(result.compilerDiagnostics),
                                color = GlassPalette.Warning,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSize.sp
                            )
                            Spacer(Modifier.height(12.dp))
                        }

                        if (result.stdout.isNotBlank()) {
                            Text(
                                text = filterLines(result.stdout),
                                color = theme.textPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSize.sp,
                                lineHeight = (fontSize * 1.45f).sp
                            )
                        } else if (result.exitCode == 0 && result.stderr.isBlank()) {
                            Text("(Program exited with 0 and produced empty stdout)", color = theme.textMuted, fontFamily = FontFamily.Monospace, fontSize = fontSize.sp)
                        }

                        if (result.stderr.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            Text("STDERR", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = GlassPalette.Danger)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = filterLines(result.stderr),
                                color = GlassPalette.Danger,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSize.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallActionChip(
    theme: GlassThemeSpec,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) theme.accent.copy(alpha = 0.22f) else theme.surface,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, if (highlight) theme.accent else theme.border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (highlight) theme.accent else theme.textPrimary)
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (highlight) theme.accent else theme.textPrimary)
        }
    }
}
