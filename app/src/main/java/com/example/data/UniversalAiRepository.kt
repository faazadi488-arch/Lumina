package com.example.data

import com.example.engine.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class AiProviderPreset(
    val id: String,
    val label: String,
    val defaultEndpoint: String,
    val defaultModel: String,
    val protocol: String, // "openai", "gemini", "anthropic"
    val requiresKey: Boolean = true,
    val isFreeTier: Boolean = false,
    val tierNote: String = "Paid API · switch anytime",
) {
    GEMINI("gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash", "gemini", isFreeTier = true, tierNote = "Free tier available (Google AI Studio) · switch anytime"),
    GROQ("groq", "Groq", "https://api.groq.com/openai/v1/chat/completions", "llama-3.3-70b-versatile", "openai", isFreeTier = true, tierNote = "Free tier available (console.groq.com) · fast Llama 3.3"),
    OPENROUTER("openrouter", "OpenRouter", "https://openrouter.ai/api/v1/chat/completions", "meta-llama/llama-3.3-70b-instruct:free", "openai", isFreeTier = true, tierNote = "Has free models ending in :free (openrouter.ai)"),
    MISTRAL("mistral", "Mistral", "https://api.mistral.ai/v1/chat/completions", "mistral-small-latest", "openai", isFreeTier = true, tierNote = "Free Experiment tier available (console.mistral.ai)"),
    OPENAI("openai", "OpenAI", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini", "openai"),
    ANTHROPIC("anthropic", "Claude", "https://api.anthropic.com/v1/messages", "claude-3-5-haiku-latest", "anthropic"),
    DEEPSEEK("deepseek", "DeepSeek", "https://api.deepseek.com/v1/chat/completions", "deepseek-chat", "openai"),
    TOGETHER("together", "Together", "https://api.together.xyz/v1/chat/completions", "meta-llama/Llama-3.3-70B-Instruct-Turbo", "openai"),
    CUSTOM("custom", "Custom / Local", "http://localhost:11434/v1/chat/completions", "llama3.2", "openai", requiresKey = false, isFreeTier = true, tierNote = "Free local (Ollama / LM Studio) or any OpenAI-compatible URL");

    companion object {
        fun fromId(id: String): AiProviderPreset = entries.firstOrNull { it.id == id } ?: GEMINI
    }
}

/**
 * Universal BYOK (Bring Your Own Key) AI repository supporting OpenAI, Groq, Gemini,
 * Anthropic Claude, OpenRouter, DeepSeek, Mistral, Together AI, and any custom
 * OpenAI-compatible endpoint (Ollama, LM Studio, vLLM, etc.).
 */
class UniversalAiRepository(
    private val settingsProvider: () -> ReaderSettings,
) : AiRepository {

    private val client by lazy {
        SharedHttpClient.instance.newBuilder()
            .readTimeout(35, TimeUnit.SECONDS)
            .build()
    }

    override val isLiveAiEnabled: Boolean
        get() {
            val s = settingsProvider()
            val preset = AiProviderPreset.fromId(s.aiProvider)
            return !preset.requiresKey || s.aiApiKey.isNotBlank()
        }

    override val statusNotice: String
        get() {
            val s = settingsProvider()
            val preset = AiProviderPreset.fromId(s.aiProvider)
            return if (isLiveAiEnabled) {
                "${preset.label} active · ${s.aiModel.ifBlank { preset.defaultModel }}"
            } else {
                "Add your API key in Studio → Stats & Sync → AI Provider to enable translation, tagging & recaps."
            }
        }

    override suspend fun translatePassage(text: String, targetLanguage: String): AiResult<String> {
        val system = "You are a literary translator. Translate faithfully and naturally into $targetLanguage. Return ONLY the translated text without quotes, notes, or preamble."
        return dispatch(system = system, user = text.take(3000), maxTokens = 900)
    }

    override suspend fun suggestBookTags(
        title: String,
        author: String,
        sampleExcerpt: String,
    ): AiResult<List<String>> {
        val system = "Return 3 to 5 concise 1-to-2 word genre or mood tags for this book as a single comma-separated line with no extra commentary."
        val prompt = "Title: $title\nAuthor: $author\nExcerpt: ${sampleExcerpt.take(1200)}"
        return when (val res = dispatch(system = system, user = prompt, maxTokens = 80)) {
            is AiResult.Success -> {
                val tags = res.data.split(",", "\n", ";")
                    .map { it.trim().trim('-', '*', '•', '.', '"') }
                    .filter { it.length in 2..28 }
                    .distinct()
                    .take(5)
                if (tags.isEmpty()) AiResult.Error("Model returned no tags.")
                else AiResult.Success(tags, isPlaceholder = false)
            }
            is AiResult.Error -> res
        }
    }

    override suspend fun summarizeChapter(
        chapterTitle: String,
        chapterText: String,
    ): AiResult<String> {
        val system = "You are a concise book recap assistant. Summarize the chapter in 2-3 clear sentences without spoiling future chapters. Return only the recap."
        val prompt = "Chapter: $chapterTitle\n\n${chapterText.take(6000)}"
        return dispatch(system = system, user = prompt, maxTokens = 240)
    }

    suspend fun testConnection(): AiResult<String> =
        dispatch(system = "Reply with OK only.", user = "Say OK", maxTokens = 16)

    private suspend fun dispatch(
        system: String,
        user: String,
        maxTokens: Int,
    ): AiResult<String> = withContext(Dispatchers.IO) {
        val s = settingsProvider()
        val preset = AiProviderPreset.fromId(s.aiProvider)
        val key = s.aiApiKey.trim()
        val model = s.aiModel.trim().ifBlank { preset.defaultModel }
        val baseUrl = s.aiBaseUrl.trim().ifBlank { preset.defaultEndpoint }

        if (preset.requiresKey && key.isBlank()) {
            return@withContext AiResult.Error(
                "No API key saved for ${preset.label}. Add one in Studio → Stats & Sync → AI Provider."
            )
        }
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            return@withContext AiResult.Error("Invalid endpoint URL. Must start with http:// or https://")
        }

        try {
            when (preset.protocol) {
                "gemini" -> callGeminiRest(baseUrl, model, key, system, user, maxTokens)
                "anthropic" -> callAnthropicRest(baseUrl, model, key, system, user, maxTokens)
                else -> callOpenAiCompatible(baseUrl, model, key, system, user, maxTokens)
            }
        } catch (e: Exception) {
            AiResult.Error(e.localizedMessage ?: "AI request failed.")
        }
    }

    private fun callOpenAiCompatible(
        endpoint: String,
        model: String,
        apiKey: String,
        system: String,
        user: String,
        maxTokens: Int,
    ): AiResult<String> {
        val finalUrl = if (endpoint.endsWith("/chat/completions")) endpoint else {
            val clean = endpoint.trimEnd('/')
            if (clean.endsWith("/v1")) "$clean/chat/completions" else "$clean/v1/chat/completions"
        }
        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.3)
            .put("max_tokens", maxTokens)
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
        val reqBuilder = Request.Builder()
            .url(finalUrl)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (apiKey.isNotBlank()) reqBuilder.header("Authorization", "Bearer $apiKey")

        return client.newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { resp.message }
                return@use AiResult.Error("HTTP ${resp.code}: $msg")
            }
            val text = JSONObject(raw)
                .optJSONArray("choices")
                ?.optJSONObject(0)
                ?.optJSONObject("message")
                ?.optString("content")
                ?.trim()
                .orEmpty()
            if (text.isBlank()) AiResult.Error("Empty response from provider.") else AiResult.Success(text)
        }
    }

    private fun callGeminiRest(
        baseUrl: String,
        model: String,
        apiKey: String,
        system: String,
        user: String,
        maxTokens: Int,
    ): AiResult<String> {
        val url = "${baseUrl.trimEnd('/')}/models/$model:generateContent"
        val payload = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system)))
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", user)))
                )
            )
            .put("generationConfig", JSONObject().put("maxOutputTokens", maxTokens).put("temperature", 0.3))

        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { resp.message }
                return@use AiResult.Error("Gemini HTTP ${resp.code}: $msg")
            }
            val text = JSONObject(raw)
                .optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()
                .orEmpty()
            if (text.isBlank()) AiResult.Error("Empty response from Gemini.") else AiResult.Success(text)
        }
    }

    private fun callAnthropicRest(
        endpoint: String,
        model: String,
        apiKey: String,
        system: String,
        user: String,
        maxTokens: Int,
    ): AiResult<String> {
        val url = if (endpoint.endsWith("/messages")) endpoint else "${endpoint.trimEnd('/')}/v1/messages"
        val payload = JSONObject()
            .put("model", model)
            .put("max_tokens", maxTokens)
            .put("system", system)
            .put(
                "messages",
                JSONArray().put(JSONObject().put("role", "user").put("content", user))
            )
        val req = Request.Builder()
            .url(url)
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return client.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val msg = runCatching {
                    JSONObject(raw).optJSONObject("error")?.optString("message")
                }.getOrNull().orEmpty().ifBlank { resp.message }
                return@use AiResult.Error("Claude HTTP ${resp.code}: $msg")
            }
            val text = JSONObject(raw)
                .optJSONArray("content")
                ?.optJSONObject(0)
                ?.optString("text")
                ?.trim()
                .orEmpty()
            if (text.isBlank()) AiResult.Error("Empty response from Claude.") else AiResult.Success(text)
        }
    }
}
