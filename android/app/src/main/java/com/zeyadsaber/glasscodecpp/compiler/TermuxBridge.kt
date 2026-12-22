package com.zeyadsaber.glasscodecpp.compiler

import android.content.Context
import android.content.Intent
import java.io.File

object TermuxBridge {
    fun runOfflineInTermux(context: Context, files: Map<String, String>, activeFile: String): Result<String> {
        return runCatching {
            val workspace = File(context.getExternalFilesDir(null), "GlassCodeWorkspace")
            workspace.mkdirs()
            files.forEach { (name, content) ->
                File(workspace, name).writeText(content)
            }
            val entry = if (activeFile.endsWith(".cpp")) activeFile else "main.cpp"
            val cmd = "cd '${workspace.absolutePath}' && clang++ -std=c++23 -O2 -Wall -Wextra '$entry' -o app_out && ./app_out; echo ''; read -p 'Press Enter to close...'"

            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", cmd))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", workspace.absolutePath)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
            }
            context.startService(intent)
            "Launched offline ARM64 compilation in Termux for $entry"
        }
    }
}
