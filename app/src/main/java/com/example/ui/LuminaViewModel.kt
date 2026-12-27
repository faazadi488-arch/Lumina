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
import com.example.engine.AdaptiveConcurrencyGate
import com.example.engine.AdaptiveResourceGovernor
import com.example.engine.AmbientSoundPlayer
import com.example.engine.AppErrorDiagnostics
import com.example.engine.AppErrorReport
import com.example.engine.BookMetaStore
import com.example.engine.BookUserMeta
import com.example.engine.DeviceLibraryScanner
import com.example.engine.EpubEngine
import com.example.engine.EpubRepairResult
import com.example.engine.EpubRepairTool
import com.example.engine.GlowingTtsEngine
import com.example.engine.PendingScrapeTask
import com.example.engine.ScrapeForegroundService
import com.example.engine.ScrapeJobCoordinator
import com.example.engine.ScrapeSpeedConfig
import com.example.engine.ScraperPreview
import com.example.engine.TtsUiState
import com.example.engine.WebNovelScraper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

data class ReaderSessionState(
    val book: BookEntity? = null,
    val chapters: List<ChapterEntity> = emptyList(),
    val currentChapterIndex: Int = 0,
    val preloadedNextChapter: ChapterEntity? = null,
    val highlights: List<HighlightEntity> = emptyList(),
    val glossary: List<GlossaryEntryEntity> = emptyList(),
    val translationMap: Map<Int, String> = emptyMap(), // paragraphIndex -> translated text (current chapter)
    val chapterTranslations: Map<Pair<Int, Int>, String> = emptyMap(), // (chapterIndex, paragraphIndex) -> translated text
    val translationNotice: String = "",
    val activeSummary: String = "",
    val isTranslating: Boolean = false,
    val isSummarizing: Boolean = false,
    val showWhereWasI: Boolean = false,
)

data class SearchJumpTarget(
    val bookId: Long,
    val chapterIndex: Int,
    val query: String,
)

data class DeletedBookSnapshot(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val highlights: List<HighlightEntity> = emptyList(),
    val glossary: List<GlossaryEntryEntity> = emptyList(),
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

    val queuedScrapeNovels: StateFlow<List<PendingScrapeTask>> = ScrapeJobCoordinator.queuedNovels
    val scrapedContentPreview: StateFlow<com.example.engine.ScrapedContentPreview?> = ScrapeJobCoordinator.latestPreview

    fun dismissScrapedPreview() {
        ScrapeJobCoordinator.setLatestPreview(null)
    }

    private val _pendingBrowserUrl = MutableStateFlow<String?>(null)
    val pendingBrowserUrl: StateFlow<String?> = _pendingBrowserUrl.asStateFlow()

    private val _pendingStudioTab = MutableStateFlow<Int?>(null)
    val pendingStudioTab: StateFlow<Int?> = _pendingStudioTab.asStateFlow()

    private val _errorDialog = MutableStateFlow<AppErrorReport?>(null)
    val errorDialog: StateFlow<AppErrorReport?> = _errorDialog.asStateFlow()

    private val _pendingSearchJump = MutableStateFlow<SearchJumpTarget?>(null)
    val pendingSearchJump: StateFlow<SearchJumpTarget?> = _pendingSearchJump.asStateFlow()

    private val _undoDeleteSnapshot = MutableStateFlow<DeletedBookSnapshot?>(null)
    val undoDeleteSnapshot: StateFlow<DeletedBookSnapshot?> = _undoDeleteSnapshot.asStateFlow()

    fun queueSearchJump(bookId: Long, chapterIndex: Int, query: String) {
        _pendingSearchJump.value = SearchJumpTarget(bookId, chapterIndex, query)
    }

    fun consumeSearchJump(bookId: Long): SearchJumpTarget? {
        val current = _pendingSearchJump.value
        return if (current != null && current.bookId == bookId) {
            _pendingSearchJump.value = null
            current
        } else null
    }

    fun dismissUndoDelete() {
        val snapshot = _undoDeleteSnapshot.value ?: return
        _undoDeleteSnapshot.value = null
        // Permanently delete app-owned generated cover file if no other book references it
        val coverPath = snapshot.book.coverPath
        if (coverPath.isNotBlank()) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val filesRoot = getApplication<Application>().filesDir.canonicalPath + java.io.File.separator
                    val coverFile = java.io.File(coverPath)
                    if (coverFile.exists() && coverFile.canonicalPath.startsWith(filesRoot)) {
                        val stillUsed = books.value.any { it.coverPath == coverPath }
                        if (!stillUsed) coverFile.delete()
                    }
                }
            }
        }
    }

    fun undoDeleteBook() {
        val snapshot = _undoDeleteSnapshot.value ?: return
        _undoDeleteSnapshot.value = null
        viewModelScope.launch {
            val (newBookId, _) = repository.saveBookWithChapters(
                book = snapshot.book.copy(id = 0L),
                chapters = snapshot.chapters.map { it.copy(id = 0L, bookId = 0L) },
                skipIfDuplicateHash = false
            )
            snapshot.highlights.forEach { hl ->
                repository.addHighlight(hl.copy(id = 0L, bookId = newBookId))
            }
            snapshot.glossary.forEach { entry ->
                repository.addGlossaryEntry(entry.copy(id = 0L, bookId = newBookId))
            }
            showToast("Restored \"${snapshot.book.title}\"")
        }
    }

    private val _isScanningStorage = MutableStateFlow(false)
    val isScanningStorage: StateFlow<Boolean> = _isScanningStorage.asStateFlow()

    private val _storageScanProgress = MutableStateFlow("")
    val storageScanProgress: StateFlow<String> = _storageScanProgress.asStateFlow()

    private val _crossBookResults = MutableStateFlow<List<Pair<BookEntity, ChapterEntity>>>(emptyList())
    val crossBookResults: StateFlow<List<Pair<BookEntity, ChapterEntity>>> = _crossBookResults.asStateFlow()

    private val _unlockedHiddenShelf = MutableStateFlow(false)
    val unlockedHiddenShelf: StateFlow<Boolean> = _unlockedHiddenShelf.asStateFlow()

    val ttsEngine: GlowingTtsEngine = GlowingTtsEngine(application, viewModelScope) {
        val rs = _readerState.value
        val nextIdx = ttsEngine.state.value.chapterIndex + 1
        if (settings.value.ttsAutoNextChapter && nextIdx < rs.chapters.size) {
            val nextChapter = rs.chapters[nextIdx]
            selectChapter(nextIdx, autoStartTts = true)
            showToast("Continuing to ${nextChapter.title}")
        } else {
            ttsEngine.pause()
        }
    }
    val ttsState: StateFlow<TtsUiState> = ttsEngine.state
    private val ambientPlayer = AmbientSoundPlayer(viewModelScope)

    private var backgroundTagJob: Job? = null

    private fun scheduleBackgroundTagging(delayMs: Long = 2000L) {
        if (backgroundTagJob?.isActive == true) return
        backgroundTagJob = viewModelScope.launch {
            delay(delayMs)
            val appCtx = getApplication<Application>()
            val all = repository.getAllBooksOnce()
            val pending = all.filter { b ->
                b.tags.isBlank() || b.tags.equals("EPUB", true) || b.tags.equals("PDF", true)
            }
            if (pending.isEmpty()) return@launch
            val cursor = AtomicInteger(0)
            val completed = AtomicInteger(0)
            val gate = AdaptiveConcurrencyGate(appCtx)
            val maxPossibleWorkers = 3.coerceAtMost(pending.size)
            coroutineScope {
                (0 until maxPossibleWorkers).map {
                    async(Dispatchers.IO) {
                        while (isActive) {
                            val idx = cursor.getAndIncrement()
                            if (idx >= pending.size) break
                            val book = pending[idx]
                            var profile = AdaptiveResourceGovernor.evaluate(appCtx)
                            if (profile.isLowMemory) {
                                delay(1400L)
                                profile = AdaptiveResourceGovernor.evaluate(appCtx, forceRefresh = true)
                            }
                            gate.withAdaptivePermit({ it.taggingConcurrency }) {
                                val doneNow = completed.incrementAndGet()
                                repository.setAutoTagStatus(
                                    "Tagging (${doneNow}/${pending.size} · ${profile.tier.label})…"
                                )
                                runCatching {
                                    DeviceLibraryScanner.analyzeAndTagBookInBackground(appCtx, book, repository)
                                }
                            }
                            val yieldMs = AdaptiveResourceGovernor.evaluate(appCtx).taggingYieldMs
                            if (yieldMs > 0L) delay(yieldMs)
                        }
                    }
                }.awaitAll()
            }
            repository.setAutoTagStatus("")
        }
    }

    private var statsTickJob: Job? = null
    private var readerBookJob: Job? = null
    private var readerChaptersJob: Job? = null
    private var readerHighlightsJob: Job? = null
    private var readerGlossaryJob: Job? = null
    private var lazyLoadJob: Job? = null
    private var activeScraperJob: Job? = null
    private var lastLoadedChapterId: Long? = null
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
                    pronunciationRules = pronunciationRules.value,
                    autoNextChapter = s.ttsAutoNextChapter
                )
            }
        }
        viewModelScope.launch {
            ttsEngine.state
                .map { it.isPlaying }
                .distinctUntilChanged()
                .collect { playing ->
                    AdaptiveResourceGovernor.setTtsActive(playing)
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
                    pronunciationRules = rules,
                    autoNextChapter = s.ttsAutoNextChapter
                )
            }
        }
        viewModelScope.launch {
            ScrapeJobCoordinator.isBusy.collect { busy ->
                _isScraperBusy.value = busy
            }
        }
        viewModelScope.launch {
            ScrapeJobCoordinator.progressText.collect { text ->
                if (text.isNotBlank() || !ScrapeJobCoordinator.isBusy.value) {
                    _scraperProgressText.value = text
                }
            }
        }
        viewModelScope.launch {
            ScrapeJobCoordinator.lastResultMessage.collect { msg ->
                if (!msg.isNullOrBlank()) {
                    showToast(msg)
                    ScrapeJobCoordinator.consumeResultMessage()
                }
            }
        }
        viewModelScope.launch {
            ScrapeJobCoordinator.lastErrorReport.collect { report ->
                if (report != null) {
                    _errorDialog.value = report
                    ScrapeJobCoordinator.consumeErrorReport()
                }
            }
        }
    }

    fun showToast(msg: String) {
        _toastMessage.value = msg
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    fun showError(report: AppErrorReport) {
        _errorDialog.value = report
    }

    fun dismissError() {
        _errorDialog.value = null
    }

    fun queueOpenStudioTab(tabIndex: Int) {
        _pendingStudioTab.value = tabIndex
    }

    fun consumePendingStudioTab(): Int? {
        val t = _pendingStudioTab.value
        _pendingStudioTab.value = null
        return t
    }

    fun addScanFolderUri(uri: Uri) {
        addScanFolderPath(uri.toString())
    }

    fun addScanFolderPath(path: String) {
        val cleaned = path.trim()
        if (cleaned.isBlank()) return
        val current = settings.value.libraryScanFolders.lines().map { it.trim() }.filter { it.isNotBlank() }
        if (current.contains(cleaned)) {
            showToast("Folder is already added")
            return
        }
        val next = (current + cleaned).joinToString("\n")
        val label = DeviceLibraryScanner.formatFolderDisplayName(cleaned)
        viewModelScope.launch {
            settingsStore.update { it.copy(libraryScanFolders = next) }
            showToast("Added \"$label\" — scanning now…")
            scanSingleFolder(cleaned)
        }
    }

    fun removeScanFolderUri(uriStr: String) {
        val next = settings.value.libraryScanFolders.lines()
            .map { it.trim() }
            .filter { it.isNotBlank() && it != uriStr }
            .joinToString("\n")
        viewModelScope.launch {
            settingsStore.update { it.copy(libraryScanFolders = next) }
        }
    }

    fun clearScanFolders() {
        viewModelScope.launch {
            settingsStore.update { it.copy(libraryScanFolders = "") }
            showToast("Cleared custom scan folders")
        }
    }

    fun startDeviceStorageScan(forceFullDevice: Boolean = false) {
        if (_isScanningStorage.value) return
        val folders = settings.value.libraryScanFolders.lines().map { it.trim() }.filter { it.isNotBlank() }
        val useCustom = folders.isNotEmpty() && !forceFullDevice
        val hasAllFiles = DeviceLibraryScanner.hasStoragePermission(getApplication())
        if (!useCustom && !hasAllFiles) {
            return
        }
        _isScanningStorage.value = true
        _storageScanProgress.value = if (useCustom) "Scanning ${folders.size} selected folder(s)…" else "Scanning device storage…"
        viewModelScope.launch {
            try {
                val (added, updated) = if (useCustom) {
                    DeviceLibraryScanner.scanCustomFolders(
                        context = getApplication(),
                        folderUriStrings = folders,
                        repository = repository,
                        existingBooks = books.value,
                        onProgress = { msg -> _storageScanProgress.value = msg }
                    )
                } else {
                    DeviceLibraryScanner.scanDeviceStorage(
                        context = getApplication(),
                        repository = repository,
                        existingBooks = books.value,
                        onProgress = { msg -> _storageScanProgress.value = msg }
                    )
                }
                if (added > 0) {
                    showToast("Added $added new book(s) · tagging new books in background")
                    scheduleBackgroundTagging(delayMs = 2000L)
                } else {
                    showToast("Folder is up to date — no new books found")
                }
            } catch (e: Exception) {
                showError(
                    AppErrorReport(
                        title = "Storage Scan Failed",
                        reason = "Could not finish scanning your folders for EPUB & PDF files.",
                        suggestion = "Make sure storage permission is granted or add your book folder directly in Library → Folders.",
                        details = e.localizedMessage.orEmpty()
                    )
                )
            } finally {
                _isScanningStorage.value = false
                _storageScanProgress.value = ""
            }
        }
    }

    fun scanSingleFolder(folderUriString: String) {
        if (_isScanningStorage.value) {
            showToast("Another update is already running…")
            return
        }
        val friendlyName = DeviceLibraryScanner.formatFolderDisplayName(folderUriString)

        _isScanningStorage.value = true
        _storageScanProgress.value = "Updating $friendlyName…"
        viewModelScope.launch {
            try {
                val (added, _) = DeviceLibraryScanner.scanCustomFolders(
                    context = getApplication(),
                    folderUriStrings = listOf(folderUriString),
                    repository = repository,
                    existingBooks = books.value,
                    onProgress = { msg -> _storageScanProgress.value = "$friendlyName: $msg" }
                )
                if (added > 0) {
                    showToast("Added $added new book(s) from $friendlyName")
                    scheduleBackgroundTagging(delayMs = 1500L)
                } else {
                    showToast("$friendlyName is already up to date (saved tags kept)")
                }
            } catch (e: Exception) {
                showError(
                    AppErrorReport(
                        title = "Folder Update Failed",
                        reason = "Could not read books from \"$friendlyName\".",
                        suggestion = "The folder permission may have expired. Remove and re-add the folder in Import.",
                        details = e.localizedMessage.orEmpty()
                    )
                )
            } finally {
                _isScanningStorage.value = false
                _storageScanProgress.value = ""
            }
        }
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
        AdaptiveResourceGovernor.setReaderActive(true)
        readerBookJob?.cancel()
        readerChaptersJob?.cancel()
        readerHighlightsJob?.cancel()
        readerGlossaryJob?.cancel()
        lazyLoadJob?.cancel()

        lastLoadedChapterId = null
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
        var lazyLoadAttempted = false
        readerChaptersJob = viewModelScope.launch {
            repository.observeChapters(bookId).collect { chapters ->
                val needsHeal = chapters.isEmpty() || (
                    chapters.size == 1 && (
                        chapters[0].content == "No readable text found in EPUB." ||
                            chapters[0].content == "No readable chapters found inside this EPUB." ||
                            (chapters[0].isBroken && chapters[0].wordCount == 0)
                        )
                    )
                if (needsHeal && !lazyLoadAttempted) {
                    val bookNow = repository.getBookById(bookId)
                    if (bookNow != null && bookNow.filePath.isNotBlank()) {
                        lazyLoadAttempted = true
                        lazyLoadJob?.cancel()
                        lazyLoadJob = viewModelScope.launch {
                            lazyLoadChaptersFromSource(bookNow)
                        }
                    }
                    if (chapters.isEmpty()) return@collect
                }
                val jumpChapter = _pendingSearchJump.value?.takeIf { it.bookId == bookId }?.chapterIndex
                val currentIdx = (jumpChapter ?: _readerState.value.book?.lastChapterIndex ?: 0)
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
                // Only load paragraphs into TTS on initial open or when the active chapter ID changes
                // (prevents Room re-emissions from resetting active playback mid-chapter).
                if (ch != null && lastLoadedChapterId != ch.id && !ttsEngine.state.value.isPlaying) {
                    lastLoadedChapterId = ch.id
                    val paragraphs = splitParagraphs(ch.content)
                    ttsEngine.loadParagraphs(paragraphs, _readerState.value.book?.lastParagraphIndex ?: 0, safeIdx)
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
        AdaptiveResourceGovernor.setReaderActive(false)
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
        lastLoadedChapterId = ch.id
        _readerState.value = rs.copy(
            currentChapterIndex = index,
            preloadedNextChapter = nextCh,
            translationMap = emptyMap(),
            activeSummary = ch.summary
        )
        val paragraphs = splitParagraphs(ch.content)
        if (autoStartTts) {
            ttsEngine.loadAndPlayFrom(paragraphs, 0, index)
        } else {
            ttsEngine.loadParagraphs(paragraphs, 0, index)
        }
        rs.book?.let { b ->
            viewModelScope.launch {
                repository.updateProgress(b.id, index, 0, 0)
            }
        }
    }

    /**
     * Starts TTS from a specific paragraph inside any loaded chapter (e.g. inside Infinite Scroll)
     * without resetting the scroll view or dropping loaded chapters.
     */
    fun playChapterParagraph(chapterIndex: Int, paragraphIndex: Int) {
        val rs = _readerState.value
        val ch = rs.chapters.getOrNull(chapterIndex) ?: return
        lastLoadedChapterId = ch.id
        val paragraphs = splitParagraphs(ch.content)
        ttsEngine.loadAndPlayFrom(paragraphs, paragraphIndex, chapterIndex)
        if (rs.currentChapterIndex != chapterIndex) {
            _readerState.value = rs.copy(
                currentChapterIndex = chapterIndex,
                preloadedNextChapter = rs.chapters.getOrNull(chapterIndex + 1),
                activeSummary = ch.summary
            )
        }
        rs.book?.let { b ->
            viewModelScope.launch {
                repository.updateProgress(b.id, chapterIndex, paragraphIndex, 0)
            }
        }
    }

    /**
     * Silently updates active chapter metadata & saved reading progress as the user scrolls
     * past chapter boundaries in Infinite Scroll mode — without interrupting active TTS playback.
     */
    fun syncActiveChapterFromScroll(chapterIndex: Int) {
        val rs = _readerState.value
        if (chapterIndex == rs.currentChapterIndex) return
        val ch = rs.chapters.getOrNull(chapterIndex) ?: return
        _readerState.value = rs.copy(
            currentChapterIndex = chapterIndex,
            preloadedNextChapter = rs.chapters.getOrNull(chapterIndex + 1),
            activeSummary = ch.summary
        )
        rs.book?.let { b ->
            viewModelScope.launch {
                repository.updateProgress(b.id, chapterIndex, 0, 0)
            }
        }
    }

    fun saveParagraphProgress(paragraphIndex: Int, chapterIndex: Int = _readerState.value.currentChapterIndex) {
        val rs = _readerState.value
        val b = rs.book ?: return
        viewModelScope.launch {
            repository.updateProgress(b.id, chapterIndex, paragraphIndex, 0)
        }
    }

    fun clearBookRecentRead(bookId: Long) {
        viewModelScope.launch {
            repository.clearRecentRead(bookId)
            showToast("Removed from Recent Reads")
        }
    }

    companion object {
        private val PARAGRAPH_SPLIT_REGEX = Regex("""\n{2,}""")
        private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9._-]")
        private val SLUG_SEP_REGEX = Regex("""[-_]+""")
    }

    fun splitParagraphs(content: String): List<String> =
        content.split(PARAGRAPH_SPLIT_REGEX).map { it.trim() }.filter { it.isNotBlank() }

    fun updateSettings(transform: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            val prev = settings.value
            settingsStore.update(transform)
            val next = transform(prev)
            if (next.ambientSound != prev.ambientSound || next.ambientVolume != prev.ambientVolume) {
                ambientPlayer.play(next.ambientSound, next.ambientVolume)
            }
        }
    }

    fun updateBookUserMeta(bookId: Long, meta: BookUserMeta) {
        viewModelScope.launch {
            settingsStore.update { s ->
                s.copy(bookMetaJson = BookMetaStore.update(s.bookMetaJson, bookId, meta))
            }
        }
    }

    suspend fun getHighlightsMarkdown(bookId: Long): String =
        repository.exportHighlightsMarkdown(bookId)

    suspend fun repairEpubFromUri(context: android.content.Context, uri: Uri): EpubRepairResult =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val tempIn = java.io.File(context.cacheDir, "repair_in_${System.currentTimeMillis()}.epub")
                val outDir = java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "RepairedEPUBs")
                outDir.mkdirs()
                val rawName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                    ?.replace(SAFE_FILENAME_REGEX, "_")?.take(40).orEmpty()
                    .ifBlank { "book_${System.currentTimeMillis()}" }
                val outFile = java.io.File(outDir, "${rawName}_repaired.epub")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    tempIn.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext EpubRepairResult(success = false, message = "Could not open selected file.")
                val res = EpubRepairTool.repair(tempIn, outFile)
                tempIn.delete()
                res
            }.getOrElse { e ->
                AppErrorDiagnostics.log("EpubRepair", "URI repair error: ${e.message}")
                EpubRepairResult(success = false, message = "Repair failed: ${e.message ?: "Unknown error"}")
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

    fun translateParagraph(
        paragraphIndex: Int,
        text: String,
        targetLang: String = settings.value.targetTranslationLang,
        chapterIndex: Int = _readerState.value.currentChapterIndex,
    ) {
        viewModelScope.launch {
            _readerState.value = _readerState.value.copy(isTranslating = true)
            when (val res = repository.aiRepository.translatePassage(text, targetLang)) {
                is AiResult.Success -> {
                    val cur = _readerState.value
                    val nextMap = if (chapterIndex == cur.currentChapterIndex) {
                        cur.translationMap + (paragraphIndex to res.data)
                    } else cur.translationMap
                    val nextChapterMap = cur.chapterTranslations + ((chapterIndex to paragraphIndex) to res.data)
                    _readerState.value = cur.copy(
                        translationMap = nextMap,
                        chapterTranslations = nextChapterMap,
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

    val autoTagStatus: StateFlow<String> = repository.autoTagStatus

    fun autoTagBook(book: BookEntity) {
        viewModelScope.launch {
            val allCh = repository.getChaptersForBook(book.id)
            val ao3 = com.example.engine.Ao3AutoTagger.analyzeAndTag(book, allCh)
            val mergedSet = linkedSetOf<String>()
            ao3.allTags.forEach { if (it.isNotBlank()) mergedSet.add(it) }

            val aiEnabled = repository.aiRepository.isLiveAiEnabled
            if (aiEnabled) {
                val sample = allCh.take(2).joinToString("\n") { it.content.take(700) }
                when (val res = repository.aiRepository.suggestBookTags(book.title, book.author, sample)) {
                    is AiResult.Success -> {
                        res.data.forEach { tag ->
                            if (mergedSet.none { it.equals(tag, ignoreCase = true) }) mergedSet.add(tag)
                        }
                        showToast("Assigned ${mergedSet.size} AO3 + AI tags to \"${book.title}\"")
                    }
                    is AiResult.Error -> {
                        showToast("Assigned ${mergedSet.size} AO3 tags (AI skipped: ${res.message})")
                    }
                }
            } else {
                showToast("Assigned ${mergedSet.size} AO3-style tags to \"${book.title}\"")
            }
            repository.updateBookTags(book.id, mergedSet.joinToString(", "))
        }
    }

    fun addHighlight(
        paragraphIndex: Int,
        text: String,
        note: String,
        colorIndex: Int,
        isBookmark: Boolean = false,
        chapterIndex: Int = _readerState.value.currentChapterIndex,
    ) {
        val rs = _readerState.value
        val b = rs.book ?: return
        viewModelScope.launch {
            repository.addHighlight(
                HighlightEntity(
                    bookId = b.id,
                    chapterIndex = chapterIndex,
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

    private var crossBookSearchJob: Job? = null

    fun runCrossBookSearch(query: String) {
        crossBookSearchJob?.cancel()
        if (query.isBlank()) {
            _crossBookResults.value = emptyList()
            return
        }
        crossBookSearchJob = viewModelScope.launch {
            _crossBookResults.value = repository.searchAcrossBooks(query)
        }
    }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        updateSettings { current ->
            val updated = (listOf(clean) + current.recentSearches.lines().map { it.trim() }.filter { it.isNotBlank() && !it.equals(clean, true) })
                .take(25)
            current.copy(recentSearches = updated.joinToString("\n"))
        }
    }

    fun removeRecentSearch(query: String) {
        val clean = query.trim()
        updateSettings { current ->
            val updated = current.recentSearches.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals(clean, ignoreCase = true) }
            current.copy(recentSearches = updated.joinToString("\n"))
        }
    }

    fun clearRecentSearches() {
        updateSettings { it.copy(recentSearches = "") }
    }

    // --- Import / Convert / Merge / Split ---

    private suspend fun lazyLoadChaptersFromSource(book: BookEntity) {
        val ctx = getApplication<Application>()
        val path = book.filePath
        val isPdf = book.collectionName.equals("PDFs", true) || path.endsWith(".pdf", true)
        if (isPdf) {
            val info = listOf(
                ChapterEntity(
                    bookId = book.id,
                    chapterIndex = 0,
                    title = book.title,
                    content = "PDF Document: ${book.title}\n\nSize: ${DeviceLibraryScanner.formatFileSize(book.fileSizeBytes)}\n\nLocation: $path\n\nEstimated length: ${DeviceLibraryScanner.formatWordCount(book.wordCount)}",
                    wordCount = book.wordCount
                )
            )
            repository.replaceChaptersForBook(book.id, info, book.wordCount)
            return
        }
        showToast("Loading \"${book.title}\"…")
        val parsed = if (path.startsWith("content://")) {
            EpubEngine.importFromUri(ctx, Uri.parse(path), book.title + ".epub")
        } else {
            val file = File(path)
            if (!file.exists()) {
                Result.failure(java.io.FileNotFoundException("File not found at $path"))
            } else {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    runCatching { EpubEngine.parseEpubFile(ctx, file, book.title) }
                }
            }
        }
        parsed.onSuccess { res ->
            val chapters = res.chapters.ifEmpty {
                listOf(ChapterEntity(bookId = book.id, chapterIndex = 0, title = book.title, content = "No readable chapters found inside this EPUB.", wordCount = 0, isBroken = true))
            }
            repository.replaceChaptersForBook(book.id, chapters)
            // Update real title/author/cover if we only had a placeholder filename
            val updatedBook = repository.getBookById(book.id) ?: return@onSuccess
            repository.updateBook(
                updatedBook.copy(
                    title = if (updatedBook.title.contains("_") && res.book.title.isNotBlank()) res.book.title else updatedBook.title,
                    author = if (updatedBook.author == "EPUB" || updatedBook.author == "Unknown Author") res.book.author.ifBlank { updatedBook.author } else updatedBook.author,
                    coverPath = updatedBook.coverPath.ifBlank { res.book.coverPath },
                    description = updatedBook.description.ifBlank { res.book.description }
                )
            )
        }.onFailure { err ->
            showError(
                AppErrorReport(
                    title = "Couldn't Open Book",
                    reason = "Lumina couldn't read \"${book.title}\" from its original location.",
                    suggestion = "Make sure the file hasn't been moved or deleted, and that folder access permission is still granted.",
                    details = "$path\n${err.localizedMessage.orEmpty()}"
                )
            )
        }
    }

    /**
     * Zero-copy fast import: registers direct references to the original URIs without copying
     * files or parsing chapters upfront. Books open immediately on tap (lazy load), and AO3-style
     * tags run quietly in the background later.
     */
    fun importFiles(uris: List<Uri>, getFileName: (Uri) -> String, customTitle: String = "", customAuthor: String = "") {
        if (uris.isEmpty()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val ctx = getApplication<Application>()
            var imported = 0
            var duplicates = 0
            uris.forEach { uri ->
                runCatching {
                    ctx.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val name = getFileName(uri)
                val size = runCatching {
                    ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L
                    } ?: 0L
                }.getOrDefault(0L)
                val lower = name.lowercase()
                val isPdf = lower.endsWith(".pdf")
                val cleanTitle = customTitle.takeIf { it.isNotBlank() && uris.size == 1 }
                    ?: name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifBlank { name }
                val author = customAuthor.takeIf { it.isNotBlank() && uris.size == 1 }
                    ?: if (isPdf) "PDF Document" else "EPUB"
                val hash = EpubEngine.computeSha256("$name|$size")
                val (_, isDup) = repository.insertBookReference(
                    BookEntity(
                        title = cleanTitle,
                        author = author,
                        tags = if (isPdf) "PDF" else "EPUB",
                        collectionName = if (isPdf) "PDFs" else "Imported",
                        totalChapters = 0,
                        filePath = uri.toString(),
                        fileSizeBytes = size,
                        contentHash = hash
                    ),
                    skipIfDuplicateHash = true
                )
                if (isDup) duplicates++ else imported++
            }
            val msg = buildString {
                append("Added $imported book${if (imported == 1) "" else "s"} instantly")
                if (duplicates > 0) append(" · $duplicates duplicate${if (duplicates == 1) "" else "s"} skipped")
                if (imported > 0) append(" · tagging in background")
            }
            showToast(msg)
            if (imported > 0) scheduleBackgroundTagging(delayMs = 2000L)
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
            val savedChapters = runCatching { repository.getChaptersForBook(book.id) }.getOrDefault(emptyList())
            val savedHighlights = runCatching { repository.getHighlightsOnce(book.id) }.getOrDefault(emptyList())
            val savedGlossary = runCatching { repository.getGlossaryOnce(book.id) }.getOrDefault(emptyList())
            repository.deleteBook(book)
            _undoDeleteSnapshot.value = DeletedBookSnapshot(book, savedChapters, savedHighlights, savedGlossary)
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
                showError(AppErrorDiagnostics.diagnoseWebExtraction(url = url.trim(), error = err))
            }
            _isScraperBusy.value = false
        }
    }

    private fun currentSpeedConfig(): ScrapeSpeedConfig {
        val s = settings.value
        return ScrapeSpeedConfig(
            noDelay = s.scrapeNoDelay,
            randomDelay = s.scrapeRandomDelay,
            minDelayMs = s.scrapeMinDelayMs,
            maxDelayMs = s.scrapeMaxDelayMs
        )
    }

    private fun launchScrapeBatch(
        tasks: List<PendingScrapeTask>,
        onSingleBookSaved: ((Long) -> Unit)? = null,
    ) {
        if (tasks.isEmpty()) return
        val runBg = settings.value.scrapeInBackground
        if (runBg && ScrapeForegroundService.startBatch(getApplication(), tasks)) {
            if (onSingleBookSaved != null && tasks.size == 1) {
                viewModelScope.launch {
                    ScrapeJobCoordinator.lastCompletedBookId.collect { id ->
                        if (id != null) {
                            ScrapeJobCoordinator.consumeCompletedBookId()
                            onSingleBookSaved(id)
                            return@collect
                        }
                    }
                }
            }
            if (tasks.size > 1) {
                showToast("Scraping ${tasks.size} novels in background…")
            }
            return
        }
        // Fallback: run directly in ViewModel scope (still supports Stop & Save + Downloads/Lumina export!)
        activeScraperJob?.cancel()
        val label = if (tasks.size == 1) tasks.first().title else "${tasks.size} novels"
        val totalEst = tasks.sumOf {
            if (it.mode == PendingScrapeTask.Mode.AUTO_BROWSER) it.chapterLinks.size.coerceAtLeast(1)
            else (it.endChapter - it.startChapter + 1).coerceAtLeast(1)
        }
        ScrapeJobCoordinator.markStarted(label, totalEst, tasks.size)
        activeScraperJob = viewModelScope.launch {
            val (_, _, lastBookId) = ScrapeForegroundService.runBatch(
                context = getApplication(),
                repository = repository,
                tasks = tasks
            )
            if (onSingleBookSaved != null && tasks.size == 1 && lastBookId != null) {
                onSingleBookSaved(lastBookId)
            }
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
        val task = PendingScrapeTask(
            mode = PendingScrapeTask.Mode.RANGE,
            sourceUrl = url.trim(),
            mirrorUrl = mirrorUrl.trim(),
            title = title.ifBlank { _scraperPreview.value?.title ?: "Web Novel" },
            author = author.ifBlank { _scraperPreview.value?.author ?: "Web Novel" },
            startChapter = startChapter,
            endChapter = endChapter,
            cookies = sharedCookies,
            userAgent = sharedUserAgent,
            wifiOnly = wifiOnly,
            speedConfig = currentSpeedConfig(),
            runInBackground = settings.value.scrapeInBackground
        )
        launchScrapeBatch(listOf(task))
    }

    /**
     * Gracefully stops any active scrape (in-app or background service) and compiles
     * all chapters scraped so far into an EPUB saved to the Library & Downloads/Lumina.
     */
    fun cancelActiveScrape() {
        ScrapeForegroundService.requestStop(getApplication())
        showToast("Stopping & saving all chapters scraped so far…")
    }

    fun addBrowserNovelToBatchQueue(
        sourceUrl: String,
        title: String,
        author: String,
        chapterLinks: List<Pair<String, String>>,
        tocUrl: String? = null,
        firstChapterUrl: String? = null,
    ) {
        if (sourceUrl.isBlank()) return
        val task = PendingScrapeTask(
            mode = PendingScrapeTask.Mode.AUTO_BROWSER,
            sourceUrl = sourceUrl.trim(),
            title = title.trim().ifBlank { "Web Novel" },
            author = author.trim().ifBlank { "Web Novel" },
            chapterLinks = chapterLinks,
            tocUrl = tocUrl,
            firstChapterUrl = firstChapterUrl,
            cookies = sharedCookies,
            userAgent = sharedUserAgent,
            speedConfig = currentSpeedConfig(),
            runInBackground = settings.value.scrapeInBackground
        )
        ScrapeJobCoordinator.addToBatchQueue(task)
        showToast("Added \"${task.title}\" to batch queue (${ScrapeJobCoordinator.queuedNovels.value.size} queued)")
    }

    fun removeFromBatchQueue(taskId: String) {
        ScrapeJobCoordinator.removeFromBatchQueue(taskId)
    }

    fun clearBatchQueue() {
        ScrapeJobCoordinator.clearBatchQueue()
    }

    fun startBatchScrapeQueue() {
        val current = ScrapeJobCoordinator.queuedNovels.value
        if (current.isEmpty()) {
            showToast("Batch queue is empty")
            return
        }
        val speed = currentSpeedConfig()
        val bg = settings.value.scrapeInBackground
        val updated = current.map { it.copy(speedConfig = speed, runInBackground = bg) }
        ScrapeJobCoordinator.clearBatchQueue()
        launchScrapeBatch(updated)
    }

    fun scrapeMultipleUrlsTogether(rawUrls: String, startChapter: Int = 1, endChapter: Int = 25) {
        val urls = rawUrls.lines().map { it.trim() }.filter { it.startsWith("http://") || it.startsWith("https://") }.distinct()
        if (urls.isEmpty()) {
            showToast("Paste at least one valid novel URL per line")
            return
        }
        val speed = currentSpeedConfig()
        val bg = settings.value.scrapeInBackground
        val tasks = urls.mapIndexed { idx, u ->
            val slugTitle = runCatching {
                val seg = java.net.URI(u).path.trim('/').split('/').lastOrNull { it.isNotBlank() && it != "chapters" && it != "toc" }.orEmpty()
                seg.replace(SLUG_SEP_REGEX, " ").replaceFirstChar { it.uppercase() }.take(60)
            }.getOrDefault("").ifBlank { "Novel ${idx + 1}" }
            PendingScrapeTask(
                mode = PendingScrapeTask.Mode.RANGE,
                sourceUrl = u,
                title = slugTitle,
                author = "Web Novel",
                startChapter = startChapter,
                endChapter = endChapter.coerceAtLeast(startChapter),
                cookies = sharedCookies,
                userAgent = sharedUserAgent,
                speedConfig = speed,
                runInBackground = bg
            )
        }
        launchScrapeBatch(tasks)
    }

    /**
     * Automatically downloads the full text of every selected chapter link (following TOC or
     * "Start Reading" / Next Chapter links if starting on an intro page), compiles all full
     * chapters into one offline .epub file named "<Title> (Ch. First–Last)", saves it to
     * Downloads/Lumina + the Library, and invokes [onComplete].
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
        val task = PendingScrapeTask(
            mode = PendingScrapeTask.Mode.AUTO_BROWSER,
            sourceUrl = sourceUrl.trim(),
            title = title.trim().ifBlank { "Web Novel" },
            author = author.trim().ifBlank { "Web Novel" },
            chapterLinks = chapterLinks,
            tocUrl = tocUrl,
            firstChapterUrl = firstChapterUrl,
            maxFallbackChapters = maxFallbackChapters,
            cookies = sharedCookies,
            userAgent = sharedUserAgent,
            speedConfig = currentSpeedConfig(),
            runInBackground = settings.value.scrapeInBackground
        )
        launchScrapeBatch(listOf(task), onSingleBookSaved = onComplete)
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
