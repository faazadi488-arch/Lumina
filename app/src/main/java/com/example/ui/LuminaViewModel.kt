package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiResult
import com.example.data.AmbientSoundType
import com.example.data.BookEntity
import com.example.data.BrowserBookmarkEntity
import com.example.data.ChapterEntity
import com.example.data.CollectionEntity
import com.example.data.GlossaryEntryEntity
import com.example.data.HighlightEntity
import com.example.data.LuminaDatabase
import com.example.data.LuminaRepository
import com.example.data.UniversalAiRepository
import com.example.data.PronunciationRuleEntity
import com.example.data.ReaderSettings
import com.example.data.ReaderSettingsStore
import com.example.data.ReadingProfile
import com.example.data.ReadingStatEntity
import com.example.data.ScraperJobEntity
import com.example.data.SiteProfileEntity
import com.example.data.VocabEntity
import com.example.engine.AmbientSoundPlayer
import com.example.engine.EpubEngine
import com.example.engine.GlowingTtsEngine
import com.example.engine.ScraperPreview
import com.example.engine.TtsUiState
import com.example.engine.WebNovelScraper
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate

data class ReaderSessionState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val currentChapterIndex: Int = 0,
    val preloadedNextChapter: ChapterEntity? = null,
    val highlights: List<HighlightEntity> = emptyList(),
    val glossary: List<GlossaryEntryEntity> = emptyList(),
    val translationMap: Map<Int, String> = emptyMap(), // paragraphIndex -> translated text
    val translationNotice: String = "",
    val activeSummary: String = "",
    val isTranslating: Boolean = false,
    val isSummarizing: Boolean = false,
    val showWhereWasI: Boolean = false,
)

class LuminaViewModel(application: Application) : AndroidViewModel(application) {
    private val db = LuminaDatabase.getInstance(application)
    val settingsStore = ReaderSettingsStore(application)
    private val universalAiRepository = UniversalAiRepository(
        settingsProvider = { settings.value }
    )
    val repository = LuminaRepository(
        context = application,
        dao = db.luminaDao(),
        settingsStore = settingsStore,
        aiRepository = universalAiRepository
    )

    val books: StateFlow<List<BookEntity>> = repository.books
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val collections: StateFlow<List<CollectionEntity>> = repository.collections
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val vocab: StateFlow<List<VocabEntity>> = repository.vocab
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val pronunciationRules: StateFlow<List<PronunciationRuleEntity>> = repository.pronunciationRules
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val stats: StateFlow<List<ReadingStatEntity>> = repository.stats
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val scraperJobs: StateFlow<List<ScraperJobEntity>> = repository.scraperJobs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val siteProfiles: StateFlow<List<SiteProfileEntity>> = repository.siteProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val browserBookmarks: StateFlow<List<BrowserBookmarkEntity>> = repository.browserBookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val settings: StateFlow<ReaderSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ReaderSettings())

    private val _readerState = MutableStateFlow(ReaderSessionState())
    val readerState: StateFlow<ReaderSessionState> = _readerState.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _scraperPreview = MutableStateFlow<ScraperPreview?>(null)
    val scraperPreview: StateFlow<ScraperPreview?> = _scraperPreview.asStateFlow()

    private val _isScraperBusy = MutableStateFlow(false)
    val isScraperBusy: StateFlow<Boolean> = _isScraperBusy.asStateFlow()

    private val _scraperProgressText = MutableStateFlow("")
    val scraperProgressText: StateFlow<String> = _scraperProgressText.asStateFlow()

    private val _pendingBrowserUrl = MutableStateFlow<String?>(null)
    val pendingBrowserUrl: StateFlow<String?> = _pendingBrowserUrl.asStateFlow()

    private val _crossBookResults = MutableStateFlow<List<Pair<BookEntity, ChapterEntity>>>(emptyList())
    val crossBookResults: StateFlow<List<Pair<BookEntity, ChapterEntity>>> = _crossBookResults.asStateFlow()

    private val _unlockedHiddenShelf = MutableStateFlow(false)
    val unlockedHiddenShelf: StateFlow<Boolean> = _unlockedHiddenShelf.asStateFlow()

    val ttsEngine = GlowingTtsEngine(application, viewModelScope) {
        // Auto-advance to next chapter when TTS finishes the current chapter
        val rs = _readerState.value
        if (rs.currentChapterIndex + 1 < rs.chapters.size) {
            selectChapter(rs.currentChapterIndex + 1, autoStartTts = true)
        }
    }
    val ttsState: StateFlow<TtsUiState> = ttsEngine.state
    private val ambientPlayer = AmbientSoundPlayer(viewModelScope)

    private var statsTickJob: Job? = null
    private var readerBookJob: Job? = null
    private var readerChaptersJob: Job? = null
    private var readerHighlightsJob: Job? = null
    private var readerGlossaryJob: Job? = null
    private var activeScraperJob: Job? = null
    private var sharedCookies: String = ""
    private var sharedUserAgent: String = ""

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
        viewModelScope.launch {
            settings.collect { s ->
                ttsEngine.configure(
                    speed = s.ttsSpeed,
                    pitch = s.ttsPitch,
                    dialogueShift = s.ttsDialogueVoiceShift,
                    autoSkipClutter = s.ttsAutoSkipClutter,
                    autoRewindSeconds = s.ttsAutoRewindSeconds,
                    densityAdjust = s.ttsDensitySpeedAdjust,
                    pronunciationRules = pronunciationRules.value
                )
            }
        }
        viewModelScope.launch {
            pronunciationRules.collect { rules ->
                val s = settings.value
                ttsEngine.configure(
                    speed = s.ttsSpeed,
                    pitch = s.ttsPitch,
                    dialogueShift = s.ttsDialogueVoiceShift,
                    autoSkipClutter = s.ttsAutoSkipClutter,
                    autoRewindSeconds = s.ttsAutoRewindSeconds,
                    densityAdjust = s.ttsDensitySpeedAdjust,
                    pronunciationRules = rules
                )
            }
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun updateSharedBrowserSession(cookies: String, userAgent: String) {
        sharedCookies = cookies
        sharedUserAgent = userAgent
    }

    fun queueUrlForScraper(url: String) {
        _pendingBrowserUrl.value = url
    }

    fun consumePendingScraperUrl(): String? {
        val u = _pendingBrowserUrl.value
        _pendingBrowserUrl.value = null
        return u
    }

    fun openBook(bookId: Long) {
        readerBookJob?.cancel()
        readerChaptersJob?.cancel()
        readerHighlightsJob?.cancel()
        readerGlossaryJob?.cancel()

        _readerState.value = ReaderSessionState()
        ttsEngine.pause()

        readerBookJob = viewModelScope.launch {
            repository.observeBook(bookId).collect { book ->
                if (book != null) {
                    val staleMs = System.currentTimeMillis() - book.lastReadTimestamp
                    val showRecap = book.lastReadTimestamp > 0L && staleMs > 1000L * 60 * 60 * 24 * 2
                    _readerState.value = _readerState.value.copy(
                        book = book,
                        showWhereWasI = _readerState.value.book == null && showRecap
                    )
                }
            }
        }
        readerChaptersJob = viewModelScope.launch {
            repository.observeChapters(bookId).collect { chapters ->
                val currentIdx = (_readerState.value.book?.lastChapterIndex ?: 0)
                    .coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                val initialIdx = if (_readerState.value.chapters.isEmpty()) currentIdx else _readerState.value.currentChapterIndex
                val safeIdx = initialIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                val ch = chapters.getOrNull(safeIdx)
                val nextCh = chapters.getOrNull(safeIdx + 1)
                _readerState.value = _readerState.value.copy(
                    chapters = chapters,
                    currentChapterIndex = safeIdx,
                    preloadedNextChapter = nextCh,
                    activeSummary = ch?.summary.orEmpty()
                )
                if (ch != null) {
                    val paragraphs = splitParagraphs(ch.content)
                    ttsEngine.loadParagraphs(paragraphs, _readerState.value.book?.lastParagraphIndex ?: 0)
                }
            }
        }
        readerHighlightsJob = viewModelScope.launch {
            repository.observeHighlights(bookId).collect { list ->
                _readerState.value = _readerState.value.copy(highlights = list)
            }
        }
        readerGlossaryJob = viewModelScope.launch {
            repository.observeGlossary(bookId).collect { list ->
                _readerState.value = _readerState.value.copy(glossary = list)
            }
        }
        startStatsTicker()
        val s = settings.value
        if (s.ambientSound != AmbientSoundType.NONE) {
            ambientPlayer.play(s.ambientSound, s.ambientVolume)
        }
    }

    fun closeReader() {
        statsTickJob?.cancel()
        ttsEngine.pause()
        ambientPlayer.stop()
    }

    private fun startStatsTicker() {
        statsTickJob?.cancel()
        statsTickJob = viewModelScope.launch {
            while (isActive) {
                delay(15_000L)
                repository.recordReadingDelta(seconds = 15L, pages = 0, words = 0)
            }
        }
    }

    fun recordPageTurn(wordsEstimate: Int = 180) {
        viewModelScope.launch {
            repository.recordReadingDelta(seconds = 0L, pages = 1, words = wordsEstimate)
        }
    }

    fun dismissWhereWasI() {
        _readerState.value = _readerState.value.copy(showWhereWasI = false)
    }

    fun selectChapter(index: Int, autoStartTts: Boolean = false) {
        val rs = _readerState.value
        val ch = rs.chapters.getOrNull(index) ?: return
        val nextCh = rs.chapters.getOrNull(index + 1)
        _readerState.value = rs.copy(
            currentChapterIndex = index,
            preloadedNextChapter = nextCh,
            translationMap = emptyMap(),
            activeSummary = ch.summary
        )
        val paragraphs = splitParagraphs(ch.content)
        ttsEngine.loadParagraphs(paragraphs, 0)
        if (autoStartTts) ttsEngine.playFrom(0)
        rs.book?.let { b ->
            viewModelScope.launch {
                repository.updateProgress(b.id, index, 0, 0)
            }
        }
    }

    fun saveParagraphProgress(paragraphIndex: Int) {
        val rs = _readerState.value
        val b = rs.book ?: return
        viewModelScope.launch {
            repository.updateProgress(b.id, rs.currentChapterIndex, paragraphIndex, 0)
        }
    }

    fun splitParagraphs(content: String): List<String> =
        content.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotBlank() }

    fun updateSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            settingsStore.update(transform)
            val next = transform(settings.value)
            ambientPlayer.play(next.ambientSound, next.ambientVolume)
        }
    }

    fun applyReadingProfile(profile: ReadingProfile) {
        viewModelScope.launch {
            settingsStore.update { settingsStore.applyProfile(it, profile) }
            val next = settingsStore.applyProfile(settings.value, profile)
            ambientPlayer.play(next.ambientSound, next.ambientVolume)
            showToast("Applied ${profile.label} profile")
        }
    }

    fun setAmbientSound(type: AmbientSoundType, volume: Float = settings.value.ambientVolume) {
        ambientPlayer.play(type, volume)
        viewModelScope.launch {
            settingsStore.update { it.copy(ambientSound = type, ambientVolume = volume) }
        }
    }

    fun translateParagraph(paragraphIndex: Int, text: String, targetLang: String = settings.value.targetTranslationLang) {
        viewModelScope.launch {
            _readerState.value = _readerState.value.copy(isTranslating = true)
            when (val res = repository.aiRepository.translatePassage(text, targetLang)) {
                is AiResult.Success -> {
                    val nextMap = _readerState.value.translationMap + (paragraphIndex to res.data)
                    _readerState.value = _readerState.value.copy(
                        translationMap = nextMap,
                        translationNotice = if (res.isPlaceholder) repository.aiRepository.statusNotice else "",
                        isTranslating = false
                    )
                }
                is AiResult.Error -> {
                    _readerState.value = _readerState.value.copy(isTranslating = false)
                    showToast(res.message)
                }
            }
        }
    }

    fun summarizeCurrentChapter() {
        val rs = _readerState.value
        val ch = rs.chapters.getOrNull(rs.currentChapterIndex) ?: return
        viewModelScope.launch {
            _readerState.value = _readerState.value.copy(isSummarizing = true)
            when (val res = repository.aiRepository.summarizeChapter(ch.title, ch.content)) {
                is AiResult.Success -> {
                    _readerState.value = _readerState.value.copy(activeSummary = res.data, isSummarizing = false)
                    rs.book?.let { b ->
                        repository.updateChapterSummary(b.id, ch.chapterIndex, res.data)
                    }
                }
                is AiResult.Error -> {
                    _readerState.value = _readerState.value.copy(isSummarizing = false)
                    showToast(res.message)
                }
            }
        }
    }

    fun autoTagBook(book: BookEntity) {
        viewModelScope.launch {
            val ch = repository.getChapter(book.id, 0)
            when (val res = repository.aiRepository.suggestBookTags(book.title, book.author, ch?.content?.take(600).orEmpty())) {
                is AiResult.Success -> {
                    val merged = (book.tags.split(",").map { it.trim() } + res.data)
                        .filter { it.isNotBlank() }.distinct().joinToString(", ")
                    repository.updateBookTags(book.id, merged)
                    showToast("Smart tags updated")
                }
                is AiResult.Error -> showToast(res.message)
            }
        }
    }

    fun addHighlight(paragraphIndex: Int, text: String, note: String, colorIndex: Int, isBookmark: Boolean = false) {
        val rs = _readerState.value
        val b = rs.book ?: return
        viewModelScope.launch {
            repository.addHighlight(
                HighlightEntity(
                    bookId = b.id,
                    chapterIndex = rs.currentChapterIndex,
                    paragraphIndex = paragraphIndex,
                    selectedText = text,
                    note = note,
                    colorIndex = colorIndex,
                    isBookmark = isBookmark
                )
            )
            showToast(if (isBookmark) "Bookmark saved" else "Highlight saved")
        }
    }

    fun deleteHighlight(h: HighlightEntity) {
        viewModelScope.launch { repository.deleteHighlight(h) }
    }

    fun saveVocabWord(word: String, contextSentence: String, translation: String, lang: String) {
        val bookId = _readerState.value.book?.id ?: 0L
        viewModelScope.launch {
            repository.addVocab(VocabEntity(bookId = bookId, word = word, contextSentence = contextSentence, translation = translation, targetLanguage = lang))
            showToast("Saved \"$word\" to vocabulary")
        }
    }

    fun deleteVocab(entry: VocabEntity) {
        viewModelScope.launch { repository.deleteVocab(entry) }
    }

    fun addGlossaryEntry(term: String, role: String, desc: String, stats: String) {
        val rs = _readerState.value
        val b = rs.book ?: return
        viewModelScope.launch {
            repository.addGlossaryEntry(
                GlossaryEntryEntity(
                    bookId = b.id,
                    term = term.trim(),
                    role = role.trim().ifBlank { "Character" },
                    description = desc.trim(),
                    firstChapterIndex = rs.currentChapterIndex,
                    statsSummary = stats.trim()
                )
            )
            showToast("Added $term to glossary")
        }
    }

    fun addPronunciationRule(pattern: String, replacement: String, isRegex: Boolean) {
        if (pattern.isBlank() || replacement.isBlank()) return
        viewModelScope.launch {
            repository.addPronunciationRule(
                PronunciationRuleEntity(pattern = pattern.trim(), replacement = replacement.trim(), isRegex = isRegex)
            )
            showToast("Saved pronunciation override")
        }
    }

    fun togglePronunciationRule(rule: PronunciationRuleEntity) {
        viewModelScope.launch { repository.updatePronunciationRule(rule.copy(isEnabled = !rule.isEnabled)) }
    }

    fun deletePronunciationRule(rule: PronunciationRuleEntity) {
        viewModelScope.launch { repository.deletePronunciationRule(rule) }
    }

    fun addCollection(name: String, isLocked: Boolean = false) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.addCollection(name.trim(), isLocked)
            showToast("Collection created")
        }
    }

    fun unlockHiddenShelf(pin: String): Boolean {
        val ok = pin == settings.value.shelfPin
        _unlockedHiddenShelf.value = ok
        if (!ok) showToast("Incorrect shelf PIN (default: 1234)")
        return ok
    }

    fun lockHiddenShelf() {
        _unlockedHiddenShelf.value = false
    }

    fun runCrossBookSearch(query: String) {
        viewModelScope.launch {
            _crossBookResults.value = repository.searchAcrossBooks(query)
        }
    }

    // --- Import / Convert / Merge / Split ---

    fun importFiles(uris: List<Uri>, getFileName: (Uri) -> String, customTitle: String = "", customAuthor: String = "") {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            var imported = 0
            var duplicates = 0
            var repaired = 0
            uris.forEach { uri ->
                val name = getFileName(uri)
                val res = EpubEngine.importFromUri(getApplication(), uri, name)
                res.onSuccess { parsed ->
                    val book = parsed.book.copy(
                        title = customTitle.takeIf { it.isNotBlank() && uris.size == 1 } ?: parsed.book.title,
                        author = customAuthor.takeIf { it.isNotBlank() && uris.size == 1 } ?: parsed.book.author,
                    )
                    val (_, isDup) = repository.saveBookWithChapters(book, parsed.chapters)
                    if (isDup) duplicates++ else imported++
                    repaired += parsed.repairedIssues
                }.onFailure { err ->
                    showToast("Import failed: ${err.localizedMessage}")
                }
            }
            val msg = buildString {
                append("Imported $imported book${if (imported == 1) "" else "s"}")
                if (duplicates > 0) append(" · $duplicates duplicate${if (duplicates == 1) "" else "s"} skipped")
                if (repaired > 0) append(" · $repaired HTML issues repaired")
            }
            showToast(msg)
        }
    }

    fun updateBookMetadata(book: BookEntity, title: String, author: String, tags: String, collection: String, isHidden: Boolean) {
        viewModelScope.launch {
            repository.updateBook(
                book.copy(
                    title = title.trim().ifBlank { book.title },
                    author = author.trim().ifBlank { book.author },
                    tags = tags.trim(),
                    collectionName = collection.trim().ifBlank { "General" },
                    isHidden = isHidden
                )
            )
            showToast("Metadata saved")
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch {
            repository.deleteBook(book)
            showToast("Removed \"${book.title}\"")
        }
    }

    fun mergeBooksToEpub(selectedBooks: List<BookEntity>, mergedTitle: String) {
        if (selectedBooks.size < 2) {
            showToast("Select at least 2 books to merge")
            return
        }
        viewModelScope.launch {
            val allChapters = mutableListOf<ChapterEntity>()
            selectedBooks.forEach { b ->
                val chs = repository.getChaptersForBook(b.id)
                chs.forEach { ch ->
                    allChapters.add(ch.copy(id = 0, bookId = 0, title = "${b.title} — ${ch.title}"))
                }
            }
            val title = mergedTitle.ifBlank { "${selectedBooks.first().title} Anthology" }
            val cover = EpubEngine.generateMinimalistCover(getApplication(), title, "Merged Anthology")
            val merged = BookEntity(
                title = title,
                author = selectedBooks.map { it.author }.distinct().joinToString(", "),
                tags = "Merged, EPUB",
                coverPath = cover,
                collectionName = "General",
                contentHash = EpubEngine.computeSha256(title + System.currentTimeMillis())
            )
            val fileRes = EpubEngine.writeEpubFile(getApplication(), merged, allChapters)
            val finalBook = merged.copy(filePath = fileRes.getOrNull()?.absolutePath.orEmpty())
            repository.saveBookWithChapters(finalBook, allChapters, skipIfDuplicateHash = false)
            showToast("Merged ${selectedBooks.size} books into \"$title\"")
        }
    }

    fun splitBookToEpub(book: BookEntity, startCh: Int, endCh: Int) {
        viewModelScope.launch {
            val chapters = repository.getChaptersForBook(book.id)
            val from = (startCh - 1).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            val to = endCh.coerceIn(from + 1, chapters.size)
            val slice = chapters.subList(from, to).map { it.copy(id = 0, bookId = 0) }
            val newTitle = "${book.title} (Ch. ${from + 1}–$to)"
            val cover = EpubEngine.generateMinimalistCover(getApplication(), newTitle, book.author)
            val splitBook = BookEntity(
                title = newTitle,
                author = book.author,
                tags = "${book.tags}, Split".trim(',', ' '),
                seriesName = book.seriesName.ifBlank { book.title },
                coverPath = cover,
                contentHash = EpubEngine.computeSha256(newTitle + System.currentTimeMillis())
            )
            val fileRes = EpubEngine.writeEpubFile(getApplication(), splitBook, slice)
            repository.saveBookWithChapters(splitBook.copy(filePath = fileRes.getOrNull()?.absolutePath.orEmpty()), slice, skipIfDuplicateHash = false)
            showToast("Split out ${slice.size} chapters as \"$newTitle\"")
        }
    }

    fun exportBookAsEpub(book: BookEntity, onReady: (File) -> Unit) {
        viewModelScope.launch {
            val chs = repository.getChaptersForBook(book.id)
            val cover = book.coverPath.ifBlank { EpubEngine.generateMinimalistCover(getApplication(), book.title, book.author) }
            val res = EpubEngine.writeEpubFile(getApplication(), book.copy(coverPath = cover), chs)
            res.onSuccess {
                showToast("Compiled EPUB: ${it.name}")
                onReady(it)
            }.onFailure {
                showToast("EPUB export failed: ${it.localizedMessage}")
            }
        }
    }

    // --- Web Novel Scraper ---

    fun previewNovelUrl(url: String, mirrorUrl: String = "") {
        if (url.isBlank()) return
        viewModelScope.launch {
            _isScraperBusy.value = true
            _scraperProgressText.value = "Inspecting page & matching site profile…"
            val custom = siteProfiles.value
            val res = WebNovelScraper.previewUrl(
                url = url.trim(),
                mirrorUrl = mirrorUrl.trim(),
                profile = com.example.engine.SiteProfileCatalog.findBestProfile(url.trim(), custom),
                cookies = sharedCookies,
                userAgent = sharedUserAgent
            )
            res.onSuccess { p ->
                _scraperPreview.value = p
                _scraperProgressText.value = if (p.usedMirror) "Loaded via mirror fallback" else "Ready (${p.detectedChapterCount} links found)"
            }.onFailure { err ->
                _scraperPreview.value = null
                _scraperProgressText.value = ""
                showToast("Preview error: ${err.localizedMessage}")
            }
            _isScraperBusy.value = false
        }
    }

    fun startScrapeToEpub(
        url: String,
        mirrorUrl: String,
        title: String,
        author: String,
        startChapter: Int,
        endChapter: Int,
        wifiOnly: Boolean,
    ) {
        if (url.isBlank()) return
        activeScraperJob?.cancel()
        activeScraperJob = viewModelScope.launch {
            _isScraperBusy.value = true
            val jobId = repository.upsertScraperJob(
                ScraperJobEntity(
                    title = title.ifBlank { "Web Novel" },
                    author = author.ifBlank { "Web Novel" },
                    sourceUrl = url.trim(),
                    mirrorUrl = mirrorUrl.trim(),
                    startChapter = startChapter,
                    endChapter = endChapter,
                    status = "RUNNING",
                    cookiesHeader = sharedCookies,
                    userAgent = sharedUserAgent,
                    wifiOnly = wifiOnly
                )
            )
            val res = WebNovelScraper.scrapeChapters(
                startUrl = url.trim(),
                mirrorUrl = mirrorUrl.trim(),
                startChapter = startChapter,
                endChapter = endChapter,
                cookies = sharedCookies,
                userAgent = sharedUserAgent
            ) { done, total, currentTitle ->
                _scraperProgressText.value = "[$done/$total] $currentTitle"
            }
            res.onSuccess { chapters ->
                val finalTitle = title.ifBlank { _scraperPreview.value?.title ?: "Web Novel" }
                val finalAuthor = author.ifBlank { _scraperPreview.value?.author ?: "Web Novel" }
                val cover = EpubEngine.generateMinimalistCover(getApplication(), finalTitle, finalAuthor)
                val book = BookEntity(
                    title = finalTitle,
                    author = finalAuthor,
                    tags = "Web Novel",
                    collectionName = "Web Novels",
                    sourceUrl = url.trim(),
                    mirrorUrl = mirrorUrl.trim(),
                    lastDownloadedChapter = endChapter,
                    coverPath = cover,
                    contentHash = EpubEngine.computeSha256(finalTitle + "|" + chapters.firstOrNull()?.content.orEmpty())
                )
                val epubRes = EpubEngine.writeEpubFile(getApplication(), book, chapters)
                val (bookId, _) = repository.saveBookWithChapters(
                    book.copy(filePath = epubRes.getOrNull()?.absolutePath.orEmpty()),
                    chapters,
                    skipIfDuplicateHash = false
                )
                repository.updateScraperJob(
                    ScraperJobEntity(
                        id = jobId,
                        title = finalTitle,
                        author = finalAuthor,
                        sourceUrl = url.trim(),
                        mirrorUrl = mirrorUrl.trim(),
                        startChapter = startChapter,
                        endChapter = endChapter,
                        lastCompletedChapter = chapters.size,
                        totalDetected = chapters.size,
                        status = "COMPLETED",
                        targetBookId = bookId,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                showToast("Compiled \"${finalTitle}\" (${chapters.size} chapters)")
                _scraperProgressText.value = ""
            }.onFailure { err ->
                repository.updateScraperJob(
                    ScraperJobEntity(
                        id = jobId,
                        title = title.ifBlank { "Web Novel" },
                        sourceUrl = url.trim(),
                        mirrorUrl = mirrorUrl.trim(),
                        startChapter = startChapter,
                        endChapter = endChapter,
                        status = "FAILED",
                        lastError = err.localizedMessage.orEmpty(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                showToast("Scrape failed: ${err.localizedMessage}")
                _scraperProgressText.value = ""
            }
            _isScraperBusy.value = false
        }
    }

    fun cancelActiveScrape() {
        activeScraperJob?.cancel()
        activeScraperJob = null
        _isScraperBusy.value = false
        _scraperProgressText.value = ""
        showToast("Download cancelled")
    }

    /**
     * Automatically downloads the full text of every selected chapter link (following TOC or
     * "Start Reading" / Next Chapter links if starting on an intro page), compiles all full
     * chapters into one offline .epub file, saves it into the Library, and invokes [onComplete].
     */
    fun autoScrapeFromBrowser(
        sourceUrl: String,
        title: String,
        author: String,
        chapterLinks: List<Pair<String, String>>,
        tocUrl: String? = null,
        firstChapterUrl: String? = null,
        maxFallbackChapters: Int = 50,
        onComplete: (Long) -> Unit = {},
    ) {
        if (sourceUrl.isBlank()) return
        activeScraperJob?.cancel()
        activeScraperJob = viewModelScope.launch {
            _isScraperBusy.value = true
            val countEstimate = chapterLinks.size.coerceAtLeast(1)
            val finalTitle = title.trim().ifBlank { "Web Novel" }
            val finalAuthor = author.trim().ifBlank { "Web Novel" }
            _scraperProgressText.value = "Starting download ($countEstimate chapters)…"

            val jobId = repository.upsertScraperJob(
                ScraperJobEntity(
                    title = finalTitle,
                    author = finalAuthor,
                    sourceUrl = sourceUrl.trim(),
                    startChapter = 1,
                    endChapter = countEstimate,
                    status = "RUNNING",
                    cookiesHeader = sharedCookies,
                    userAgent = sharedUserAgent,
                    wifiOnly = false
                )
            )

            val res = WebNovelScraper.scrapeDetectedChapters(
                sourceUrl = sourceUrl.trim(),
                chapterLinks = chapterLinks,
                tocUrl = tocUrl,
                firstChapterUrl = firstChapterUrl,
                maxFallbackChapters = maxFallbackChapters,
                cookies = sharedCookies,
                userAgent = sharedUserAgent
            ) { done, total, currentTitle ->
                _scraperProgressText.value = "[$done/$total] $currentTitle"
            }

            res.onSuccess { chapters ->
                val cleanChapters = chapters.filter { it.content.isNotBlank() }
                if (cleanChapters.isEmpty()) {
                    _scraperProgressText.value = ""
                    _isScraperBusy.value = false
                    showToast("No readable chapter text found on those links")
                    return@onSuccess
                }
                _scraperProgressText.value = "Compiling ${cleanChapters.size} chapters into EPUB…"
                val cover = EpubEngine.generateMinimalistCover(getApplication(), finalTitle, finalAuthor)
                val book = BookEntity(
                    title = finalTitle,
                    author = finalAuthor,
                    tags = "Web Novel, EPUB",
                    collectionName = "Web Novels",
                    sourceUrl = sourceUrl.trim(),
                    lastDownloadedChapter = cleanChapters.size,
                    totalChapters = cleanChapters.size,
                    wordCount = cleanChapters.sumOf { it.wordCount },
                    coverPath = cover,
                    contentHash = EpubEngine.computeSha256(finalTitle + "|" + cleanChapters.firstOrNull()?.content.orEmpty())
                )
                val epubRes = EpubEngine.writeEpubFile(getApplication(), book, cleanChapters)
                val epubPath = epubRes.getOrNull()?.absolutePath.orEmpty()
                val (bookId, _) = repository.saveBookWithChapters(
                    book.copy(filePath = epubPath),
                    cleanChapters,
                    skipIfDuplicateHash = false
                )
                repository.updateScraperJob(
                    ScraperJobEntity(
                        id = jobId,
                        title = finalTitle,
                        author = finalAuthor,
                        sourceUrl = sourceUrl.trim(),
                        startChapter = 1,
                        endChapter = cleanChapters.size,
                        lastCompletedChapter = cleanChapters.size,
                        totalDetected = cleanChapters.size,
                        status = "COMPLETED",
                        targetBookId = bookId,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                _scraperProgressText.value = ""
                _isScraperBusy.value = false
                showToast("Compiled \"${finalTitle}\" (${cleanChapters.size} full chapters) to EPUB!")
                onComplete(bookId)
            }.onFailure { err ->
                repository.updateScraperJob(
                    ScraperJobEntity(
                        id = jobId,
                        title = finalTitle,
                        sourceUrl = sourceUrl.trim(),
                        startChapter = 1,
                        endChapter = countEstimate,
                        status = "FAILED",
                        lastError = err.localizedMessage.orEmpty(),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                _scraperProgressText.value = ""
                _isScraperBusy.value = false
                showToast("Scrape failed: ${err.localizedMessage}")
            }
        }
    }

    fun markOnboardingSeen() {
        viewModelScope.launch {
            settingsStore.update { it.copy(hasSeenOnboarding = true) }
        }
    }

    fun checkNovelUpdates(book: BookEntity) {
        if (book.sourceUrl.isBlank()) {
            showToast("No source URL saved for this book")
            return
        }
        viewModelScope.launch {
            showToast("Checking for new chapters…")
            val nextStart = book.lastDownloadedChapter + 1
            val res = WebNovelScraper.scrapeChapters(
                startUrl = book.sourceUrl,
                mirrorUrl = book.mirrorUrl,
                startChapter = nextStart,
                endChapter = nextStart + 5,
                cookies = sharedCookies,
                userAgent = sharedUserAgent
            ) { _, _, _ -> }
            res.onSuccess { chs ->
                val validNew = chs.filter { !it.isBroken }
                if (validNew.isNotEmpty()) {
                    repository.appendChaptersToBook(book.id, validNew)
                    showToast("Appended ${validNew.size} new chapters!")
                } else {
                    showToast("Already up to date")
                }
            }.onFailure {
                showToast("Update check failed: ${it.localizedMessage}")
            }
        }
    }

    fun saveCustomSiteProfile(domain: String, displayName: String, titleSel: String, bodySel: String, nextSel: String) {
        if (domain.isBlank()) return
        viewModelScope.launch {
            repository.saveSiteProfile(
                SiteProfileEntity(
                    domain = domain.trim().lowercase(),
                    displayName = displayName.ifBlank { domain },
                    titleSelector = titleSel.ifBlank { "h1" },
                    bodySelector = bodySel.ifBlank { "article" },
                    nextSelector = nextSel.ifBlank { "a[rel=next]" }
                )
            )
            showToast("Saved selector profile for $domain")
        }
    }

    fun saveBookmark(title: String, url: String, pinned: Boolean = false) {
        if (url.isBlank()) return
        viewModelScope.launch {
            repository.saveBrowserBookmark(
                BrowserBookmarkEntity(
                    title = title.ifBlank { url },
                    url = url.trim(),
                    isPinnedShortcut = pinned,
                    lastVisitedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun deleteBookmark(b: BrowserBookmarkEntity) {
        viewModelScope.launch { repository.deleteBrowserBookmark(b) }
    }

    fun savePageTextAsBook(title: String, url: String, rawText: String, onOpen: (Long) -> Unit) {
        viewModelScope.launch {
            val cleaned = rawText.trim().ifBlank { "No article text detected on page." }
            val chapters = EpubEngine.convertPlainTextToChapters(cleaned, title)
            val cover = EpubEngine.generateMinimalistCover(getApplication(), title.ifBlank { "Web Article" }, "Browser Capture")
            val book = BookEntity(
                title = title.ifBlank { "Captured Chapter" }.take(80),
                author = runCatching { java.net.URI(url).host }.getOrNull().orEmpty().ifBlank { "Web Capture" },
                tags = "Web Capture",
                collectionName = "Web Novels",
                sourceUrl = url,
                coverPath = cover,
                contentHash = EpubEngine.computeSha256(cleaned)
            )
            val (id, _) = repository.saveBookWithChapters(book, chapters, skipIfDuplicateHash = false)
            showToast("Saved to Lumina Reader")
            onOpen(id)
        }
    }

    // --- Backup / Sync / Export ---

    fun pushWebDavSync(url: String, user: String, pass: String) {
        viewModelScope.launch {
            settingsStore.update { it.copy(webDavUrl = url, webDavUser = user, webDavPass = pass) }
            val res = repository.pushWebDavBackup(url, user, pass)
            res.onSuccess { showToast(it) }.onFailure { showToast("Sync failed: ${it.localizedMessage}") }
        }
    }

    fun pullWebDavSync(url: String, user: String, pass: String) {
        viewModelScope.launch {
            val res = repository.pullWebDavBackup(url, user, pass)
            res.onSuccess { showToast("Restored $it rules & vocab entries") }
                .onFailure { showToast("Restore failed: ${it.localizedMessage}") }
        }
    }

    fun currentStreakDays(list: List<ReadingStatEntity> = stats.value): Int {
        val activeDates = list.filter { it.readingSeconds >= 60 }.map { it.dateKey }.toSet()
        var streak = 0
        var cursor = LocalDate.now()
        while (activeDates.contains(cursor.toString())) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun testAiConnection() {
        viewModelScope.launch {
            showToast("Testing AI connection…")
            when (val res = universalAiRepository.testConnection()) {
                is AiResult.Success -> showToast("Connected! Model replied: ${res.data.take(32)}")
                is AiResult.Error -> showToast(res.message)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        ttsEngine.release()
        ambientPlayer.stop()
    }
}
