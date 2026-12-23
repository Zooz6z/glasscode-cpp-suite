package com.zeyadsaber.glasscodecpp.compiler

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

object TermuxBridge {
    private const val TERMUX_PKG = "com.termux"
    private const val TERMUX_BASH = "/data/data/com.termux/files/usr/bin/bash"

    fun isTermuxInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(TERMUX_PKG, 0)
            true
        }.getOrDefault(false)
    }

    private fun prepareSharedWorkspace(
        context: Context,
        files: Map<String, String>,
        stdinText: String
    ): File {
        val workspace = File(context.getExternalFilesDir(null), "GlassCodeOffline")
        workspace.mkdirs()
        files.forEach { (relPath, content) ->
            val target = File(workspace, relPath)
            target.parentFile?.mkdirs()
            target.writeText(content)
        }
        File(workspace, ".glasscode_stdin.txt").writeText(stdinText)
        listOf(
            ".glasscode_started",
            ".glasscode_done",
            ".glasscode_stdout",
            ".glasscode_stderr",
            ".glasscode_compile",
            ".glasscode_exit"
        ).forEach { File(workspace, it).delete() }
        return workspace
    }

    private fun resolveEntry(files: Map<String, String>, activeFile: String): String {
        return if (activeFile.endsWith(".cpp") || activeFile.endsWith(".cc") || activeFile.endsWith(".c")) {
            activeFile
        } else {
            files.keys.firstOrNull { it == "main.cpp" }
                ?: files.keys.firstOrNull { it.endsWith(".cpp") || it.endsWith(".c") }
                ?: activeFile
        }
    }

    /**
     * Runs offline ARM64 clang++ silently via Termux RUN_COMMAND background service.
     * Uses a 1.8s fast handshake (.glasscode_started) so it NEVER stalls 20s if
     * allow-external-apps is not yet enabled in Termux.
     */
    suspend fun runOfflineCapture(
        context: Context,
        files: Map<String, String>,
        activeFile: String,
        stdinText: String,
        cppStd: String = "c++23",
        optLevel: String = "-O2",
        extraFlags: String = "-Wall -Wextra",
        timeoutSec: Int = 20
    ): Result<CompileResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isTermuxInstalled(context)) {
                error("Termux is not installed")
            }
            val t0 = System.currentTimeMillis()
            val workspace = prepareSharedWorkspace(context, files, stdinText)
            val entry = resolveEntry(files, activeFile)
            val compiler = if (entry.endsWith(".c")) "clang" else "clang++"
            val stdFlag = if (entry.endsWith(".c")) "" else "-std=$cppStd"
            val cleanExtra = extraFlags.trim()

            val script = """
                cd '${workspace.absolutePath}'
                touch .glasscode_started
                BIN="${'$'}TMPDIR/glasscode_bin"
                rm -f "${'$'}BIN"
                $compiler $stdFlag $optLevel $cleanExtra -I. -Iinclude '$entry' -o "${'$'}BIN" 2> .glasscode_compile
                C_EXIT=${'$'}?
                if [ ${'$'}C_EXIT -ne 0 ]; then
                    echo "${'$'}C_EXIT" > .glasscode_exit
                    touch .glasscode_done
                    exit 0
                fi
                chmod +x "${'$'}BIN"
                timeout ${timeoutSec}s "${'$'}BIN" < .glasscode_stdin.txt > .glasscode_stdout 2> .glasscode_stderr
                echo "${'$'}?" > .glasscode_exit
                touch .glasscode_done
            """.trimIndent()

            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName(TERMUX_PKG, "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", workspace.absolutePath)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            }
            context.startService(intent)

            // Phase 1: Fast 1.8s handshake check (prevents 20s stall when Termux external-apps isn't enabled)
            val startedFile = File(workspace, ".glasscode_started")
            val handshakeDeadline = System.currentTimeMillis() + 1800L
            while (!startedFile.exists() && System.currentTimeMillis() < handshakeDeadline) {
                delay(80)
            }
            if (!startedFile.exists()) {
                error(
                    "Termux did not accept background command. Run once in Termux:\n" +
                        "pkg install clang -y && mkdir -p ~/.termux && echo 'allow-external-apps = true' >> ~/.termux/termux.properties && termux-reload-settings"
                )
            }

            // Phase 2: Wait for compilation + execution completion
            val doneFile = File(workspace, ".glasscode_done")
            val deadline = System.currentTimeMillis() + (timeoutSec * 1000L)
            while (!doneFile.exists() && System.currentTimeMillis() < deadline) {
                delay(80)
            }

            if (!doneFile.exists()) {
                error("Termux compilation/execution timed out after ${timeoutSec}s")
            }

            val exitCode = File(workspace, ".glasscode_exit").takeIf { it.exists() }?.readText()?.trim()?.toIntOrNull() ?: 1
            val stdout = File(workspace, ".glasscode_stdout").takeIf { it.exists() }?.readText().orEmpty()
            val stderr = File(workspace, ".glasscode_stderr").takeIf { it.exists() }?.readText().orEmpty()
            val diag = File(workspace, ".glasscode_compile").takeIf { it.exists() }?.readText().orEmpty()

            CompileResult(
                engineName = "Termux Offline ARM64 ($compiler)",
                exitCode = exitCode,
                stdout = stdout,
                stderr = stderr,
                compilerDiagnostics = diag,
                elapsedMs = System.currentTimeMillis() - t0
            )
        }
    }

    fun runInteractiveInTermux(
        context: Context,
        files: Map<String, String>,
        activeFile: String,
        cppStd: String = "c++23",
        optLevel: String = "-O2",
        extraFlags: String = "-Wall -Wextra"
    ): Result<String> = runCatching {
        val workspace = prepareSharedWorkspace(context, files, "")
        val entry = resolveEntry(files, activeFile)
        val compiler = if (entry.endsWith(".c")) "clang" else "clang++"
        val stdFlag = if (entry.endsWith(".c")) "" else "-std=$cppStd"
        val cmd = "cd '${workspace.absolutePath}' && $compiler $stdFlag $optLevel $extraFlags -I. -Iinclude '$entry' -o \"\$TMPDIR/glasscode_bin\" && \"\$TMPDIR/glasscode_bin\"; echo ''; read -p 'Press Enter to close...'"

        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName(TERMUX_PKG, "com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH", TERMUX_BASH)
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", cmd))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", workspace.absolutePath)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
        }
        context.startService(intent)
        "Launched interactive Termux ARM64 terminal for $entry"
    }

    suspend fun tryDirectLocalCompile(
        context: Context,
        compilerPath: String,
        files: Map<String, String>,
        activeFile: String,
        stdinText: String,
        cppStd: String,
        optLevel: String,
        extraFlags: String,
        timeoutSec: Int
    ): Result<CompileResult> = withContext(Dispatchers.IO) {
        runCatching {
            val bin = File(compilerPath.trim())
            require(bin.exists() && bin.canExecute()) { "Compiler binary not executable: $compilerPath" }
            val t0 = System.currentTimeMillis()
            val work = File(context.cacheDir, "local_build").apply { mkdirs() }
            files.forEach { (rel, txt) ->
                val f = File(work, rel)
                f.parentFile?.mkdirs()
                f.writeText(txt)
            }
            val entry = resolveEntry(files, activeFile)
            val outBin = File(work, "app_out")
            val flags = listOf(bin.absolutePath, "-std=$cppStd", optLevel, "-I.", "-Iinclude", entry, "-o", outBin.absolutePath) +
                extraFlags.trim().split(Regex("\\s+")).filter { it.isNotBlank() }

            val compProc = ProcessBuilder(flags).directory(work).redirectErrorStream(true).start()
            val compOut = compProc.inputStream.bufferedReader().readText()
            compProc.waitFor(timeoutSec.toLong(), TimeUnit.SECONDS)
            if (compProc.exitValue() != 0) {
                return@runCatching CompileResult(
                    engineName = "Local Native (${bin.name})",
                    exitCode = compProc.exitValue(),
                    stdout = "",
                    stderr = "",
                    compilerDiagnostics = compOut,
                    elapsedMs = System.currentTimeMillis() - t0
                )
            }

            val runProc = ProcessBuilder(outBin.absolutePath).directory(work).start()
            runProc.outputStream.bufferedWriter().use { it.write(stdinText) }
            val finished = runProc.waitFor(timeoutSec.toLong(), TimeUnit.SECONDS)
            if (!finished) {
                runProc.destroyForcibly()
                error("Execution timed out after ${timeoutSec}s")
            }
            CompileResult(
                engineName = "Local Native (${bin.name})",
                exitCode = runProc.exitValue(),
                stdout = runProc.inputStream.bufferedReader().readText(),
                stderr = runProc.errorStream.bufferedReader().readText(),
                compilerDiagnostics = compOut,
                elapsedMs = System.currentTimeMillis() - t0
            )
        }
    }
}
