package com.example.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.data.AmbientSoundType
import com.example.data.PronunciationRuleEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.sin
import kotlin.random.Random

private val NON_WHITESPACE_REGEX = Regex("""\S+""")

private data class CompiledPronunciationRule(
    val pattern: String,
    val replacement: String,
    val regex: Regex?,
)

data class TtsUiState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val chapterIndex: Int = 0,
    val paragraphIndex: Int = 0,
    val wordStartChar: Int = -1,
    val wordEndChar: Int = -1,
    val activeWord: String = "",
    val sleepSecondsRemaining: Int = 0,
    val speed: Float = 1.0f,
    val engineMessage: String = "",
)

/**
 * Glowing word-by-word TTS engine with:
 * - Exact UtteranceProgressListener.onRangeStart sync (plus smooth adaptive cadence fallback)
 * - Regex-friendly Custom Pronunciation Dictionary
 * - Smart Auto-Skip for Web Novel clutter (author notes, ***, ---)
 * - Multi-voice pitch shift for dialogue in quotation marks
 * - Auto-rewind on resume (1 paragraph / sentence)
 * - TTS speed auto-adjustment by sentence density
 * - Gradual fade-out sleep timer
 */
class GlowingTtsEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val onChapterFinished: () -> Unit,
) {
    private var tts: TextToSpeech? = null
    private var paragraphs: List<String> = emptyList()
    private var compiledRules: List<CompiledPronunciationRule> = emptyList()

    private val _state = MutableStateFlow(TtsUiState())
    val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private var baseSpeed = 1.0f
    private var basePitch = 1.0f
    private var dialogueShift = true
    private var autoSkipClutter = true
    private var densityAdjust = true
    private var autoRewindSeconds = 4
    private var autoNextChapter = true

    private var lastPauseTimestamp = 0L
    private var receivedRangeCallbackForCurrent = false
    private var fallbackJob: Job? = null
    private var sleepJob: Job? = null
    private var fadeVolume = 1.0f
    private var activeSpeakToken = 0

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                _state.value = _state.value.copy(isReady = true, engineMessage = "")
                attachListener()
            } else {
                _state.value = _state.value.copy(
                    isReady = false,
                    engineMessage = "Device TTS unavailable — visual glowing cadence active."
                )
            }
        }
    }

    private fun attachListener() {
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                receivedRangeCallbackForCurrent = false
            }

            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                val pIdx = utteranceId?.substringAfter("p_")?.substringBefore("_")?.toIntOrNull() ?: return
                val token = utteranceId.substringAfterLast("_").toIntOrNull() ?: return
                if (token != activeSpeakToken) return
                receivedRangeCallbackForCurrent = true
                val paragraphText = paragraphs.getOrNull(pIdx).orEmpty()
                val safeStart = start.coerceIn(0, paragraphText.length)
                val safeEnd = end.coerceIn(safeStart, paragraphText.length)
                val word = paragraphText.substring(safeStart, safeEnd)
                _state.value = _state.value.copy(
                    paragraphIndex = pIdx,
                    wordStartChar = safeStart,
                    wordEndChar = safeEnd,
                    activeWord = word
                )
            }

            override fun onDone(utteranceId: String?) {
                val token = utteranceId?.substringAfterLast("_")?.toIntOrNull() ?: return
                if (token != activeSpeakToken || !_state.value.isPlaying) return
                scope.launch(Dispatchers.Main) {
                    advanceToNextParagraph()
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                val token = utteranceId?.substringAfterLast("_")?.toIntOrNull() ?: return
                if (token != activeSpeakToken || !_state.value.isPlaying) return
                scope.launch(Dispatchers.Main) {
                    advanceToNextParagraph()
                }
            }
        })
    }

    fun configure(
        speed: Float,
        pitch: Float,
        dialogueShift: Boolean,
        autoSkipClutter: Boolean,
        autoRewindSeconds: Int,
        densityAdjust: Boolean,
        pronunciationRules: List<PronunciationRuleEntity>,
        autoNextChapter: Boolean = true,
    ) {
        this.baseSpeed = speed.coerceIn(0.5f, 3.0f)
        this.basePitch = pitch.coerceIn(0.6f, 1.5f)
        this.dialogueShift = dialogueShift
        this.autoSkipClutter = autoSkipClutter
        this.autoRewindSeconds = autoRewindSeconds
        this.densityAdjust = densityAdjust
        this.compiledRules = pronunciationRules
            .asSequence()
            .filter { it.isEnabled && it.pattern.isNotBlank() }
            .map { r ->
                CompiledPronunciationRule(
                    pattern = r.pattern,
                    replacement = r.replacement,
                    regex = if (r.isRegex) runCatching { Regex(r.pattern, RegexOption.IGNORE_CASE) }.getOrNull() else null
                )
            }
            .toList()
        this.autoNextChapter = autoNextChapter
        if (_state.value.speed != this.baseSpeed) {
            _state.value = _state.value.copy(speed = this.baseSpeed)
        }
    }

    fun loadParagraphs(list: List<String>, startIndex: Int = 0, chapterIndex: Int = _state.value.chapterIndex) {
        paragraphs = list
        val safeIdx = startIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        _state.value = _state.value.copy(
            chapterIndex = chapterIndex,
            paragraphIndex = safeIdx,
            wordStartChar = -1,
            wordEndChar = -1
        )
    }

    /**
     * Seamlessly loads a new chapter and immediately starts reading it with zero pause flash
     * and zero auto-rewind delay. Used for TTS chapter auto-advance and infinite-scroll tap-to-speak.
     */
    fun loadAndPlayFrom(list: List<String>, startIndex: Int = 0, chapterIndex: Int = _state.value.chapterIndex) {
        if (list.isEmpty()) {
            pause()
            return
        }
        paragraphs = list
        val safeIdx = startIndex.coerceIn(0, list.lastIndex)
        lastPauseTimestamp = 0L
        fallbackJob?.cancel()
        _state.value = _state.value.copy(
            isPlaying = true,
            chapterIndex = chapterIndex,
            paragraphIndex = safeIdx,
            wordStartChar = -1,
            wordEndChar = -1
        )
        speakParagraph(safeIdx)
    }

    fun playFrom(paragraphIndex: Int = _state.value.paragraphIndex) {
        if (paragraphs.isEmpty()) return
        val wasPaused = lastPauseTimestamp > 0L && (System.currentTimeMillis() - lastPauseTimestamp) > 1500L
        val target = if (wasPaused && paragraphIndex == _state.value.paragraphIndex && autoRewindSeconds > 0 && paragraphIndex > 0) {
            (paragraphIndex - 1).coerceAtLeast(0)
        } else {
            paragraphIndex.coerceIn(0, paragraphs.lastIndex)
        }
        lastPauseTimestamp = 0L
        _state.value = _state.value.copy(isPlaying = true, paragraphIndex = target)
        speakParagraph(target)
    }

    fun pause() {
        lastPauseTimestamp = System.currentTimeMillis()
        activeSpeakToken++
        fallbackJob?.cancel()
        tts?.stop()
        _state.value = _state.value.copy(isPlaying = false)
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else playFrom()
    }

    fun skipNext() {
        val next = (_state.value.paragraphIndex + 1).coerceAtMost((paragraphs.size - 1).coerceAtLeast(0))
        if (_state.value.isPlaying) playFrom(next)
        else _state.value = _state.value.copy(paragraphIndex = next, wordStartChar = -1, wordEndChar = -1)
    }

    fun skipPrev() {
        val prev = (_state.value.paragraphIndex - 1).coerceAtLeast(0)
        if (_state.value.isPlaying) playFrom(prev)
        else _state.value = _state.value.copy(paragraphIndex = prev, wordStartChar = -1, wordEndChar = -1)
    }

    fun speakPreviewWord(sampleText: String) {
        val rewritten = applyPronunciationRules(sampleText)
        tts?.setSpeechRate(baseSpeed)
        tts?.setPitch(basePitch)
        tts?.speak(rewritten, TextToSpeech.QUEUE_FLUSH, null, "preview_${System.currentTimeMillis()}")
    }

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            fadeVolume = 1.0f
            _state.value = _state.value.copy(sleepSecondsRemaining = 0)
            return
        }
        var remaining = minutes * 60
        fadeVolume = 1.0f
        _state.value = _state.value.copy(sleepSecondsRemaining = remaining)
        sleepJob = scope.launch {
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                // Gradual fade-out over the last 20 seconds
                fadeVolume = if (remaining <= 20) (remaining / 20f).coerceIn(0.05f, 1.0f) else 1.0f
                _state.value = _state.value.copy(sleepSecondsRemaining = remaining)
            }
            if (remaining <= 0) {
                pause()
                fadeVolume = 1.0f
                _state.value = _state.value.copy(sleepSecondsRemaining = 0)
            }
        }
    }

    private fun advanceToNextParagraph() {
        val next = _state.value.paragraphIndex + 1
        if (next >= paragraphs.size) {
            handleEndOfChapter()
        } else {
            speakParagraph(next)
        }
    }

    private fun handleEndOfChapter() {
        if (autoNextChapter) {
            // Keep isPlaying = true to avoid UI pause flash during chapter handoff.
            fallbackJob?.cancel()
            activeSpeakToken++
            onChapterFinished()
        } else {
            pause()
        }
    }

    private fun applyPronunciationRules(text: String): String {
        if (compiledRules.isEmpty()) return text
        var out = text
        compiledRules.forEach { rule ->
            out = if (rule.regex != null) {
                out.replace(rule.regex, rule.replacement)
            } else {
                out.replace(rule.pattern, rule.replacement, ignoreCase = true)
            }
        }
        return out
    }

    private fun computeAverageWordLength(text: String): Double {
        var totalChars = 0
        var wordCount = 0
        var inWord = false
        for (i in 0 until text.length) {
            if (!text[i].isWhitespace()) {
                totalChars++
                if (!inWord) {
                    inWord = true
                    wordCount++
                }
            } else {
                inWord = false
            }
        }
        return if (wordCount == 0) 4.5 else totalChars.toDouble() / wordCount
    }

    private fun speakParagraph(index: Int) {
        var idx = index
        // Smart auto-skip web novel clutter
        while (autoSkipClutter && idx < paragraphs.size && EpubEngine.isClutterParagraph(paragraphs[idx])) {
            idx++
        }
        if (idx >= paragraphs.size) {
            handleEndOfChapter()
            return
        }

        val raw = paragraphs[idx]
        val isDialogue = raw.contains('"') || raw.contains('“')
        val spoken = applyPronunciationRules(raw)

        // Adaptive speed based on sentence density (zero-allocation word scan)
        val avgWordLen = if (densityAdjust) computeAverageWordLength(raw) else 4.5
        val effectiveSpeed = if (densityAdjust) {
            when {
                isDialogue -> (baseSpeed * 0.94f).coerceIn(0.5f, 3.0f)
                avgWordLen > 5.8 -> (baseSpeed * 0.92f).coerceIn(0.5f, 3.0f)
                avgWordLen < 4.0 -> (baseSpeed * 1.06f).coerceIn(0.5f, 3.0f)
                else -> baseSpeed
            }
        } else baseSpeed

        val effectivePitch = if (dialogueShift && isDialogue) {
            (basePitch * 1.12f).coerceAtMost(1.45f)
        } else basePitch

        activeSpeakToken++
        val token = activeSpeakToken
        fallbackJob?.cancel()

        _state.value = _state.value.copy(
            paragraphIndex = idx,
            wordStartChar = 0,
            wordEndChar = raw.indexOf(' ').let { if (it > 0) it else raw.length },
            activeWord = raw.substringBefore(' '),
            speed = effectiveSpeed
        )

        if (_state.value.isReady) {
            tts?.setSpeechRate(effectiveSpeed)
            tts?.setPitch(effectivePitch)
            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, fadeVolume)
            }
            tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, params, "p_${idx}_$token")
        }

        // Smooth word-level glow cadence fallback (runs seamlessly on devices/emulators that omit onRangeStart)
        startWordGlowFallback(idx, raw, effectiveSpeed, token)
    }

    private fun startWordGlowFallback(pIdx: Int, text: String, speed: Float, token: Int) {
        val wordMatches = NON_WHITESPACE_REGEX.findAll(text).toList()
        if (wordMatches.isEmpty()) return
        fallbackJob = scope.launch {
            // Brief grace period to let hardware onRangeStart take over if available
            delay(180L)
            for (match in wordMatches) {
                if (!isActive || token != activeSpeakToken || !_state.value.isPlaying) return@launch
                if (receivedRangeCallbackForCurrent) return@launch
                val word = match.value
                _state.value = _state.value.copy(
                    paragraphIndex = pIdx,
                    wordStartChar = match.range.first,
                    wordEndChar = match.range.last + 1,
                    activeWord = word
                )
                val baseMs = (260.0 / speed).toLong()
                val punctBonus = if (word.endsWith('.') || word.endsWith('?') || word.endsWith('!')) 190L else if (word.endsWith(',')) 90L else 0L
                val lengthBonus = (word.length * 14L)
                delay((baseMs + lengthBonus + punctBonus).coerceIn(75L, 900L))
            }
            // If TTS engine isn't ready at all (visual-only mode), advance automatically
            if (!_state.value.isReady && token == activeSpeakToken && _state.value.isPlaying) {
                advanceToNextParagraph()
            }
        }
    }

    fun release() {
        fallbackJob?.cancel()
        sleepJob?.cancel()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}

/**
 * Pure Kotlin zero-asset ambient sound synthesizer (Rain, Fireplace, Café).
 */
class AmbientSoundPlayer(private val scope: CoroutineScope) {
    private var job: Job? = null
    private var activeType: AmbientSoundType = AmbientSoundType.NONE
    private var volume: Float = 0.25f

    fun setVolume(vol: Float) {
        volume = vol.coerceIn(0f, 1f)
    }

    fun play(type: AmbientSoundType, vol: Float) {
        volume = vol.coerceIn(0f, 1f)
        if (type == activeType && job?.isActive == true) return
        stop()
        activeType = type
        if (type == AmbientSoundType.NONE) return

        job = scope.launch(Dispatchers.IO) {
            val sampleRate = 22050
            val bufSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            val buffer = ShortArray(bufSize / 2)
            var b0 = 0.0
            var b1 = 0.0
            var phase = 0.0
            track.play()
            try {
                while (isActive) {
                    val v = volume
                    for (i in buffer.indices) {
                        val white = Random.nextDouble(-1.0, 1.0)
                        val sample = when (type) {
                            AmbientSoundType.RAIN -> {
                                b0 = 0.99 * b0 + white * 0.06
                                b1 = 0.92 * b1 + white * 0.14
                                (b0 + b1) * 0.7
                            }
                            AmbientSoundType.FIREPLACE -> {
                                b0 = 0.96 * b0 + white * 0.09
                                val crackle = if (Random.nextFloat() < 0.0022f) Random.nextDouble(-0.9, 0.9) else 0.0
                                b0 * 0.65 + crackle * 0.6
                            }
                            AmbientSoundType.CAFE -> {
                                phase += 0.004
                                b0 = 0.985 * b0 + white * 0.05
                                val murmur = sin(phase) * 0.05 + sin(phase * 2.3) * 0.03
                                (b0 * 0.6 + murmur)
                            }
                            AmbientSoundType.NONE -> 0.0
                        }
                        buffer[i] = (sample * v * Short.MAX_VALUE * 0.55).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                            .toShort()
                    }
                    track.write(buffer, 0, buffer.size)
                }
            } finally {
                runCatching { track.stop() }
                track.release()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        activeType = AmbientSoundType.NONE
    }
}
