package com.zeyadsaber.glasscodecpp.compiler

import kotlinx.coroutines.Dispatchers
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
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    suspend fun compileAndRun(
        files: Map<String, String>,
        activeFile: String,
        stdinText: String,
        cppStd: String = "c++23",
        optLevel: String = "-O2",
        extraFlags: List<String> = listOf("-Wall", "-Wextra")
    ): CompileResult = withContext(Dispatchers.IO) {
        val entryName = if (activeFile.endsWith(".cpp") || activeFile.endsWith(".cc")) {
            activeFile
        } else {
            files.keys.firstOrNull { it == "main.cpp" }
                ?: files.keys.firstOrNull { it.endsWith(".cpp") }
                ?: activeFile
        }
        val entryCode = files[entryName].orEmpty()
        val headers = files.filterKeys { it != entryName }

        // Split every flag cleanly into individual tokens so g++ never receives "-Wall -Wextra" as 1 option
        val cleanFlags = (listOf("-std=$cppStd", optLevel) + extraFlags)
            .flatMap { it.trim().split(Regex("\\s+")) }
            .filter { it.isNotBlank() }

        try {
            runWandbox(entryCode, headers, stdinText, cleanFlags)
        } catch (primaryErr: Exception) {
            try {
                runGodbolt(entryCode, headers, stdinText, cleanFlags)
            } catch (secondaryErr: Exception) {
                CompileResult(
                    engineName = "Offline / Network Error",
                    exitCode = -1,
                    stdout = "",
                    stderr = "Wandbox: ${primaryErr.message}\nGodbolt: ${secondaryErr.message}\nUse Termux Offline mode for compilation without internet.",
                    compilerDiagnostics = "",
                    elapsedMs = 0
                )
            }
        }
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
