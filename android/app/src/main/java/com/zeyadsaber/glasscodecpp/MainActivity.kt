package com.zeyadsaber.glasscodecpp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.zeyadsaber.glasscodecpp.ai.AiAction
import com.zeyadsaber.glasscodecpp.ai.AiCopilotEngine
import com.zeyadsaber.glasscodecpp.compiler.CompileResult
import com.zeyadsaber.glasscodecpp.compiler.CppCompilerEngine
import com.zeyadsaber.glasscodecpp.compiler.OfflineCppEngine
import com.zeyadsaber.glasscodecpp.compiler.TermuxBridge
import com.zeyadsaber.glasscodecpp.data.*
import com.zeyadsaber.glasscodecpp.editor.CppGlassLanguage
import com.zeyadsaber.glasscodecpp.extensions.InstalledVsixExtension
import com.zeyadsaber.glasscodecpp.extensions.VsixExtensionManager
import com.zeyadsaber.glasscodecpp.extensions.VsixSnippet
import com.zeyadsaber.glasscodecpp.ui.screens.OutputFullScreen
import com.zeyadsaber.glasscodecpp.ui.screens.SettingsScreen
import com.zeyadsaber.glasscodecpp.ui.theme.GlassCodeTheme
import com.zeyadsaber.glasscodecpp.ui.theme.GlassPalette
import com.zeyadsaber.glasscodecpp.ui.theme.createGlassSoraColorScheme
import com.zeyadsaber.glasscodecpp.ui.theme.GlassThemeSpec
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var settings by remember { mutableStateOf(SettingsRepository.load(this)) }
            var importedThemes by remember { mutableStateOf(VsixExtensionManager.loadImportedThemes(this)) }
            var importedSnippets by remember { mutableStateOf(VsixExtensionManager.loadImportedSnippets(this)) }
            var installedExtensions by remember { mutableStateOf(VsixExtensionManager.listInstalled(this)) }

            val allThemes = remember(importedThemes) { GlassPalette.BuiltInThemes + importedThemes }
            val activeTheme = remember(settings.themeId, importedThemes) {
                GlassPalette.resolveTheme(settings.themeId, importedThemes)
            }

            LaunchedEffect(settings.keepScreenOn) {
                if (settings.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            fun refreshExtensions() {
                installedExtensions = VsixExtensionManager.listInstalled(this@MainActivity)
                importedThemes = VsixExtensionManager.loadImportedThemes(this@MainActivity)
                importedSnippets = VsixExtensionManager.loadImportedSnippets(this@MainActivity)
            }

            GlassCodeTheme(theme = activeTheme) {
                GlassCodeMobileIde(
                    theme = activeTheme,
                    allThemes = allThemes,
                    settings = settings,
                    installedExtensions = installedExtensions,
                    importedSnippets = importedSnippets,
                    onUpdateSettings = { updated ->
                        settings = updated
                        SettingsRepository.save(this@MainActivity, updated)
                    },
                    onRefreshExtensions = { refreshExtensions() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalHazeMaterialsApi::class)
@Composable
fun GlassCodeMobileIde(
    theme: GlassThemeSpec,
    allThemes: List<GlassThemeSpec>,
    settings: GlassSettings,
    installedExtensions: List<InstalledVsixExtension>,
    importedSnippets: List<VsixSnippet>,
    onUpdateSettings: (GlassSettings) -> Unit,
    onRefreshExtensions: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val hazeState = remember { HazeState() }

    // Workspace state (persistent on disk)
    var workspaceNodes by remember { mutableStateOf(WorkspaceManager.listTree(context)) }
    val initialFile = remember {
        workspaceNodes.firstOrNull { it.relativePath == "main.cpp" }?.relativePath
            ?: workspaceNodes.firstOrNull { !it.isDirectory }?.relativePath
            ?: "main.cpp"
    }
    var activeFile by remember { mutableStateOf(initialFile) }
    var openTabs by remember { mutableStateOf(listOf(initialFile)) }
    var dirtyFiles by remember { mutableStateOf(setOf<String>()) }
    var explorerFilter by remember { mutableStateOf("") }

    // Editor state
    var editorRef by remember { mutableStateOf<CodeEditor?>(null) }
    var cursorLine by remember { mutableStateOf(1) }
    var cursorCol by remember { mutableStateOf(1) }
    var totalLines by remember { mutableStateOf(1) }
    var totalChars by remember { mutableStateOf(0) }
    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var showGoToLineDialog by remember { mutableStateOf(false) }
    var goToLineInput by remember { mutableStateOf("") }
    var zenMode by remember { mutableStateOf(false) }
    var panelCollapsed by remember { mutableStateOf(false) }

    // Compiler / Console state
    var stdinText by remember { mutableStateOf("5\n12 7 25 3 19") }
    var activeConsoleTab by remember { mutableStateOf(0) } // 0=Output, 1=Stdin, 2=Offline, 3=AI
    var isRunning by remember { mutableStateOf(false) }
    var lastResult by remember { mutableStateOf<CompileResult?>(null) }
    var offlineStatusMsg by remember { mutableStateOf("Ready for Offline ARM64 clang++ (Termux) or Built-in Evaluator") }
    var showFullScreenOutput by remember { mutableStateOf(false) }
    var showSettingsScreen by remember { mutableStateOf(false) }

    // AI Copilot state (Inline Ghost-Text + Tab to Accept + Chat)
    var aiGhostSuggestion by remember { mutableStateOf<String?>(null) }
    var aiGhostLoading by remember { mutableStateOf(false) }
    var aiDebounceJob by remember { mutableStateOf<Job?>(null) }
    var aiChatPrompt by remember { mutableStateOf("") }
    var aiChatResponse by remember { mutableStateOf("Configure your Custom AI Provider in Settings → AI Copilot, then tap Explain, Fix Error, Optimize, or press ⚡ AI for Copilot Tab-completion.") }
    var aiChatLoading by remember { mutableStateOf(false) }

    // Dialog states for File & Folder CRUD
    var showNewFileDialog by remember { mutableStateOf(false) }
    var newFileParentDir by remember { mutableStateOf("") }
    var newFileName by remember { mutableStateOf("") }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<WorkspaceNode?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<WorkspaceNode?>(null) }
    var showTemplatesDialog by remember { mutableStateOf(false) }
    var snackbarMsg by remember { mutableStateOf<String?>(null) }

    val cppLanguage = remember {
        CppGlassLanguage(
            autoCompleteEnabled = settings.autoCompleteEnabled,
            customSnippets = importedSnippets,
            projectSymbolsProvider = {
                WorkspaceManager.getAllSourceFiles(context).values
                    .flatMap { CppGlassLanguage.extractIdentifiers(it) }
                    .toSet()
            }
        )
    }

    LaunchedEffect(settings.autoCompleteEnabled, importedSnippets) {
        cppLanguage.autoCompleteEnabled = settings.autoCompleteEnabled
        cppLanguage.customSnippets = importedSnippets
    }

    fun showBanner(msg: String) {
        snackbarMsg = msg
    }

    fun saveActiveFileToDisk() {
        val ed = editorRef ?: return
        WorkspaceManager.writeFile(context, activeFile, ed.text.toString())
        dirtyFiles = dirtyFiles - activeFile
    }

    fun refreshTree() {
        workspaceNodes = WorkspaceManager.listTree(context)
    }

    fun openFileInEditor(relPath: String) {
        saveActiveFileToDisk()
        activeFile = relPath
        if (relPath !in openTabs) openTabs = openTabs + relPath
        aiGhostSuggestion = null
        val txt = WorkspaceManager.readFile(context, relPath)
        editorRef?.setText(txt)
        totalLines = txt.lines().size
        totalChars = txt.length
    }

    fun acceptAiGhostFull() {
        val suggestion = aiGhostSuggestion ?: return
        editorRef?.insertText(suggestion, suggestion.length)
        aiGhostSuggestion = null
    }

    fun acceptAiGhostWord() {
        val suggestion = aiGhostSuggestion ?: return
        val match = Regex("^\\s*\\S+").find(suggestion)
        val chunk = match?.value ?: suggestion
        editorRef?.insertText(chunk, chunk.length)
        val rest = suggestion.removePrefix(chunk)
        aiGhostSuggestion = rest.ifBlank { null }
    }

    fun triggerAiGhostCompletion(manual: Boolean = true) {
        if (!settings.aiEnabled) {
            if (manual) showBanner("Enable AI Copilot in Settings → AI Copilot")
            return
        }
        val ed = editorRef ?: return
        val full = ed.text.toString()
        val offset = ed.cursor.left.coerceIn(0, full.length)
        val prefix = full.substring(0, offset)
        val suffix = full.substring(offset)
        aiGhostLoading = true
        scope.launch {
            val res = AiCopilotEngine.requestInlineCompletion(prefix, suffix, activeFile, settings)
            aiGhostLoading = false
            res.onSuccess { sug ->
                if (sug.isNotBlank()) aiGhostSuggestion = sug
                else if (manual) showBanner("AI returned empty suggestion")
            }.onFailure { err ->
                if (manual) showBanner("AI Copilot: ${err.message}")
            }
        }
    }

    fun runProject(overrideMode: ExecutionMode? = null) {
        if (isRunning) return
        saveActiveFileToDisk()
        isRunning = true
        panelCollapsed = false
        activeConsoleTab = 0
        val effectiveSettings = if (overrideMode != null) settings.copy(executionMode = overrideMode) else settings
        scope.launch {
            val allFiles = WorkspaceManager.getAllSourceFiles(context)
            lastResult = CppCompilerEngine.compileAndRun(
                context = context,
                files = allFiles,
                activeFile = activeFile,
                stdinText = stdinText,
                settings = effectiveSettings
            )
            isRunning = false
            if (settings.autoOpenFullscreenOutput) {
                showFullScreenOutput = true
            }
        }
    }

    fun runAiAssistant(action: AiAction?, customPrompt: String = "") {
        saveActiveFileToDisk()
        aiChatLoading = true
        panelCollapsed = false
        activeConsoleTab = 3
        val code = editorRef?.text?.toString().orEmpty()
        val errText = buildString {
            lastResult?.compilerDiagnostics?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
            lastResult?.stderr?.takeIf { it.isNotBlank() }?.let { append(it) }
        }
        scope.launch {
            val r = AiCopilotEngine.askAssistant(action, code, errText, customPrompt, settings)
            aiChatResponse = r.getOrElse { "AI Error: ${it.message}" }
            aiChatLoading = false
        }
    }

    // Activity Result Launchers (.vsix picker, Import File, Export ZIP)
    val vsixPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val r = VsixExtensionManager.installFromUri(context, uri)
            r.onSuccess { ext ->
                onRefreshExtensions()
                showBanner("Installed ${ext.displayName} (Themes: ${ext.themeCount}, Snippets: ${ext.snippetCount})")
            }.onFailure { err ->
                showBanner("VSIX Error: ${err.message}")
            }
        }
    }

    val importFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText().orEmpty()
                val name = "imported_${System.currentTimeMillis() % 10000}.cpp"
                WorkspaceManager.createFile(context, name, text).getOrThrow()
                refreshTree()
                openFileInEditor(name)
                showBanner("Imported $name")
            }.onFailure { showBanner("Import failed: ${it.message}") }
        }
    }

    val exportZipPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { os ->
                    val count = WorkspaceManager.exportWorkspaceZip(context, os).getOrThrow()
                    showBanner("Exported $count files to ZIP")
                }
            }.onFailure { showBanner("Export failed: ${it.message}") }
        }
    }

    // Full-screen Settings overlay
    if (showSettingsScreen) {
        SettingsScreen(
            theme = theme,
            settings = settings,
            allThemes = allThemes,
            installedExtensions = installedExtensions,
            onUpdateSettings = onUpdateSettings,
            onPickVsixFile = { vsixPicker.launch(arrayOf("*/*")) },
            onToggleExtension = { id, en ->
                VsixExtensionManager.setEnabled(context, id, en)
                onRefreshExtensions()
            },
            onDeleteExtension = { id ->
                VsixExtensionManager.uninstall(context, id)
                onRefreshExtensions()
            },
            onClose = { showSettingsScreen = false }
        )
        return
    }

    // Dedicated Full-Screen Output Console overlay
    if (showFullScreenOutput) {
        OutputFullScreen(
            theme = theme,
            activeFile = activeFile,
            result = lastResult,
            isRunning = isRunning,
            stdinText = stdinText,
            onStdinChange = { stdinText = it },
            onRunAgain = { runProject() },
            onClearOutput = { lastResult = null },
            onSaveOutputToFile = { text ->
                WorkspaceManager.writeFile(context, "output.txt", text)
                refreshTree()
            },
            onAskAiFix = {
                showFullScreenOutput = false
                runAiAssistant(AiAction.FIX_ERROR)
            },
            onClose = { showFullScreenOutput = false }
        )
        return
    }

    val glassStyle = HazeMaterials.ultraThin(theme.surface)

    fun Modifier.liquidChrome(): Modifier {
        return if (settings.glassBlurEnabled) {
            this.hazeEffect(state = hazeState, style = glassStyle)
        } else {
            this.background(theme.surface)
        }
    }

    // Main IDE Drawer + Layout
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = drawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = theme.drawerBg,
                modifier = Modifier.width(300.dp)
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    // Explorer Header + Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("EXPLORER", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = theme.textMuted)
                        Row {
                            IconButton(onClick = {
                                newFileParentDir = ""
                                newFileName = ""
                                showNewFileDialog = true
                            }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.NoteAdd, contentDescription = "New File", tint = theme.accent, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = {
                                newFolderName = ""
                                showNewFolderDialog = true
                            }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New Folder", tint = theme.accent, modifier = Modifier.size(19.dp))
                            }
                            IconButton(onClick = { showTemplatesDialog = true }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Templates", tint = GlassPalette.Warning, modifier = Modifier.size(19.dp))
                            }
                        }
                    }

                    // Explorer Search Filter
                    OutlinedTextField(
                        value = explorerFilter,
                        onValueChange = { explorerFilter = it },
                        placeholder = { Text("Search files & folders...", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                    )

                    HorizontalDivider(color = theme.border)
                    Spacer(Modifier.height(6.dp))

                    // File & Folder Tree
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        val filtered = workspaceNodes.filter {
                            explorerFilter.isBlank() || it.relativePath.contains(explorerFilter, ignoreCase = true)
                        }
                        filtered.forEach { node ->
                            var menuExpanded by remember(node.relativePath) { mutableStateOf(false) }
                            val selected = !node.isDirectory && node.relativePath == activeFile
                            val isHeader = node.name.endsWith(".hpp") || node.name.endsWith(".h")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) theme.accent.copy(alpha = 0.16f) else Color.Transparent)
                                    .clickable {
                                        if (!node.isDirectory) {
                                            openFileInEditor(node.relativePath)
                                            scope.launch { drawerState.close() }
                                        }
                                    }
                                    .padding(start = (8 + node.depth * 14).dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when {
                                        node.isDirectory -> Icons.Rounded.Folder
                                        isHeader -> Icons.Rounded.Description
                                        else -> Icons.Rounded.Code
                                    },
                                    contentDescription = null,
                                    tint = when {
                                        node.isDirectory -> GlassPalette.Warning
                                        isHeader -> theme.syntaxType
                                        else -> theme.accent
                                    },
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = node.name,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.5.sp,
                                    color = theme.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box {
                                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.MoreVert, contentDescription = "Options", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                                    }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        if (node.isDirectory) {
                                            DropdownMenuItem(
                                                text = { Text("New File Inside") },
                                                leadingIcon = { Icon(Icons.Rounded.NoteAdd, null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    newFileParentDir = node.relativePath
                                                    newFileName = ""
                                                    showNewFileDialog = true
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) },
                                            onClick = {
                                                menuExpanded = false
                                                renameTarget = node
                                                renameInput = node.name
                                            }
                                        )
                                        if (!node.isDirectory) {
                                            DropdownMenuItem(
                                                text = { Text("Duplicate") },
                                                leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                                                onClick = {
                                                    menuExpanded = false
                                                    WorkspaceManager.duplicateFile(context, node.relativePath)
                                                        .onSuccess { newRel ->
                                                            refreshTree()
                                                            openFileInEditor(newRel)
                                                            showBanner("Duplicated to $newRel")
                                                        }
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = GlassPalette.Danger) },
                                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = GlassPalette.Danger) },
                                            onClick = {
                                                menuExpanded = false
                                                deleteTarget = node
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = theme.border)
                    Spacer(Modifier.height(6.dp))
                    // Import / Export / VSIX quick buttons
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = { importFilePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text("Import", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = { exportZipPicker.launch("glasscode-project.zip") },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            Text("Export ZIP", fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Eng. Zeyad Saber • GlassCode v3.0",
                        fontSize = 10.sp,
                        color = theme.textMuted,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(colors = listOf(theme.accent.copy(alpha = 0.09f), theme.bg))
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        when (keyEvent.key) {
                            Key.Tab -> {
                                if (aiGhostSuggestion != null) {
                                    acceptAiGhostFull()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            Key.Escape -> {
                                if (aiGhostSuggestion != null) {
                                    aiGhostSuggestion = null
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                    }
                    false
                }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. Top Liquid Glass Header Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidChrome()
                        .border(0.5.dp, theme.border)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        IconButton(onClick = { scope.launch { drawerState.open() } }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Menu, contentDescription = "Explorer", tint = theme.textPrimary)
                        }
                        Column(modifier = Modifier.padding(start = 2.dp)) {
                            Text(
                                text = activeFile,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = theme.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${settings.cppStandard.uppercase()} • ${settings.executionMode.shortLabel}",
                                fontSize = 10.sp,
                                color = theme.accent
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(onClick = { showFullScreenOutput = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.OpenInFull, contentDescription = "Full-Screen Output", tint = theme.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = {
                            val idx = allThemes.indexOfFirst { it.id == theme.id }.coerceAtLeast(0)
                            val next = allThemes[(idx + 1) % allThemes.size]
                            onUpdateSettings(settings.copy(themeId = next.id))
                        }, modifier = Modifier.size(36.dp)) {
                            Icon(
                                if (theme.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Cycle Theme",
                                tint = theme.textPrimary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(onClick = { showSettingsScreen = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = theme.textPrimary, modifier = Modifier.size(19.dp))
                        }
                        Button(
                            onClick = { runProject() },
                            colors = ButtonDefaults.buttonColors(containerColor = GlassPalette.Success),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run", modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(if (isRunning) "..." else "Run", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }

                // 2. Open File Tabs + Compact Action Strip (hidden in Zen Mode)
                if (!zenMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.drawerBg)
                            .border(0.5.dp, theme.border)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        openTabs.forEach { tab ->
                            val isActive = tab == activeFile
                            val isDirty = tab in dirtyFiles
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isActive) theme.accent.copy(alpha = 0.20f) else theme.surface,
                                border = BorderStroke(0.5.dp, if (isActive) theme.accent else theme.border)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .clickable { openFileInEditor(tab) }
                                        .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (isDirty) {
                                        Box(Modifier.size(6.dp).clip(CircleShape).background(GlassPalette.Warning))
                                    }
                                    Text(
                                        text = tab.substringAfterLast('/'),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = if (isActive) theme.accent else theme.textPrimary
                                    )
                                    if (openTabs.size > 1) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Close Tab",
                                            tint = theme.textMuted,
                                            modifier = Modifier
                                                .size(14.dp)
                                                .clickable {
                                                    openTabs = openTabs - tab
                                                    if (activeFile == tab && openTabs.isNotEmpty()) {
                                                        openFileInEditor(openTabs.last())
                                                    }
                                                }
                                        )
                                    }
                                }
                            }
                        }

                        // Quick Editor Tools inline after tabs
                        VerticalDivider(modifier = Modifier.height(18.dp), color = theme.border)
                        MiniToolBtn(theme, Icons.Rounded.Undo, "Undo") { editorRef?.undo() }
                        MiniToolBtn(theme, Icons.Rounded.Redo, "Redo") { editorRef?.redo() }
                        MiniToolBtn(theme, Icons.Rounded.Search, "Find") { showFindBar = !showFindBar }
                        MiniToolBtn(theme, Icons.Rounded.FormatIndentIncrease, "Format") {
                            editorRef?.let { ed ->
                                val formatted = CppGlassLanguage.formatCppCode(ed.text.toString(), settings.tabSize)
                                ed.setText(formatted)
                                showBanner("Formatted C++ code")
                            }
                        }
                        MiniToolBtn(theme, Icons.Rounded.Comment, "Toggle //") {
                            editorRef?.let { ed ->
                                val ln = ed.cursor.leftLine
                                val lineTxt = ed.text.getLineString(ln)
                                val trimmed = lineTxt.trimStart()
                                val updated = if (trimmed.startsWith("//")) {
                                    lineTxt.replaceFirst("// ", "").replaceFirst("//", "")
                                } else {
                                    "// $lineTxt"
                                }
                                ed.text.replace(ln, 0, ln, lineTxt.length, updated)
                            }
                        }
                        MiniToolBtn(theme, Icons.Rounded.Numbers, "Go to Line") {
                            goToLineInput = cursorLine.toString()
                            showGoToLineDialog = true
                        }
                        MiniToolBtn(theme, Icons.Rounded.AutoAwesome, "AI Complete", tint = theme.accent) {
                            triggerAiGhostCompletion(manual = true)
                        }
                        MiniToolBtn(theme, Icons.Rounded.Fullscreen, "Zen Mode") { zenMode = !zenMode }
                    }
                }

                // Inline Notification Banner
                if (snackbarMsg != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.accent.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(snackbarMsg.orEmpty(), fontSize = 11.5.sp, color = theme.accent, modifier = Modifier.weight(1f))
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = theme.accent,
                            modifier = Modifier.size(16.dp).clickable { snackbarMsg = null }
                        )
                    }
                }

                // Find & Replace Bar
                if (showFindBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.surface)
                            .border(0.5.dp, theme.border)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = findQuery,
                            onValueChange = { findQuery = it },
                            placeholder = { Text("Find...", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        )
                        OutlinedTextField(
                            value = replaceQuery,
                            onValueChange = { replaceQuery = it },
                            placeholder = { Text("Replace...", fontSize = 11.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        )
                        TextButton(onClick = {
                            val ed = editorRef ?: return@TextButton
                            if (findQuery.isNotEmpty()) {
                                val src = ed.text.toString()
                                val count = src.split(findQuery).size - 1
                                if (count > 0) {
                                    ed.setText(src.replace(findQuery, replaceQuery))
                                    showBanner("Replaced $count occurrence(s)")
                                } else {
                                    showBanner("No matches for '$findQuery'")
                                }
                            }
                        }) { Text("All", fontSize = 11.sp) }
                        IconButton(onClick = { showFindBar = false }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close Find", modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // AI Copilot Inline Ghost-Text Bar (Press Tab to Accept!)
                if (aiGhostLoading || aiGhostSuggestion != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.accent.copy(alpha = 0.14f))
                            .border(0.8.dp, theme.accent)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.accent, modifier = Modifier.size(15.dp))
                                Text(
                                    text = if (aiGhostLoading) "AI Copilot thinking..." else "AI Copilot • Press TAB to Accept",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = theme.accent
                                )
                            }
                            if (aiGhostSuggestion != null) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        onClick = { acceptAiGhostFull() },
                                        shape = RoundedCornerShape(6.dp),
                                        color = GlassPalette.Success
                                    ) {
                                        Text("TAB ↵ Accept", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.Black, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                    }
                                    Surface(
                                        onClick = { acceptAiGhostWord() },
                                        shape = RoundedCornerShape(6.dp),
                                        color = theme.surface,
                                        border = BorderStroke(0.5.dp, theme.border)
                                    ) {
                                        Text("+Word", fontSize = 11.sp, color = theme.textPrimary, modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp))
                                    }
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Dismiss AI",
                                        tint = theme.textMuted,
                                        modifier = Modifier.size(18.dp).clickable { aiGhostSuggestion = null }
                                    )
                                }
                            }
                        }
                        if (aiGhostSuggestion != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = aiGhostSuggestion.orEmpty(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = theme.textPrimary.copy(alpha = 0.85f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 3. Adaptive Main Body: Landscape Side-by-Side Split OR Portrait Vertical Stack
                val soraColorScheme = remember(theme, settings.highlightCurrentLine) {
                    createGlassSoraColorScheme(theme, settings.highlightCurrentLine)
                }

                val editorAndSymbolsPane: @Composable (Modifier) -> Unit = { mod ->
                    Column(modifier = mod) {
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
                                        colorScheme = soraColorScheme
                                        setEditorLanguage(cppLanguage)
                                        typefaceText = resolveTypeface(settings.fontFamily)
                                        typefaceLineNumber = Typeface.MONOSPACE
                                        setTextSize(settings.fontSizeSp)
                                        tabWidth = settings.tabSize
                                        isWordwrap = settings.wordWrap
                                        isLineNumberEnabled = settings.showLineNumbers
                                        setPinLineNumber(settings.pinLineNumbers)
                                        nonPrintablePaintingFlags = if (settings.showWhitespace) {
                                            CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or CodeEditor.FLAG_DRAW_WHITESPACE_INNER
                                        } else 0
                                        val initial = WorkspaceManager.readFile(ctx, activeFile)
                                        setText(initial)
                                        totalLines = initial.lines().size
                                        totalChars = initial.length

                                        subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                                            val curText = text.toString()
                                            cursorLine = cursor.leftLine + 1
                                            cursorCol = cursor.leftColumn + 1
                                            totalLines = lineCount
                                            totalChars = curText.length
                                            dirtyFiles = dirtyFiles + activeFile
                                            if (settings.autoSave) {
                                                WorkspaceManager.writeFile(ctx, activeFile, curText)
                                                dirtyFiles = dirtyFiles - activeFile
                                            }
                                            if (settings.aiEnabled && settings.aiAutoTrigger) {
                                                aiDebounceJob?.cancel()
                                                aiDebounceJob = scope.launch {
                                                    delay(settings.aiDebounceMs.toLong())
                                                    triggerAiGhostCompletion(manual = false)
                                                }
                                            }
                                        }
                                        editorRef = this
                                    }
                                },
                                update = { editor ->
                                    editorRef = editor
                                    if (editor.colorScheme !== soraColorScheme) {
                                        editor.colorScheme = soraColorScheme
                                    }
                                    val desiredFlags = if (settings.showWhitespace) {
                                        CodeEditor.FLAG_DRAW_WHITESPACE_LEADING or CodeEditor.FLAG_DRAW_WHITESPACE_INNER
                                    } else 0
                                    val configSig = "${settings.fontSizeSp}|${settings.tabSize}|${settings.wordWrap}|${settings.showLineNumbers}|${settings.pinLineNumbers}|${settings.fontFamily}|$desiredFlags"
                                    if (editor.tag != configSig) {
                                        editor.setTextSize(settings.fontSizeSp)
                                        editor.tabWidth = settings.tabSize
                                        editor.isWordwrap = settings.wordWrap
                                        editor.isLineNumberEnabled = settings.showLineNumbers
                                        editor.setPinLineNumber(settings.pinLineNumbers)
                                        editor.typefaceText = resolveTypeface(settings.fontFamily)
                                        editor.nonPrintablePaintingFlags = desiredFlags
                                        editor.tag = configSig
                                    }
                                }
                            )

                            if (zenMode) {
                                SmallFloatingActionButton(
                                    onClick = { zenMode = false },
                                    containerColor = theme.surface,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
                                ) {
                                    Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit Zen Mode", tint = theme.accent)
                                }
                            }
                        }

                        // Quick Symbol Bar (TAB accepts AI Ghost Suggestion when active!)
                        if (settings.showSymbolBar && !zenMode) {
                            val symbols = remember(settings.customSymbols) {
                                listOf("TAB") + settings.customSymbols.split(" ").filter { it.isNotBlank() }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidChrome()
                                    .border(0.5.dp, theme.border)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                symbols.forEach { sym ->
                                    val isAiTab = sym == "TAB" && aiGhostSuggestion != null
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (isAiTab) GlassPalette.Success else theme.accent.copy(alpha = 0.14f),
                                        modifier = Modifier.clickable {
                                            if (sym == "TAB") {
                                                if (aiGhostSuggestion != null) {
                                                    acceptAiGhostFull()
                                                } else {
                                                    val indent = if (settings.useSpaces) " ".repeat(settings.tabSize) else "\t"
                                                    editorRef?.insertText(indent, indent.length)
                                                }
                                            } else {
                                                val ins = if (sym == "#include") "#include <>" else sym
                                                val offset = if (sym == "#include") ins.length - 1 else ins.length
                                                editorRef?.insertText(ins, offset)
                                            }
                                        }
                                    ) {
                                        Text(
                                            text = if (isAiTab) "TAB ↵ AI" else sym,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isAiTab) Color.Black else theme.textPrimary,
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                val consolePanel: @Composable (Modifier) -> Unit = { mod ->
                    Column(
                        modifier = mod
                            .liquidChrome()
                            .border(0.5.dp, theme.border)
                    ) {
                        // Console Tabs Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()).weight(1f)
                            ) {
                                listOf("OUTPUT", "STDIN", "OFFLINE", "AI CHAT").forEachIndexed { idx, title ->
                                    Text(
                                        text = title,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (activeConsoleTab == idx) theme.accent else theme.textMuted,
                                        modifier = Modifier
                                            .clickable {
                                                activeConsoleTab = idx
                                                panelCollapsed = false
                                            }
                                            .padding(vertical = 4.dp)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (activeConsoleTab == 0) {
                                    IconButton(onClick = {
                                        val txt = lastResult?.stdout.orEmpty().ifBlank { lastResult?.compilerDiagnostics.orEmpty() }
                                        if (txt.isNotBlank()) {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("GlassCode Output", txt))
                                            showBanner("Copied output (${txt.length} chars)")
                                        }
                                    }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Output", tint = theme.textMuted, modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(onClick = { showFullScreenOutput = true }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.OpenInFull, contentDescription = "Full Screen Output", tint = theme.accent, modifier = Modifier.size(16.dp))
                                    }
                                }
                                if (!isLandscape) {
                                    IconButton(onClick = { panelCollapsed = !panelCollapsed }, modifier = Modifier.size(28.dp)) {
                                        Icon(
                                            if (panelCollapsed) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                            contentDescription = "Collapse Panel",
                                            tint = theme.textMuted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (!panelCollapsed || isLandscape) {
                            HorizontalDivider(color = theme.border)
                            when (activeConsoleTab) {
                                0 -> {
                                    SelectionContainer(modifier = Modifier.fillMaxSize()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .verticalScroll(rememberScrollState())
                                                .padding(10.dp)
                                        ) {
                                            val res = lastResult
                                            if (isRunning) {
                                                Text(
                                                    "Compiling & executing (${settings.executionMode.shortLabel}, ${settings.cppStandard})...",
                                                    color = theme.accent,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 12.sp
                                                )
                                            } else if (res == null) {
                                                Text(
                                                    "Tap Run to execute. Works Offline (Termux clang++ / Built-in) & Online (Wandbox / Godbolt).",
                                                    color = theme.textMuted,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontSize = 12.sp
                                                )
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        "${res.engineName} • Exit ${res.exitCode} • ${res.elapsedMs} ms",
                                                        color = if (res.exitCode == 0) GlassPalette.Success else GlassPalette.Danger,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 11.sp
                                                    )
                                                    if (res.exitCode != 0) {
                                                        TextButton(
                                                            onClick = { runAiAssistant(AiAction.FIX_ERROR) },
                                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                                        ) {
                                                            Text("⚡ AI Fix", fontSize = 11.sp, color = theme.accent, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                                Spacer(Modifier.height(4.dp))
                                                if (res.compilerDiagnostics.isNotBlank()) {
                                                    Text(res.compilerDiagnostics, color = GlassPalette.Warning, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp)
                                                    Spacer(Modifier.height(6.dp))
                                                }
                                                if (res.stdout.isNotBlank()) {
                                                    Text(res.stdout, color = theme.textPrimary, fontFamily = FontFamily.Monospace, fontSize = 12.5.sp)
                                                }
                                                if (res.stderr.isNotBlank()) {
                                                    Text(res.stderr, color = GlassPalette.Danger, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                }

                                1 -> {
                                    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(onClick = { stdinText = "" }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                                Text("Clear", fontSize = 11.sp)
                                            }
                                            TextButton(onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                val pasted = cm.primaryClip?.getItemAt(0)?.text?.toString()
                                                if (!pasted.isNullOrEmpty()) stdinText = pasted
                                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                                Text("Paste", fontSize = 11.sp)
                                            }
                                            TextButton(onClick = { stdinText = "5\n12 7 25 3 19" }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                                                Text("Sample", fontSize = 11.sp)
                                            }
                                        }
                                        OutlinedTextField(
                                            value = stdinText,
                                            onValueChange = { stdinText = it },
                                            modifier = Modifier.weight(1f).fillMaxWidth(),
                                            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                            placeholder = { Text("Enter stdin input for std::cin...") }
                                        )
                                    }
                                }

                                2 -> {
                                    val termuxReady = remember { TermuxBridge.isTermuxInstalled(context) }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState())
                                            .padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = if (termuxReady) "Termux Detected • Full Offline ARM64 clang++ Ready" else "Termux Not Installed • Using Built-in Offline Evaluator",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (termuxReady) GlassPalette.Success else GlassPalette.Warning
                                        )
                                        Text(offlineStatusMsg, fontSize = 11.5.sp, color = theme.textMuted)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = { runProject(ExecutionMode.OFFLINE_TERMUX) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("Run Offline (Capture)", fontSize = 11.sp)
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    saveActiveFileToDisk()
                                                    val r = TermuxBridge.runInteractiveInTermux(
                                                        context,
                                                        WorkspaceManager.getAllSourceFiles(context),
                                                        activeFile,
                                                        settings.cppStandard,
                                                        settings.optLevel,
                                                        settings.extraFlags
                                                    )
                                                    offlineStatusMsg = r.getOrElse { "Termux error: ${it.message}" }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("Interactive Terminal", fontSize = 11.sp)
                                            }
                                            OutlinedButton(
                                                onClick = { runProject(ExecutionMode.OFFLINE_BUILTIN) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("Built-in Offline", fontSize = 11.sp)
                                            }
                                        }
                                        val setupCmd = "pkg install clang cmake ninja -y && mkdir -p ~/.termux && echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings"
                                        Surface(
                                            onClick = {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Termux Setup", setupCmd))
                                                showBanner("Copied 1-line Termux Offline Setup command!")
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            color = theme.surface,
                                            border = BorderStroke(0.5.dp, theme.border)
                                        ) {
                                            Text(
                                                text = "Tap to copy 1-time Termux offline setup:\n$setupCmd",
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.5.sp,
                                                color = theme.accent,
                                                modifier = Modifier.padding(8.dp)
                                            )
                                        }
                                    }
                                }

                                3 -> {
                                    Column(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AiAction.entries.forEach { act ->
                                                AssistChip(
                                                    onClick = { runAiAssistant(act) },
                                                    label = { Text(act.label, fontSize = 11.sp) }
                                                )
                                            }
                                        }
                                        SelectionContainer(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(theme.editorBg)
                                                .padding(8.dp)
                                        ) {
                                            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                                Text(
                                                    text = if (aiChatLoading) "Thinking (${settings.aiModel})..." else aiChatResponse,
                                                    fontSize = 12.sp,
                                                    color = theme.textPrimary,
                                                    fontFamily = FontFamily.Monospace
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = aiChatPrompt,
                                                onValueChange = { aiChatPrompt = it },
                                                placeholder = { Text("Ask AI about your C++ code...", fontSize = 11.5.sp) },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                                            )
                                            IconButton(onClick = {
                                                if (aiChatPrompt.isNotBlank()) {
                                                    val q = aiChatPrompt
                                                    aiChatPrompt = ""
                                                    runAiAssistant(null, q)
                                                }
                                            }) {
                                                Icon(Icons.Rounded.Send, contentDescription = "Ask AI", tint = theme.accent)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Switch layout smoothly between Landscape (Side-by-Side) and Portrait (Stacked)
                if (isLandscape && !zenMode) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        editorAndSymbolsPane(Modifier.weight(settings.landscapeSplitRatio).fillMaxHeight())
                        consolePanel(Modifier.weight(1f - settings.landscapeSplitRatio).fillMaxHeight())
                    }
                } else {
                    editorAndSymbolsPane(Modifier.weight(1f).fillMaxWidth())
                    if (!zenMode) {
                        consolePanel(
                            Modifier
                                .fillMaxWidth()
                                .height(if (panelCollapsed) 40.dp else 215.dp)
                        )
                    }
                }

                // 4. Studio Status Bar Footer
                if (!zenMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(theme.drawerBg)
                            .border(0.5.dp, theme.border)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Ln $cursorLine, Col $cursorCol • $totalLines lines",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = theme.textMuted
                        )
                        Text(
                            text = "${theme.name} • AI: ${if (settings.aiEnabled) "ON" else "OFF"}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = theme.accent
                        )
                    }
                }
            }
        }
    }

    // === DIALOGS ===
    if (showNewFileDialog) {
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text(if (newFileParentDir.isEmpty()) "New File" else "New File in $newFileParentDir/") },
            text = {
                OutlinedTextField(
                    value = newFileName,
                    onValueChange = { newFileName = it },
                    placeholder = { Text("graph.hpp or solver.cpp") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newFileName.trim()
                    if (clean.isNotEmpty()) {
                        val withExt = if (clean.contains(".")) clean else "$clean.cpp"
                        val rel = if (newFileParentDir.isEmpty()) withExt else "$newFileParentDir/$withExt"
                        val starter = when {
                            withExt.endsWith(".hpp") || withExt.endsWith(".h") -> "#pragma once\n\n"
                            withExt.endsWith(".cpp") || withExt.endsWith(".cc") -> "#include <iostream>\nusing namespace std;\n\nint main() {\n    return 0;\n}\n"
                            else -> ""
                        }
                        WorkspaceManager.createFile(context, rel, starter)
                            .onSuccess { created ->
                                refreshTree()
                                openFileInEditor(created)
                            }
                            .onFailure { showBanner(it.message ?: "Create file failed") }
                    }
                    showNewFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") } }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = { Text("src/algorithms") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newFolderName.isNotBlank()) {
                        WorkspaceManager.createFolder(context, newFolderName.trim())
                            .onSuccess {
                                refreshTree()
                                showBanner("Created folder '$it'")
                            }
                            .onFailure { showBanner(it.message ?: "Create folder failed") }
                    }
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } }
        )
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename ${if (target.isDirectory) "Folder" else "File"}") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    WorkspaceManager.renameEntry(context, target.relativePath, renameInput)
                        .onSuccess { newRel ->
                            refreshTree()
                            if (activeFile == target.relativePath) {
                                activeFile = newRel
                                openTabs = openTabs.map { if (it == target.relativePath) newRel else it }
                            }
                            showBanner("Renamed to $newRel")
                        }
                        .onFailure { showBanner(it.message ?: "Rename failed") }
                    renameTarget = null
                }) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${if (target.isDirectory) "Folder" else "File"}?") },
            text = { Text("Are you sure you want to permanently delete '${target.relativePath}'?") },
            confirmButton = {
                TextButton(onClick = {
                    WorkspaceManager.deleteEntry(context, target.relativePath)
                        .onSuccess {
                            refreshTree()
                            openTabs = openTabs.filterNot { it == target.relativePath || it.startsWith("${target.relativePath}/") }
                            if (activeFile == target.relativePath || activeFile.startsWith("${target.relativePath}/")) {
                                val nextFile = workspaceNodes.firstOrNull { !it.isDirectory }?.relativePath ?: "main.cpp"
                                openFileInEditor(nextFile)
                            }
                            showBanner("Deleted ${target.name}")
                        }
                        .onFailure { showBanner(it.message ?: "Delete failed") }
                    deleteTarget = null
                }) { Text("Delete", color = GlassPalette.Danger) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }

    if (showTemplatesDialog) {
        AlertDialog(
            onDismissRequest = { showTemplatesDialog = false },
            title = { Text("C++ Project Templates") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WorkspaceManager.TEMPLATES.forEach { tpl ->
                        Surface(
                            onClick = {
                                val uniqueName = if (WorkspaceManager.resolveSafe(context, tpl.defaultFileName).exists()) {
                                    "${tpl.id}_${System.currentTimeMillis() % 1000}.cpp"
                                } else tpl.defaultFileName
                                WorkspaceManager.createFile(context, uniqueName, tpl.code)
                                    .onSuccess { created ->
                                        refreshTree()
                                        openFileInEditor(created)
                                        showBanner("Created from template: $created")
                                    }
                                showTemplatesDialog = false
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = theme.surface,
                            border = BorderStroke(0.5.dp, theme.border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(tpl.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = theme.accent)
                                Text(tpl.description, fontSize = 11.5.sp, color = theme.textMuted)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showTemplatesDialog = false }) { Text("Close") } }
        )
    }

    if (showGoToLineDialog) {
        AlertDialog(
            onDismissRequest = { showGoToLineDialog = false },
            title = { Text("Go to Line") },
            text = {
                OutlinedTextField(
                    value = goToLineInput,
                    onValueChange = { goToLineInput = it.filter { ch -> ch.isDigit() } },
                    placeholder = { Text("1..$totalLines") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val targetLn = (goToLineInput.toIntOrNull() ?: 1).coerceIn(1, totalLines.coerceAtLeast(1))
                    editorRef?.jumpToLine(targetLn - 1)
                    showGoToLineDialog = false
                }) { Text("Jump") }
            },
            dismissButton = { TextButton(onClick = { showGoToLineDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MiniToolBtn(
    theme: GlassThemeSpec,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    tint: Color = theme.textPrimary,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick, modifier = Modifier.size(30.dp)) {
        Icon(icon, contentDescription = desc, tint = tint, modifier = Modifier.size(17.dp))
    }
}

private fun resolveTypeface(choice: EditorFontChoice): Typeface = when (choice) {
    EditorFontChoice.MONOSPACE -> Typeface.MONOSPACE
    EditorFontChoice.SANS -> Typeface.SANS_SERIF
    EditorFontChoice.SERIF -> Typeface.SERIF
}
