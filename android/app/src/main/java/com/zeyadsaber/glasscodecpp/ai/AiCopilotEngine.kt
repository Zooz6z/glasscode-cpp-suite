package com.zeyadsaber.glasscodecpp.ai

import com.zeyadsaber.glasscodecpp.data.GlassSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AiProviderPreset(
    val name: String,
    val baseUrl: String,
    val defaultModel: String
)

enum class AiAction(val label: String) {
    EXPLAIN("Explain Code"),
    FIX_ERROR("Fix Compiler Error"),
    OPTIMIZE("Optimize Complexity"),
    GENERATE_TESTS("Generate Edge Tests"),
    ADD_COMMENTS("Add Clean Comments")
}

object AiCopilotEngine {
    val PRESETS = listOf(
        AiProviderPreset("Custom", "https://api.openai.com/v1", "gpt-4o-mini"),
        AiProviderPreset("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
        AiProviderPreset("DeepSeek", "https://api.deepseek.com/v1", "deepseek-coder"),
        AiProviderPreset("OpenRouter", "https://openrouter.ai/api/v1", "qwen/qwen-2.5-coder-32b-instruct"),
        AiProviderPreset("Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile"),
        AiProviderPreset("Ollama Local", "http://127.0.0.1:11434/v1", "qwen2.5-coder:7b")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private fun buildEndpoint(baseUrl: String, path: String): String {
        val clean = baseUrl.trim().trimEnd('/')
        return if (clean.endsWith("/chat/completions")) clean else "$clean$path"
    }

    suspend fun requestInlineCompletion(
        prefix: String,
        suffix: String,
        fileName: String,
        settings: GlassSettings
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (!settings.aiEnabled) error("AI Copilot is disabled in Settings.")
            if (settings.aiBaseUrl.isBlank()) error("Set your AI Base URL in Settings → AI Copilot.")
            val isLocal = settings.aiBaseUrl.contains("127.0.0.1") || settings.aiBaseUrl.contains("localhost")
            if (!isLocal && settings.aiApiKey.isBlank()) {
                error("Add your API Key in Settings → AI Copilot.")
            }

            val trimmedPrefix = if (prefix.length > 2600) prefix.takeLast(2600) else prefix
            val trimmedSuffix = if (suffix.length > 700) suffix.take(700) else suffix

            val userMsg = buildString {
                append("File: ").append(fileName).append('\n')
                append("Complete the C++ code strictly at <CURSOR>. Output ONLY the raw continuation to insert at <CURSOR> (1 to 4 lines max), no markdown fences, no commentary.\n\n")
                append(trimmedPrefix)
                append("<CURSOR>")
                append(trimmedSuffix)
            }

            val raw = callChatCompletions(
                settings = settings,
                systemPrompt = settings.aiSystemPrompt,
                userPrompt = userMsg,
                maxTokens = settings.aiMaxTokens.coerceAtMost(200),
                temperature = settings.aiTemperature
            )
            cleanInlineCode(raw)
        }
    }

    suspend fun askAssistant(
        action: AiAction?,
        code: String,
        compilerError: String,
        customQuestion: String,
        settings: GlassSettings
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (settings.aiBaseUrl.isBlank()) error("Configure AI Base URL in Settings → AI Copilot.")
            val isLocal = settings.aiBaseUrl.contains("127.0.0.1") || settings.aiBaseUrl.contains("localhost")
            if (!isLocal && settings.aiApiKey.isBlank()) error("Configure API Key in Settings → AI Copilot.")

            val prompt = when (action) {
                AiAction.EXPLAIN -> "Explain what this C++ code does, its time & space complexity, and any subtle bugs:\n\n```cpp\n$code\n```"
                AiAction.FIX_ERROR -> "Fix the following C++ compiler/runtime error concisely and return the corrected code:\n\nError:\n$compilerError\n\nCode:\n```cpp\n$code\n```"
                AiAction.OPTIMIZE -> "Optimize this C++ code for competitive programming (ECPC) performance and clean C++23 style:\n\n```cpp\n$code\n```"
                AiAction.GENERATE_TESTS -> "Generate 3 tricky stdin test cases (edge cases + expected stdout) for this C++ code:\n\n```cpp\n$code\n```"
                AiAction.ADD_COMMENTS -> "Add concise, helpful comments to this C++ code without altering its logic:\n\n```cpp\n$code\n```"
                null -> buildString {
                    append(customQuestion)
                    if (code.isNotBlank()) {
                        append("\n\nCurrent C++ file:\n```cpp\n").append(code.take(4500)).append("\n```")
                    }
                }
            }

            callChatCompletions(
                settings = settings,
                systemPrompt = "You are GlassCode C++ AI Assistant. Be concise, accurate, and C++23-focused.",
                userPrompt = prompt,
                maxTokens = 700,
                temperature = 0.25f
            )
        }
    }

    suspend fun testConnection(settings: GlassSettings): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val t0 = System.currentTimeMillis()
            val reply = callChatCompletions(
                settings = settings,
                systemPrompt = "Reply with OK only.",
                userPrompt = "Ping",
                maxTokens = 8,
                temperature = 0f
            )
            val ms = System.currentTimeMillis() - t0
            "Connected (${ms} ms) • Model: ${settings.aiModel} • Reply: ${reply.take(24)}"
        }
    }

    private fun callChatCompletions(
        settings: GlassSettings,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int,
        temperature: Float
    ): String {
        val url = buildEndpoint(settings.aiBaseUrl, "/chat/completions")
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userPrompt))

        val body = JSONObject()
            .put("model", settings.aiModel.ifBlank { "gpt-4o-mini" })
            .put("messages", messages)
            .put("max_tokens", maxTokens)
            .put("temperature", temperature.toDouble())
            .put("stream", false)

        val reqBuilder = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA))

        if (settings.aiApiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer ${settings.aiApiKey.trim()}")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            val rawText = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code}: ${rawText.take(240)}")
            }
            val json = JSONObject(rawText)
            val choices = json.optJSONArray("choices") ?: error("No choices returned by AI provider")
            if (choices.length() == 0) error("Empty AI response")
            val first = choices.getJSONObject(0)
            val msg = first.optJSONObject("message")?.optString("content", "")
                ?: first.optString("text", "")
            return msg.trim()
        }
    }

    private fun cleanInlineCode(raw: String): String {
        var s = raw.trim()
        if (s.startsWith("```")) {
            s = s.substringAfter('\n', s)
            if (s.endsWith("```")) s = s.removeSuffix("```")
        }
        return s.replace("<CURSOR>", "").trimEnd()
    }
}
