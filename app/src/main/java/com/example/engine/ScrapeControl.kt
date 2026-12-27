package com.example.engine

import com.example.data.ChapterEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

/**
 * Controls delay pacing between chapter requests while scraping.
 */
data class ScrapeSpeedConfig(
    val noDelay: Boolean = false,
    val randomDelay: Boolean = true,
    val minDelayMs: Int = 400,
    val maxDelayMs: Int = 1400,
) {
    fun nextDelayMs(): Long {
        if (noDelay) return 0L
        val safeMin = minDelayMs.coerceIn(0, 5000)
        val safeMax = maxDelayMs.coerceIn(safeMin, 10000)
        if (safeMax == 0) return 0L
        return if (randomDelay && safeMax > safeMin) {
            Random.nextLong(safeMin.toLong(), safeMax.toLong() + 1L)
        } else {
            ((safeMin + safeMax) / 2L).coerceAtLeast(0L)
        }
    }

    fun summaryLabel(): String = when {
        noDelay -> "No delay (fastest)"
        randomDelay -> "Random ${minDelayMs}–${maxDelayMs.coerceAtLeast(minDelayMs)} ms"
        else -> "Fixed ${((minDelayMs + maxDelayMs.coerceAtLeast(minDelayMs)) / 2)} ms"
    }
}

/**
 * Extracts a numeric chapter number from a chapter title when present (e.g. "Chapter 42: Dawn" -> 42).
 */
fun extractChapterNumber(title: String): Int? {
    val patterns = listOf(
        Regex("""(?:chapter|chap|ch|episode|ep|part)\.?\s*#?\s*(\d{1,6})""", RegexOption.IGNORE_CASE),
        Regex("""第\s*(\d{1,6})\s*[章回話话节]"""),
        Regex("""^\s*(\d{1,6})\s*[:.\-–—]"""),
    )
    for (p in patterns) {
        val m = p.find(title)
        val n = m?.groupValues?.get(1)?.toIntOrNull()
        if (n != null && n > 0) return n
    }
    return null
}

/**
 * Names every scraped novel after its title plus the first and last chapter numbers,
 * e.g. "Lord of the Mysteries (Ch. 1–120)" or "Solo Leveling (Ch. 15)".
 */
fun formatScrapedNovelTitle(
    baseTitle: String,
    chapters: List<ChapterEntity>,
    fallbackStart: Int = 1,
): String {
    val cleanBase = baseTitle
        .trim()
        .replace(Regex("""\s*\(Ch\.\s*\d+(?:\s*[–\-]\s*\d+)?\)\s*$""", RegexOption.IGNORE_CASE), "")
        .ifBlank { "Web Novel" }
    if (chapters.isEmpty()) return cleanBase
    val firstCh = chapters.first()
    val lastCh = chapters.last()
    val firstNum = extractChapterNumber(firstCh.title) ?: (firstCh.chapterIndex + 1).takeIf { it > 0 } ?: fallbackStart
    val lastNum = extractChapterNumber(lastCh.title) ?: (lastCh.chapterIndex + 1).takeIf { it > 0 } ?: (firstNum + chapters.size - 1)
    val lo = minOf(firstNum, lastNum)
    val hi = maxOf(firstNum, lastNum)
    return if (lo == hi) "$cleanBase (Ch. $lo)" else "$cleanBase (Ch. $lo–$hi)"
}

/**
 * Serializable-free handoff payload for ScrapeForegroundService so large chapter lists
 * (hundreds/thousands of links) never hit Android's 1 MB Binder TransactionTooLargeException.
 */
data class PendingScrapeTask(
    val id: String = "task_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}",
    val mode: Mode,
    val sourceUrl: String,
    val mirrorUrl: String = "",
    val title: String,
    val author: String,
    val startChapter: Int = 1,
    val endChapter: Int = 50,
    val chapterLinks: List<Pair<String, String>> = emptyList(),
    val tocUrl: String? = null,
    val firstChapterUrl: String? = null,
    val maxFallbackChapters: Int = 50,
    val cookies: String = "",
    val userAgent: String = "",
    val wifiOnly: Boolean = false,
    val speedConfig: ScrapeSpeedConfig = ScrapeSpeedConfig(),
    val runInBackground: Boolean = true,
) {
    enum class Mode { AUTO_BROWSER, RANGE }
}

/**
 * Process-wide coordinator shared between the UI, LuminaViewModel, and ScrapeForegroundService.
 * Enables:
 *  - Graceful "Stop & Save" (stops after the current chapter and compiles all scraped chapters into EPUB)
 *  - Parallel batch scraping of several novels together
 *  - Live progress updates even if the user closes and reopens the app
 *  - Safe in-memory handoff of large chapter link lists to the Foreground Service
 */
object ScrapeJobCoordinator {
    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _progressText = MutableStateFlow("")
    val progressText: StateFlow<String> = _progressText.asStateFlow()

    private val _completedCount = MutableStateFlow(0)
    val completedCount: StateFlow<Int> = _completedCount.asStateFlow()

    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    private val _activeTitle = MutableStateFlow("")
    val activeTitle: StateFlow<String> = _activeTitle.asStateFlow()

    private val _activeNovelCount = MutableStateFlow(0)
    val activeNovelCount: StateFlow<Int> = _activeNovelCount.asStateFlow()

    private val _isStopping = MutableStateFlow(false)
    val isStopping: StateFlow<Boolean> = _isStopping.asStateFlow()

    private val _lastResultMessage = MutableStateFlow<String?>(null)
    val lastResultMessage: StateFlow<String?> = _lastResultMessage.asStateFlow()

    private val _lastCompletedBookId = MutableStateFlow<Long?>(null)
    val lastCompletedBookId: StateFlow<Long?> = _lastCompletedBookId.asStateFlow()

    private val _lastErrorReport = MutableStateFlow<AppErrorReport?>(null)
    val lastErrorReport: StateFlow<AppErrorReport?> = _lastErrorReport.asStateFlow()

    private val _latestPreview = MutableStateFlow<ScrapedContentPreview?>(null)
    val latestPreview: StateFlow<ScrapedContentPreview?> = _latestPreview.asStateFlow()

    fun setLatestPreview(preview: ScrapedContentPreview?) {
        _latestPreview.value = preview
    }

    // User-assembled batch queue for scraping several novels together
    private val _queuedNovels = MutableStateFlow<List<PendingScrapeTask>>(emptyList())
    val queuedNovels: StateFlow<List<PendingScrapeTask>> = _queuedNovels.asStateFlow()

    private val stopRequested = AtomicBoolean(false)
    private val pendingBatches = ConcurrentHashMap<String, List<PendingScrapeTask>>()

    fun addToBatchQueue(task: PendingScrapeTask) {
        val existing = _queuedNovels.value
        if (existing.none { it.sourceUrl.equals(task.sourceUrl, ignoreCase = true) }) {
            _queuedNovels.value = existing + task
        }
    }

    fun removeFromBatchQueue(taskId: String) {
        _queuedNovels.value = _queuedNovels.value.filterNot { it.id == taskId }
    }

    fun clearBatchQueue() {
        _queuedNovels.value = emptyList()
    }

    fun enqueueBatch(tasks: List<PendingScrapeTask>): String {
        val key = "batch_${System.currentTimeMillis()}_${Random.nextInt(1000, 9999)}"
        pendingBatches[key] = tasks
        return key
    }

    fun takeBatch(key: String?): List<PendingScrapeTask>? = key?.let { pendingBatches.remove(it) }

    fun markStarted(title: String, totalChapters: Int, novelCount: Int = 1) {
        stopRequested.set(false)
        _isStopping.value = false
        _isBusy.value = true
        _activeTitle.value = title
        _activeNovelCount.value = novelCount
        _completedCount.value = 0
        _totalCount.value = totalChapters.coerceAtLeast(1)
        _progressText.value = if (novelCount > 1) {
            "Scraping $novelCount novels together…"
        } else {
            "Starting download ($totalChapters chapters)…"
        }
    }

    fun updateProgress(completed: Int, total: Int, label: String) {
        _completedCount.value = completed
        _totalCount.value = total.coerceAtLeast(1)
        val suffix = if (stopRequested.get()) " · saving soon…" else ""
        _progressText.value = "[$completed/$total] $label$suffix"
    }

    fun updateStatus(text: String) {
        _progressText.value = text
    }

    fun requestStopAndSave() {
        stopRequested.set(true)
        _isStopping.value = true
        if (_isBusy.value) {
            _progressText.value = "Stopping & saving ${_completedCount.value} scraped chapters…"
        }
    }

    fun shouldStop(): Boolean = stopRequested.get()

    fun markFinished(message: String, savedBookId: Long? = null) {
        stopRequested.set(false)
        _isStopping.value = false
        _isBusy.value = false
        _activeNovelCount.value = 0
        _progressText.value = ""
        _lastResultMessage.value = message
        if (savedBookId != null) {
            _lastCompletedBookId.value = savedBookId
        }
    }

    fun consumeResultMessage(): String? {
        val msg = _lastResultMessage.value
        _lastResultMessage.value = null
        return msg
    }

    fun consumeCompletedBookId(): Long? {
        val id = _lastCompletedBookId.value
        _lastCompletedBookId.value = null
        return id
    }

    fun reportError(report: AppErrorReport) {
        _lastErrorReport.value = report
    }

    fun consumeErrorReport(): AppErrorReport? {
        val r = _lastErrorReport.value
        _lastErrorReport.value = null
        return r
    }
}
