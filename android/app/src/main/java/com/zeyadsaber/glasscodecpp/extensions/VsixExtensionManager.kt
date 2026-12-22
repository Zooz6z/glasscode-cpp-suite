package com.zeyadsaber.glasscodecpp.extensions

import android.content.Context
import android.net.Uri
import androidx.compose.ui.graphics.Color
import com.zeyadsaber.glasscodecpp.ui.theme.GlassPalette
import com.zeyadsaber.glasscodecpp.ui.theme.GlassThemeSpec
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipInputStream

data class VsixSnippet(
    val prefix: String,
    val body: String,
    val description: String,
    val sourceExtension: String
)

data class InstalledVsixExtension(
    val id: String,
    val displayName: String,
    val publisher: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val themeCount: Int,
    val snippetCount: Int,
    val grammarCount: Int,
    val hasNodeRuntimeMain: Boolean
)

object VsixExtensionManager {
    private const val DIR_NAME = "vsix_extensions"
    private const val META_FILE = "glasscode_ext_meta.json"

    private fun rootDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply { mkdirs() }
    }

    fun installFromUri(context: Context, uri: Uri): Result<InstalledVsixExtension> = runCatching {
        val tempDir = File(context.cacheDir, "vsix_tmp_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            val stream = context.contentResolver.openInputStream(uri) ?: error("Unable to open selected .vsix file")
            stream.use { input ->
                ZipInputStream(input).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val name = entry.name.replace('\\', '/')
                        if (!name.contains("..")) {
                            val outFile = File(tempDir, name)
                            if (entry.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                outFile.outputStream().use { fos -> zis.copyTo(fos) }
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            }

            val extRoot = if (File(tempDir, "extension/package.json").exists()) {
                File(tempDir, "extension")
            } else if (File(tempDir, "package.json").exists()) {
                tempDir
            } else {
                error("Invalid .vsix archive: extension/package.json not found")
            }

            val pkg = JSONObject(File(extRoot, "package.json").readText())
            val publisher = pkg.optString("publisher", "community")
            val name = pkg.optString("name", "extension_${System.currentTimeMillis()}")
            val id = "${publisher}.${name}".replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val displayName = pkg.optString("displayName", name).ifBlank { name }
            val version = pkg.optString("version", "1.0.0")
            val description = pkg.optString("description", "Imported VS Code Extension")
            val hasMain = pkg.optString("main", "").isNotBlank() || pkg.optString("browser", "").isNotBlank()

            val contributes = pkg.optJSONObject("contributes")
            val themesArr = contributes?.optJSONArray("themes") ?: JSONArray()
            val snippetsArr = contributes?.optJSONArray("snippets") ?: JSONArray()
            val grammarsArr = contributes?.optJSONArray("grammars") ?: JSONArray()

            val destDir = File(rootDir(context), id)
            if (destDir.exists()) destDir.deleteRecursively()
            destDir.mkdirs()
            extRoot.copyRecursively(destDir, overwrite = true)

            val meta = JSONObject()
                .put("id", id)
                .put("displayName", displayName)
                .put("publisher", publisher)
                .put("version", version)
                .put("description", description)
                .put("enabled", true)
                .put("themeCount", themesArr.length())
                .put("snippetCount", snippetsArr.length())
                .put("grammarCount", grammarsArr.length())
                .put("hasNodeRuntimeMain", hasMain)
            File(destDir, META_FILE).writeText(meta.toString(2))

            InstalledVsixExtension(
                id = id,
                displayName = displayName,
                publisher = publisher,
                version = version,
                description = description,
                enabled = true,
                themeCount = themesArr.length(),
                snippetCount = snippetsArr.length(),
                grammarCount = grammarsArr.length(),
                hasNodeRuntimeMain = hasMain
            )
        } finally {
            tempDir.deleteRecursively()
        }
    }

    fun listInstalled(context: Context): List<InstalledVsixExtension> {
        val dir = rootDir(context)
        return dir.listFiles()?.mapNotNull { sub ->
            val metaFile = File(sub, META_FILE)
            if (!sub.isDirectory || !metaFile.exists()) return@mapNotNull null
            runCatching {
                val j = JSONObject(metaFile.readText())
                InstalledVsixExtension(
                    id = j.optString("id", sub.name),
                    displayName = j.optString("displayName", sub.name),
                    publisher = j.optString("publisher", "unknown"),
                    version = j.optString("version", "1.0.0"),
                    description = j.optString("description", ""),
                    enabled = j.optBoolean("enabled", true),
                    themeCount = j.optInt("themeCount", 0),
                    snippetCount = j.optInt("snippetCount", 0),
                    grammarCount = j.optInt("grammarCount", 0),
                    hasNodeRuntimeMain = j.optBoolean("hasNodeRuntimeMain", false)
                )
            }.getOrNull()
        }?.sortedBy { it.displayName.lowercase() } ?: emptyList()
    }

    fun setEnabled(context: Context, extensionId: String, enabled: Boolean) {
        val metaFile = File(File(rootDir(context), extensionId), META_FILE)
        if (!metaFile.exists()) return
        runCatching {
            val j = JSONObject(metaFile.readText())
            j.put("enabled", enabled)
            metaFile.writeText(j.toString(2))
        }
    }

    fun uninstall(context: Context, extensionId: String) {
        File(rootDir(context), extensionId).deleteRecursively()
    }

    fun loadImportedThemes(context: Context): List<GlassThemeSpec> {
        val result = mutableListOf<GlassThemeSpec>()
        val installed = listInstalled(context).filter { it.enabled && it.themeCount > 0 }
        for (ext in installed) {
            val extDir = File(rootDir(context), ext.id)
            val pkgFile = File(extDir, "package.json")
            if (!pkgFile.exists()) continue
            runCatching {
                val pkg = JSONObject(pkgFile.readText())
                val themes = pkg.optJSONObject("contributes")?.optJSONArray("themes") ?: return@runCatching
                for (i in 0 until themes.length()) {
                    val tObj = themes.optJSONObject(i) ?: continue
                    val label = tObj.optString("label", "${ext.displayName} #$i")
                    val uiTheme = tObj.optString("uiTheme", "vs-dark")
                    val relPath = tObj.optString("path", "").removePrefix("./")
                    val themeFile = File(extDir, relPath)
                    if (!themeFile.exists()) continue

                    val cleanJson = stripJsonComments(themeFile.readText())
                    val tJson = JSONObject(cleanJson)
                    val isDark = uiTheme != "vs" && tJson.optString("type", "dark") != "light"
                    val base = if (isDark) GlassPalette.BuiltInThemes[0] else GlassPalette.BuiltInThemes[1]
                    val colors = tJson.optJSONObject("colors")

                    fun col(key: String, fallback: Color): Color {
                        val hex = colors?.optString(key, "").orEmpty()
                        return parseHexColor(hex) ?: fallback
                    }

                    val tokenMap = extractTokenColors(tJson.optJSONArray("tokenColors"))
                    val editorBg = col("editor.background", base.editorBg)
                    val fg = col("editor.foreground", base.textPrimary)
                    val accent = col("focusBorder", col("activityBarBadge.background", base.accent))

                    result.add(
                        GlassThemeSpec(
                            id = "vsix:${ext.id}:$i",
                            name = "$label (.vsix)",
                            isDark = isDark,
                            bg = col("sideBar.background", editorBg),
                            editorBg = editorBg,
                            gutterBg = col("editorGutter.background", editorBg),
                            surface = col("titleBar.activeBackground", base.surface).copy(alpha = 0.85f),
                            drawerBg = col("sideBar.background", base.drawerBg).copy(alpha = 0.95f),
                            border = col("panel.border", base.border),
                            textPrimary = fg,
                            textMuted = col("editorLineNumber.foreground", base.textMuted),
                            accent = accent,
                            currentLine = col("editor.lineHighlightBackground", base.currentLine),
                            selectionBg = col("editor.selectionBackground", base.selectionBg),
                            syntaxKeyword = tokenMap["keyword"] ?: base.syntaxKeyword,
                            syntaxType = tokenMap["type"] ?: base.syntaxType,
                            syntaxString = tokenMap["string"] ?: base.syntaxString,
                            syntaxComment = tokenMap["comment"] ?: base.syntaxComment,
                            syntaxNumber = tokenMap["number"] ?: base.syntaxNumber,
                            syntaxFunction = tokenMap["function"] ?: base.syntaxFunction,
                            syntaxPreprocessor = tokenMap["preprocessor"] ?: base.syntaxPreprocessor,
                            syntaxOperator = tokenMap["operator"] ?: base.syntaxOperator,
                            isFromVsix = true
                        )
                    )
                }
            }
        }
        return result
    }

    fun loadImportedSnippets(context: Context): List<VsixSnippet> {
        val snippets = mutableListOf<VsixSnippet>()
        val installed = listInstalled(context).filter { it.enabled && it.snippetCount > 0 }
        for (ext in installed) {
            val extDir = File(rootDir(context), ext.id)
            val pkgFile = File(extDir, "package.json")
            if (!pkgFile.exists()) continue
            runCatching {
                val pkg = JSONObject(pkgFile.readText())
                val arr = pkg.optJSONObject("contributes")?.optJSONArray("snippets") ?: return@runCatching
                for (i in 0 until arr.length()) {
                    val sObj = arr.optJSONObject(i) ?: continue
                    val lang = sObj.optString("language", "")
                    if (lang.isNotBlank() && lang !in listOf("cpp", "c", "cuda-cpp", "plaintext")) continue
                    val relPath = sObj.optString("path", "").removePrefix("./")
                    val snipFile = File(extDir, relPath)
                    if (!snipFile.exists()) continue
                    val root = JSONObject(stripJsonComments(snipFile.readText()))
                    val keys = root.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val item = root.optJSONObject(k) ?: continue
                        val prefixVal = item.opt("prefix")
                        val prefixes = when (prefixVal) {
                            is JSONArray -> (0 until prefixVal.length()).map { prefixVal.optString(it) }
                            is String -> listOf(prefixVal)
                            else -> emptyList()
                        }
                        val bodyVal = item.opt("body")
                        val bodyText = when (bodyVal) {
                            is JSONArray -> (0 until bodyVal.length()).joinToString("\n") { bodyVal.optString(it) }
                            is String -> bodyVal
                            else -> ""
                        }.replace(Regex("\\$\\{\\d+:([^}]*)\\}"), "$1").replace(Regex("\\$\\d+"), "")
                        val desc = item.optString("description", k)
                        prefixes.filter { it.isNotBlank() }.forEach { p ->
                            snippets.add(VsixSnippet(p, bodyText, "$desc (${ext.displayName})", ext.displayName))
                        }
                    }
                }
            }
        }
        return snippets
    }

    private fun extractTokenColors(arr: JSONArray?): Map<String, Color> {
        if (arr == null) return emptyMap()
        val map = mutableMapOf<String, Color>()
        for (i in 0 until arr.length()) {
            val rule = arr.optJSONObject(i) ?: continue
            val fg = rule.optJSONObject("settings")?.optString("foreground", "").orEmpty()
            val color = parseHexColor(fg) ?: continue
            val scopeObj = rule.opt("scope")
            val scopes = when (scopeObj) {
                is String -> scopeObj.split(",").map { it.trim() }
                is JSONArray -> (0 until scopeObj.length()).map { scopeObj.optString(it).trim() }
                else -> emptyList()
            }
            for (sc in scopes) {
                when {
                    sc.startsWith("comment") && !map.containsKey("comment") -> map["comment"] = color
                    sc.startsWith("string") && !map.containsKey("string") -> map["string"] = color
                    (sc.startsWith("keyword.control") || sc == "keyword" || sc.startsWith("storage.type")) && !map.containsKey("keyword") -> map["keyword"] = color
                    (sc.startsWith("entity.name.type") || sc.startsWith("support.type")) && !map.containsKey("type") -> map["type"] = color
                    (sc.startsWith("entity.name.function") || sc.startsWith("support.function")) && !map.containsKey("function") -> map["function"] = color
                    sc.startsWith("constant.numeric") && !map.containsKey("number") -> map["number"] = color
                    sc.startsWith("meta.preprocessor") && !map.containsKey("preprocessor") -> map["preprocessor"] = color
                    sc.startsWith("keyword.operator") && !map.containsKey("operator") -> map["operator"] = color
                }
            }
        }
        return map
    }

    private fun parseHexColor(raw: String): Color? {
        val hex = raw.trim().removePrefix("#")
        if (hex.length != 6 && hex.length != 8) return null
        return runCatching {
            val argb = if (hex.length == 6) {
                (0xFF000000L or hex.toLong(16)).toInt()
            } else {
                // VS Code uses #RRGGBBAA -> Android uses AARRGGBB
                val rgb = hex.substring(0, 6).toLong(16)
                val alpha = hex.substring(6, 8).toLong(16)
                ((alpha shl 24) or rgb).toInt()
            }
            Color(argb)
        }.getOrNull()
    }

    private fun stripJsonComments(src: String): String {
        val out = StringBuilder(src.length)
        var inStr = false
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (c == '"' && (i == 0 || src[i - 1] != '\\')) {
                inStr = !inStr
                out.append(c)
                i++
            } else if (!inStr && c == '/' && i + 1 < src.length && src[i + 1] == '/') {
                while (i < src.length && src[i] != '\n') i++
            } else if (!inStr && c == '/' && i + 1 < src.length && src[i + 1] == '*') {
                i += 2
                while (i + 1 < src.length && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString().replace(Regex(",\\s*([}\\]])"), "$1")
    }
}
