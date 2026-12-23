package com.zeyadsaber.glasscodecpp.compiler

import android.content.Context
import com.zeyadsaber.glasscodecpp.data.ExecutionMode
import com.zeyadsaber.glasscodecpp.data.GlassSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CompileResult(
    val engineName: String,
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val compilerDiagnostics: String,
    val elapsedMs: Long
)

object CppCompilerEngine {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    suspend fun compileAndRun(
        context: Context,
        files: Map<String, String>,
        activeFile: String,
        stdinText: String,
        settings: GlassSettings
    ): CompileResult = withContext(Dispatchers.IO) {
        val entryName = if (activeFile.endsWith(".cpp") || activeFile.endsWith(".cc") || activeFile.endsWith(".c")) {
            activeFile
        } else {
            files.keys.firstOrNull { it == "main.cpp" }
                ?: files.keys.firstOrNull { it.endsWith(".cpp") || it.endsWith(".c") }
                ?: activeFile
        }
        val entryCode = files[entryName].orEmpty()
        val headers = files.filterKeys { it != entryName }

        val extraList = settings.extraFlags.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val cleanFlags = (listOf("-std=${settings.cppStandard}", settings.optLevel, "-I.", "-Iinclude") + extraList)
            .flatMap { it.trim().split(Regex("\\s+")) }
            .filter { it.isNotBlank() }

        if (settings.customCompilerPath.isNotBlank()) {
            val local = TermuxBridge.tryDirectLocalCompile(
                context = context,
                compilerPath = settings.customCompilerPath,
                files = files,
                activeFile = entryName,
                stdinText = stdinText,
                cppStd = settings.cppStandard,
                optLevel = settings.optLevel,
                extraFlags = settings.extraFlags,
                timeoutSec = settings.executionTimeoutSec
            )
            if (local.isSuccess) return@withContext local.getOrThrow()
        }

        when (settings.executionMode) {
            ExecutionMode.OFFLINE_BUILTIN -> {
                OfflineCppEngine.evaluateSubset(entryCode, stdinText)
            }
            ExecutionMode.OFFLINE_TERMUX -> {
                val res = TermuxBridge.runOfflineCapture(
                    context = context,
                    files = files,
                    activeFile = entryName,
                    stdinText = stdinText,
                    cppStd = settings.cppStandard,
                    optLevel = settings.optLevel,
                    extraFlags = settings.extraFlags,
                    timeoutSec = settings.executionTimeoutSec
                )
                res.getOrElse { err ->
                    CompileResult(
                        engineName = "Termux Offline Error",
                        exitCode = -1,
                        stdout = "",
                        stderr = err.message ?: "Termux offline compilation failed",
                        compilerDiagnostics = "Run once in Termux:\npkg install clang -y && mkdir -p ~/.termux && echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings",
                        elapsedMs = 0
                    )
                }
            }
            ExecutionMode.CLOUD_WANDBOX -> {
                runCatching { runWandbox(entryCode, headers, stdinText, cleanFlags) }.getOrElse { err ->
                    CompileResult("Wandbox Error", -1, "", err.message.orEmpty(), "", 0)
                }
            }
            ExecutionMode.CLOUD_GODBOLT -> {
                runCatching { runGodbolt(entryCode, headers, stdinText, cleanFlags) }.getOrElse { err ->
                    CompileResult("Godbolt Error", -1, "", err.message.orEmpty(), "", 0)
                }
            }
            ExecutionMode.AUTO -> {
                // 1. Fast Termux Offline ARM64 check (1.8s handshake, ~1s compile when configured!)
                if (settings.termuxBackgroundCapture && TermuxBridge.isTermuxInstalled(context)) {
                    val offline = TermuxBridge.runOfflineCapture(
                        context = context,
                        files = files,
                        activeFile = entryName,
                        stdinText = stdinText,
                        cppStd = settings.cppStandard,
                        optLevel = settings.optLevel,
                        extraFlags = settings.extraFlags,
                        timeoutSec = settings.executionTimeoutSec
                    )
                    if (offline.isSuccess) return@withContext offline.getOrThrow()
                }
                // 2. Race Godbolt GCC 14.2 & Wandbox GCC HEAD in parallel — fastest response wins!
                raceCloudCompilers(entryCode, headers, stdinText, cleanFlags)
                    ?: OfflineCppEngine.evaluateSubset(entryCode, stdinText)
            }
        }
    }

    private suspend fun raceCloudCompilers(
        code: String,
        headers: Map<String, String>,
        stdinText: String,
        flags: List<String>
    ): CompileResult? = coroutineScope {
        val ch = Channel<Result<CompileResult>>(capacity = 2)
        val jobGodbolt = launch(Dispatchers.IO) {
            ch.trySend(runCatching { runGodbolt(code, headers, stdinText, flags) })
        }
        val jobWandbox = launch(Dispatchers.IO) {
            ch.trySend(runCatching { runWandbox(code, headers, stdinText, flags) })
        }

        var winner: CompileResult? = null
        repeat(2) {
            val r = ch.receive()
            if (r.isSuccess && winner == null) {
                winner = r.getOrNull()
                jobGodbolt.cancel()
                jobWandbox.cancel()
                return@coroutineScope winner
            }
        }
        winner
    }

    private fun runWandbox(
        code: String,
        headers: Map<String, String>,
        stdinText: String,
        flags: List<String>
    ): CompileResult {
        val codesArr = JSONArray()
        headers.forEach { (name, content) ->
            codesArr.put(JSONObject().put("file", name).put("code", content))
        }
        val body = JSONObject()
            .put("compiler", "gcc-head")
            .put("code", code)
            .put("codes", codesArr)
            .put("stdin", stdinText)
            .put("compiler-option-raw", flags.joinToString("\n"))

        val req = Request.Builder()
            .url("https://wandbox.org/api/compile.json")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()

        val t0 = System.currentTimeMillis()
        client.newCall(req).execute().use { resp ->
            val elapsed = System.currentTimeMillis() - t0
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val json = JSONObject(resp.body?.string().orEmpty())
            val exitCode = json.optString("status", "0").toIntOrNull() ?: 1
            return CompileResult(
                engineName = "Wandbox GCC HEAD",
                exitCode = exitCode,
                stdout = json.optString("program_output", ""),
                stderr = json.optString("program_error", ""),
                compilerDiagnostics = json.optString("compiler_error", json.optString("compiler_message", "")),
                elapsedMs = elapsed
            )
        }
    }

    private fun runGodbolt(
        code: String,
        headers: Map<String, String>,
        stdinText: String,
        flags: List<String>
    ): CompileResult {
        val filesArr = JSONArray()
        headers.forEach { (name, content) ->
            filesArr.put(JSONObject().put("filename", name).put("contents", content))
        }
        val options = JSONObject()
            .put("userArguments", flags.joinToString(" "))
            .put("executeParameters", JSONObject().put("args", JSONArray()).put("stdin", stdinText))
            .put("compilerOptions", JSONObject().put("executorRequest", true))
            .put("filters", JSONObject().put("execute", true))
            .put("files", filesArr)

        val body = JSONObject()
            .put("source", code)
            .put("compiler", "g142")
            .put("lang", "c++")
            .put("options", options)
            .put("allowStoreCodeDebug", false)

        val req = Request.Builder()
            .url("https://godbolt.org/api/compiler/g142/compile")
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()

        val t0 = System.currentTimeMillis()
        client.newCall(req).execute().use { resp ->
            val elapsed = System.currentTimeMillis() - t0
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val json = JSONObject(resp.body?.string().orEmpty())
            fun joinLines(arr: JSONArray?): String {
                if (arr == null) return ""
                return (0 until arr.length()).joinToString("\n") { arr.optJSONObject(it)?.optString("text", "").orEmpty() }
            }
            val build = json.optJSONObject("buildResult")
            val exec = json.optJSONObject("execResult") ?: json
            val codeOut = if (build != null && build.optInt("code", 0) != 0) build.optInt("code") else exec.optInt("code", 0)
            return CompileResult(
                engineName = "Godbolt GCC 14.2",
                exitCode = codeOut,
                stdout = joinLines(exec.optJSONArray("stdout")),
                stderr = joinLines(exec.optJSONArray("stderr")),
                compilerDiagnostics = joinLines(build?.optJSONArray("stderr") ?: json.optJSONArray("stderr")),
                elapsedMs = elapsed
            )
        }
    }
}
