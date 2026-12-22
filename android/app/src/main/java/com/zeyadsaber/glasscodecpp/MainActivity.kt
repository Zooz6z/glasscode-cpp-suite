package com.zeyadsaber.glasscodecpp

import android.graphics.Typeface
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.zeyadsaber.glasscodecpp.compiler.CompileResult
import com.zeyadsaber.glasscodecpp.compiler.CppCompilerEngine
import com.zeyadsaber.glasscodecpp.compiler.TermuxBridge
import com.zeyadsaber.glasscodecpp.ui.theme.GlassCodeTheme
import com.zeyadsaber.glasscodecpp.ui.theme.GlassPalette
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import io.github.rosemoe.sora.widget.CodeEditor
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var isDark by remember { mutableStateOf(true) }
            GlassCodeTheme(darkTheme = isDark) {
                GlassCodeMobileIde(
                    isDark = isDark,
                    onToggleTheme = { isDark = !isDark }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassCodeMobileIde(isDark: Boolean, onToggleTheme: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val hazeState = remember { HazeState() }

    val files = remember {
        mutableStateMapOf(
            "main.cpp" to """#include <iostream>
#include <vector>
#include <algorithm>
#include "math_utils.hpp"

using namespace std;

int main() {
    ios::sync_with_stdio(false);
    cin.tie(nullptr);

    int n;
    if (!(cin >> n)) return 0;
    vector<long long> a(n);
    for (auto &x : a) cin >> x;
    sort(a.begin(), a.end());

    cout << "Sorted: ";
    for (int i = 0; i < n; ++i) cout << a[i] << (i + 1 == n ? "\n" : " ");
    cout << "Sum: " << MathUtils::sum(a) << "\n";
    return 0;
}
""",
            "math_utils.hpp" to """#pragma once
#include <vector>

namespace MathUtils {
    inline long long sum(const std::vector<long long>& v) {
        long long s = 0;
        for (long long x : v) s += x;
        return s;
    }
}
"""
        )
    }

    var activeFile by remember { mutableStateOf("main.cpp") }
    var stdinText by remember { mutableStateOf("5\n12 7 25 3 19") }
    var activeBottomTab by remember { mutableStateOf(0) } // 0=Output, 1=Stdin, 2=Termux
    var isRunning by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<CompileResult?>(null) }
    var termuxStatus by remember { mutableStateOf("Ready for offline ARM64 clang++ via Termux") }
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileName by remember { mutableStateOf("") }

    val bgColor = if (isDark) GlassPalette.DarkBg else GlassPalette.LightBg
    val borderColor = if (isDark) GlassPalette.DarkBorder else GlassPalette.LightBorder
    val accent = if (isDark) GlassPalette.AccentDark else GlassPalette.AccentLight
    val textPrimary = if (isDark) GlassPalette.DarkText else GlassPalette.LightText
    val textMuted = if (isDark) GlassPalette.DarkMuted else GlassPalette.LightMuted
    val glassStyle = if (isDark) HazeMaterials.ultraThin(GlassPalette.DarkSurface) else HazeMaterials.ultraThin(GlassPalette.LightSurface)

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = if (isDark) Color(0xF011161D) else Color(0xF0F4F7FB),
                modifier = Modifier.width(270.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("EXPLORER", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textMuted)
                        IconButton(onClick = { showNewFileDialog = true }) {
                            Icon(Icons.Rounded.NoteAdd, contentDescription = "New File", tint = accent)
                        }
                    }
                    HorizontalDivider(color = borderColor)
                    Spacer(Modifier.height(8.dp))
                    files.keys.sorted().forEach { name ->
                        val selected = name == activeFile
                        val isHeader = name.endsWith(".hpp") || name.endsWith(".h")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) accent.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable {
                                    editorRef?.let { files[activeFile] = it.text.toString() }
                                    activeFile = name
                                    editorRef?.setText(files[name].orEmpty())
                                    scope.launch { drawerState.close() }
                                }
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isHeader) Icons.Rounded.Description else Icons.Rounded.Code,
                                contentDescription = null,
                                tint = if (isHeader) GlassPalette.Warning else accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(name, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = textPrimary)
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.10f), bgColor)
                    )
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Liquid Glass Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .hazeEffect(state = hazeState, style = glassStyle)
                        .border(0.5.dp, borderColor)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Explorer", tint = textPrimary)
                        }
                        Text(
                            text = activeFile,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = textPrimary
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(onClick = onToggleTheme) {
                            Icon(
                                imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Theme",
                                tint = textPrimary
                            )
                        }
                        Button(
                            onClick = {
                                if (isRunning) return@Button
                                editorRef?.let { files[activeFile] = it.text.toString() }
                                isRunning = true
                                activeBottomTab = 0
                                scope.launch {
                                    lastResult = CppCompilerEngine.compileAndRun(
                                        files = files.toMap(),
                                        activeFile = activeFile,
                                        stdinText = stdinText
                                    )
                                    isRunning = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = GlassPalette.Success),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (isRunning) "..." else "Run", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }

                // Sora Code Editor (Main Surface)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState)
                ) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            CodeEditor(ctx).apply {
                                typefaceText = Typeface.MONOSPACE
                                typefaceLineNumber = Typeface.MONOSPACE
                                setTextSize(14f)
                                setText(files[activeFile].orEmpty())
                                editorRef = this
                            }
                        },
                        update = { editor ->
                            editorRef = editor
                        }
                    )
                }

                // Quick C++ Mobile Symbol Bar
                val symbols = listOf("{", "}", "(", ")", "<", ">", ";", "::", "->", "<<", ">>", "#include ", "    ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .hazeEffect(state = hazeState, style = glassStyle)
                        .border(0.5.dp, borderColor)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    symbols.forEach { sym ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.12f),
                            modifier = Modifier.clickable {
                                editorRef?.insertText(sym, sym.length)
                            }
                        ) {
                            Text(
                                text = if (sym == "    ") "TAB" else sym.trim(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = textPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Bottom Liquid Glass Output / Stdin / Termux Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .hazeEffect(state = hazeState, style = glassStyle)
                        .border(0.5.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        listOf("OUTPUT", "INPUT (stdin)", "TERMUX OFFLINE").forEachIndexed { idx, title ->
                            Text(
                                text = title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (activeBottomTab == idx) accent else textMuted,
                                modifier = Modifier.clickable { activeBottomTab = idx }.padding(vertical = 4.dp)
                            )
                        }
                    }
                    HorizontalDivider(color = borderColor)

                    when (activeBottomTab) {
                        0 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp)
                            ) {
                                val res = lastResult
                                if (isRunning) {
                                    Text("Compiling C++23 (-O2 -Wall -Wextra)...", color = accent, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                } else if (res == null) {
                                    Text("Tap Run to compile & execute C++23.", color = textMuted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                } else {
                                    Text(
                                        "${res.engineName} • Exit ${res.exitCode} • ${res.elapsedMs} ms",
                                        color = if (res.exitCode == 0) GlassPalette.Success else GlassPalette.Danger,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    if (res.compilerDiagnostics.isNotBlank()) {
                                        Text(res.compilerDiagnostics, color = GlassPalette.Warning, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                        Spacer(Modifier.height(6.dp))
                                    }
                                    if (res.stdout.isNotBlank()) {
                                        Text(res.stdout, color = textPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
                                    }
                                    if (res.stderr.isNotBlank()) {
                                        Text(res.stderr, color = GlassPalette.Danger, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        1 -> {
                            OutlinedTextField(
                                value = stdinText,
                                onValueChange = { stdinText = it },
                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                                placeholder = { Text("Enter stdin for std::cin...") }
                            )
                        }
                        2 -> {
                            Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(termuxStatus, fontSize = 12.sp, color = textPrimary)
                                Text("Setup once in Termux: pkg install clang cmake ninja", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = textMuted)
                                Button(
                                    onClick = {
                                        editorRef?.let { files[activeFile] = it.text.toString() }
                                        val r = TermuxBridge.runOfflineInTermux(context, files.toMap(), activeFile)
                                        termuxStatus = r.getOrElse { "Install Termux & allow external apps in ~/.termux/termux.properties (${it.message})" }
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Compile & Run Offline in Termux")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("New C++ / Header File") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    placeholder = { Text("graph.hpp") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newFileName.trim()
                    if (clean.isNotEmpty()) {
                        val finalName = if (clean.contains(".")) clean else "$clean.hpp"
                        files[finalName] = if (finalName.endsWith(".hpp")) "#pragma once\n" else "#include <iostream>\nint main() { return 0; }\n"
                        activeFile = finalName
                        editorRef?.setText(files[finalName].orEmpty())
                    }
                    newFileName = ""
                    showNewFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }
}
