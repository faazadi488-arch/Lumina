package com.example.data

import kotlinx.coroutines.delay

/**
 * Single abstraction for all generative AI capabilities in Lumina.
 *
 * When Firebase AI Logic is enabled in AI Studio, this interface can be wired
 * directly to Firebase.ai without changing any ViewModels or UI screens.
 */
interface AiRepository {
    val isLiveAiEnabled: Boolean
    val statusNotice: String

    suspend fun translatePassage(text: String, targetLanguage: String): AiResult<String>
    suspend fun suggestBookTags(title: String, author: String, sampleExcerpt: String): AiResult<List<String>>
    suspend fun summarizeChapter(chapterTitle: String, chapterText: String): AiResult<String>
}

sealed class AiResult<out T> {
    data class Success<T>(val data: T, val isPlaceholder: Boolean = false) : AiResult<T>()
    data class Error(val message: String) : AiResult<Nothing>()
}

class PlaceholderAiRepository : AiRepository {
    override val isLiveAiEnabled: Boolean = false
    override val statusNotice: String =
        "Placeholder preview — live AI translation, smart tagging, and chapter summaries require Firebase AI Logic."

    override suspend fun translatePassage(text: String, targetLanguage: String): AiResult<String> {
        delay(220)
        val preview = when (targetLanguage.lowercase()) {
            "spanish" -> "[Placeholder · $targetLanguage] ${text.take(140)}"
            "japanese" -> "[プレースホルダー · $targetLanguage] ${text.take(120)}"
            "french" -> "[Aperçu fictif · $targetLanguage] ${text.take(140)}"
            "german" -> "[Platzhalter · $targetLanguage] ${text.take(140)}"
            "korean" -> "[임시 미리보기 · $targetLanguage] ${text.take(120)}"
            else -> "[Placeholder · $targetLanguage] ${text.take(140)}"
        }
        return AiResult.Success(
            data = "$preview\n(Enable Firebase AI Logic for real Gemini translations.)",
            isPlaceholder = true
        )
    }

    override suspend fun suggestBookTags(
        title: String,
        author: String,
        sampleExcerpt: String,
    ): AiResult<List<String>> {
        delay(180)
        val combined = "$title $author $sampleExcerpt".lowercase()
        val inferred = buildList {
            if ("lighthouse" in combined || "sea" in combined || "ocean" in combined) add("Maritime")
            if ("eclipse" in combined || "star" in combined || "observatory" in combined) add("Sci-Fi")
            if ("mana" in combined || "level" in combined || "cultivation" in combined || "dungeon" in combined) add("LitRPG")
            if ("dragon" in combined || "magic" in combined || "kingdom" in combined) add("Fantasy")
            if ("mystery" in combined || "shadow" in combined || "secret" in combined) add("Mystery")
            add("Sample Tag")
        }.distinct().take(4)
        return AiResult.Success(data = inferred, isPlaceholder = true)
    }

    override suspend fun summarizeChapter(
        chapterTitle: String,
        chapterText: String,
    ): AiResult<String> {
        delay(200)
        val firstSentence = chapterText.split(Regex("(?<=[.!?])\\s+")).firstOrNull { it.length > 25 }
            ?: chapterTitle
        return AiResult.Success(
            data = "[Placeholder Summary] In \"$chapterTitle\": ${firstSentence.take(160)} — Enable Firebase AI Logic for full Gemini chapter recaps.",
            isPlaceholder = true
        )
    }
}
