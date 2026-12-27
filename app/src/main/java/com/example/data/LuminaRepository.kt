package com.example.data

import android.content.Context
import com.example.engine.Ao3AutoTagger
import com.example.engine.SharedHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

class LuminaRepository(
    private val context: Context,
    private val dao: LuminaDao,
    val settingsStore: ReaderSettingsStore,
    val aiRepository: AiRepository,
) {
    private val httpClient get() = SharedHttpClient.instance

    val books: Flow<List<BookEntity>> = dao.observeAllBooks()
    val collections: Flow<List<CollectionEntity>> = dao.observeCollections()
    val allHighlights: Flow<List<HighlightEntity>> = dao.observeAllHighlights()
    val vocab: Flow<List<VocabEntity>> = dao.observeVocab()
    val pronunciationRules: Flow<List<PronunciationRuleEntity>> = dao.observePronunciationRules()
    val stats: Flow<List<ReadingStatEntity>> = dao.observeRecentStats()
    val scraperJobs: Flow<List<ScraperJobEntity>> = dao.observeScraperJobs()
    val siteProfiles: Flow<List<SiteProfileEntity>> = dao.observeSiteProfiles()
    val browserBookmarks: Flow<List<BrowserBookmarkEntity>> = dao.observeBrowserBookmarks()

    private val _autoTagStatus = MutableStateFlow("")
    val autoTagStatus: StateFlow<String> = _autoTagStatus.asStateFlow()

    fun setAutoTagStatus(status: String) {
        _autoTagStatus.value = status
    }

    fun observeBook(bookId: Long): Flow<BookEntity?> = dao.observeBook(bookId)
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>> = dao.observeChapters(bookId)
    fun observeHighlights(bookId: Long): Flow<List<HighlightEntity>> = dao.observeHighlights(bookId)
    fun observeGlossary(bookId: Long): Flow<List<GlossaryEntryEntity>> = dao.observeGlossary(bookId)

    suspend fun ensureSeeded() = SampleSeedData.seedIfNeeded(dao)

    suspend fun getAllBooksOnce(): List<BookEntity> = dao.getAllBooksOnce()

    suspend fun getBookById(bookId: Long): BookEntity? = dao.getBookById(bookId)
    suspend fun getChaptersForBook(bookId: Long): List<ChapterEntity> = dao.getChaptersForBook(bookId)
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity? = dao.getChapter(bookId, index)
    suspend fun getEnabledPronunciationRules(): List<PronunciationRuleEntity> = dao.getEnabledPronunciationRules()

    suspend fun searchAcrossBooks(query: String): List<Pair<BookEntity, ChapterEntity>> =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext emptyList()
            val chapters = runCatching { dao.searchAcrossChapters(query.trim()) }.getOrDefault(emptyList())
            if (chapters.isEmpty()) return@withContext emptyList()
            val booksMap = dao.getAllBooksOnce().associateBy { it.id }
            chapters.mapNotNull { ch -> booksMap[ch.bookId]?.let { it to ch } }
        }

    /**
     * Ultra-fast zero-copy insert for referenced books on device storage or SAF folders.
     * Stores only metadata + original file path/URI so importing hundreds of books is instant.
     * Chapters load lazily on open, and tags are analyzed silently in the background later.
     */
    suspend fun insertBookReference(
        book: BookEntity,
        skipIfDuplicateHash: Boolean = true,
    ): Pair<Long, Boolean> {
        if (skipIfDuplicateHash && book.contentHash.isNotBlank()) {
            val existing = dao.findBookByHash(book.contentHash)
            if (existing != null) return existing.id to true
        }
        val bookId = dao.insertBook(book)
        return bookId to false
    }

    suspend fun saveBookWithChapters(
        book: BookEntity,
        chapters: List<ChapterEntity>,
        skipIfDuplicateHash: Boolean = true,
    ): Pair<Long, Boolean> {
        if (skipIfDuplicateHash && book.contentHash.isNotBlank()) {
            val existing = dao.findBookByHash(book.contentHash)
            if (existing != null) {
                return existing.id to true // Duplicate detected!
            }
        }
        val bookId = dao.insertBook(
            book.copy(
                totalChapters = chapters.size,
                wordCount = chapters.sumOf { it.wordCount }.takeIf { it > 0 } ?: book.wordCount
            )
        )
        dao.insertChapters(chapters.mapIndexed { idx, ch -> ch.copy(bookId = bookId, chapterIndex = idx) })
        return bookId to false
    }

    suspend fun replaceChaptersForBook(
        bookId: Long,
        chapters: List<ChapterEntity>,
        wordCount: Int = chapters.sumOf { it.wordCount },
    ) {
        dao.deleteChaptersForBook(bookId)
        dao.insertChapters(chapters.mapIndexed { idx, ch -> ch.copy(bookId = bookId, chapterIndex = idx) })
        val book = dao.getBookById(bookId) ?: return
        dao.updateBook(
            book.copy(
                totalChapters = chapters.size,
                wordCount = wordCount.takeIf { it > 0 } ?: book.wordCount
            )
        )
    }

    suspend fun appendChaptersToBook(bookId: Long, newChapters: List<ChapterEntity>) {
        val existing = dao.getChaptersForBook(bookId)
        val startIndex = existing.size
        val toInsert = newChapters.mapIndexed { idx, ch ->
            ch.copy(bookId = bookId, chapterIndex = startIndex + idx)
        }
        dao.insertChapters(toInsert)
        val book = dao.getBookById(bookId) ?: return
        dao.updateBook(
            book.copy(
                totalChapters = startIndex + toInsert.size,
                lastDownloadedChapter = startIndex + toInsert.size,
                wordCount = book.wordCount + toInsert.sumOf { it.wordCount }
            )
        )
    }

    suspend fun updateProgress(bookId: Long, chapterIndex: Int, paragraphIndex: Int, wordIndex: Int) {
        dao.updateReadingProgress(bookId, chapterIndex, paragraphIndex, wordIndex, System.currentTimeMillis())
    }

    suspend fun clearRecentRead(bookId: Long) {
        dao.clearRecentRead(bookId)
    }

    suspend fun recordReadingDelta(seconds: Long, pages: Int, words: Int) {
        val dateKey = LocalDate.now().toString()
        val prev = dao.getStatForDate(dateKey)
        dao.upsertStat(
            ReadingStatEntity(
                dateKey = dateKey,
                readingSeconds = (prev?.readingSeconds ?: 0L) + seconds,
                pagesTurned = (prev?.pagesTurned ?: 0) + pages,
                wordsRead = (prev?.wordsRead ?: 0) + words,
            )
        )
    }

    suspend fun getHighlightsOnce(bookId: Long): List<HighlightEntity> = dao.getHighlightsOnce(bookId)
    suspend fun getGlossaryOnce(bookId: Long): List<GlossaryEntryEntity> = dao.getGlossaryOnce(bookId)

    suspend fun updateBook(book: BookEntity) = dao.updateBook(book)
    suspend fun deleteBook(book: BookEntity) {
        dao.deleteChaptersForBook(book.id)
        dao.deleteHighlightsForBook(book.id)
        dao.deleteGlossaryForBook(book.id)
        dao.deleteBook(book)
    }
    suspend fun updateBookTags(bookId: Long, tags: String) = dao.updateBookTags(bookId, tags)
    suspend fun updateChapterSummary(bookId: Long, chapterIndex: Int, summary: String) =
        dao.updateChapterSummary(bookId, chapterIndex, summary)

    suspend fun addHighlight(highlight: HighlightEntity) = dao.insertHighlight(highlight)
    suspend fun deleteHighlight(highlight: HighlightEntity) = dao.deleteHighlight(highlight)
    suspend fun addVocab(entry: VocabEntity) = dao.insertVocab(entry)
    suspend fun deleteVocab(entry: VocabEntity) = dao.deleteVocab(entry)
    suspend fun addGlossaryEntry(entry: GlossaryEntryEntity) = dao.insertGlossaryEntry(entry)
    suspend fun deleteGlossaryEntry(entry: GlossaryEntryEntity) = dao.deleteGlossaryEntry(entry)
    suspend fun addPronunciationRule(rule: PronunciationRuleEntity) = dao.insertPronunciationRule(rule)
    suspend fun updatePronunciationRule(rule: PronunciationRuleEntity) = dao.updatePronunciationRule(rule)
    suspend fun deletePronunciationRule(rule: PronunciationRuleEntity) = dao.deletePronunciationRule(rule)
    suspend fun addCollection(name: String, isLocked: Boolean = false) =
        dao.insertCollection(CollectionEntity(name = name.trim(), isLocked = isLocked))
    suspend fun deleteCollection(c: CollectionEntity) = dao.deleteCollection(c)

    suspend fun upsertScraperJob(job: ScraperJobEntity): Long = dao.insertScraperJob(job)
    suspend fun updateScraperJob(job: ScraperJobEntity) = dao.updateScraperJob(job)
    suspend fun deleteScraperJob(job: ScraperJobEntity) = dao.deleteScraperJob(job)

    suspend fun saveSiteProfile(profile: SiteProfileEntity) = dao.insertSiteProfile(profile)
    suspend fun deleteSiteProfile(profile: SiteProfileEntity) = dao.deleteSiteProfile(profile)
    suspend fun saveBrowserBookmark(b: BrowserBookmarkEntity) = dao.insertBrowserBookmark(b)
    suspend fun deleteBrowserBookmark(b: BrowserBookmarkEntity) = dao.deleteBrowserBookmark(b)

    suspend fun exportHighlightsMarkdown(bookId: Long): String {
        val book = dao.getBookById(bookId) ?: return "# Book Not Found"
        val highlights = dao.getHighlightsOnce(bookId)
        val vocabList = dao.getVocabOnce().filter { it.bookId == bookId }
        return buildString {
            appendLine("# ${book.title}")
            appendLine("_by ${book.author}_")
            if (book.tags.isNotBlank()) appendLine("\nTags: ${book.tags}")
            appendLine("\n## Highlights & Notes (${highlights.size})")
            if (highlights.isEmpty()) appendLine("- No highlights yet.")
            highlights.forEach { h ->
                val kind = if (h.isBookmark) "Bookmark" else "Highlight"
                appendLine("- **Ch. ${h.chapterIndex + 1} ($kind):** \"${h.selectedText}\"")
                if (h.note.isNotBlank()) appendLine("  - Note: ${h.note}")
            }
            if (vocabList.isNotEmpty()) {
                appendLine("\n## Saved Vocabulary (${vocabList.size})")
                vocabList.forEach { v ->
                    appendLine("- **${v.word}** (${v.targetLanguage}): ${v.translation}")
                    if (v.contextSentence.isNotBlank()) appendLine("  - Context: _${v.contextSentence}_")
                }
            }
        }
    }

    suspend fun exportVocabCsv(ankiTsv: Boolean = false): String {
        val entries = dao.getVocabOnce()
        val sep = if (ankiTsv) "\t" else ","
        val header = if (ankiTsv) "#separator:tab\n#html:false\n" else "Word,Translation,Language,Context\n"
        return buildString {
            append(header)
            entries.forEach { v ->
                fun clean(s: String): String =
                    if (ankiTsv) s.replace("\t", " ").replace("\n", " ")
                    else "\"${s.replace("\"", "\"\"")}\""
                appendLine(listOf(v.word, v.translation, v.targetLanguage, v.contextSentence).joinToString(sep) { clean(it) })
            }
        }
    }

    suspend fun buildBackupJson(): String = withContext(Dispatchers.IO) {
        val root = JSONObject()
        root.put("app", "Lumina")
        root.put("schemaVersion", 2)
        root.put("exportedAt", System.currentTimeMillis())

        val booksArr = JSONArray()
        dao.getAllBooksOnce().forEach { b ->
            booksArr.put(
                JSONObject()
                    .put("title", b.title)
                    .put("author", b.author)
                    .put("description", b.description)
                    .put("tags", b.tags)
                    .put("collection", b.collectionName)
                    .put("series", b.seriesName)
                    .put("sourceUrl", b.sourceUrl)
                    .put("contentHash", b.contentHash)
                    .put("wordCount", b.wordCount)
                    .put("totalChapters", b.totalChapters)
                    .put("lastChapterIndex", b.lastChapterIndex)
                    .put("lastParagraphIndex", b.lastParagraphIndex)
                    .put("lastWordIndex", b.lastWordIndex)
                    .put("lastReadTimestamp", b.lastReadTimestamp)
                    .put("isHidden", b.isHidden)
            )
        }
        root.put("books", booksArr)

        val collectionsArr = JSONArray()
        dao.getAllCollectionsOnce().forEach { c ->
            collectionsArr.put(
                JSONObject()
                    .put("name", c.name)
                    .put("isLocked", c.isLocked)
                    .put("sortOrder", c.sortOrder)
            )
        }
        root.put("collections", collectionsArr)

        val highlightsArr = JSONArray()
        dao.getAllHighlightsOnce().forEach { h ->
            highlightsArr.put(
                JSONObject()
                    .put("bookId", h.bookId)
                    .put("chapterIndex", h.chapterIndex)
                    .put("paragraphIndex", h.paragraphIndex)
                    .put("selectedText", h.selectedText)
                    .put("note", h.note)
                    .put("colorIndex", h.colorIndex)
                    .put("isBookmark", h.isBookmark)
                    .put("createdAt", h.createdAt)
            )
        }
        root.put("highlights", highlightsArr)

        val statsArr = JSONArray()
        dao.getAllStatsOnce().forEach { s ->
            statsArr.put(
                JSONObject()
                    .put("dateKey", s.dateKey)
                    .put("readingSeconds", s.readingSeconds)
                    .put("pagesTurned", s.pagesTurned)
                    .put("wordsRead", s.wordsRead)
            )
        }
        root.put("readingStats", statsArr)

        val rulesArr = JSONArray()
        dao.getAllPronunciationRulesOnce().forEach { r ->
            rulesArr.put(
                JSONObject()
                    .put("pattern", r.pattern)
                    .put("replacement", r.replacement)
                    .put("isRegex", r.isRegex)
                    .put("isEnabled", r.isEnabled)
            )
        }
        root.put("pronunciationRules", rulesArr)

        val vocabArr = JSONArray()
        dao.getVocabOnce().forEach { v ->
            vocabArr.put(
                JSONObject()
                    .put("word", v.word)
                    .put("translation", v.translation)
                    .put("context", v.contextSentence)
                    .put("lang", v.targetLanguage)
            )
        }
        root.put("vocab", vocabArr)

        root.toString(2)
    }

    suspend fun restoreBackupJson(jsonString: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject(jsonString)
            var restored = 0

            val collections = root.optJSONArray("collections")
            if (collections != null) {
                for (i in 0 until collections.length()) {
                    val obj = collections.getJSONObject(i)
                    val name = obj.optString("name").trim()
                    if (name.isNotBlank()) {
                        dao.insertCollection(
                            CollectionEntity(
                                name = name,
                                isLocked = obj.optBoolean("isLocked", false),
                                sortOrder = obj.optInt("sortOrder", i)
                            )
                        )
                        restored++
                    }
                }
            }

            // Merge saved tags & reading progress non-destructively into matching books
            val books = root.optJSONArray("books")
            if (books != null) {
                for (i in 0 until books.length()) {
                    val obj = books.getJSONObject(i)
                    val hash = obj.optString("contentHash")
                    val title = obj.optString("title").trim()
                    val author = obj.optString("author").trim()
                    val existing = (if (hash.isNotBlank()) dao.findBookByHash(hash) else null)
                        ?: (if (title.isNotBlank()) dao.findBookByTitleAuthor(title, author) else null)
                    if (existing != null) {
                        val mergedTagMap = linkedMapOf<String, String>()
                        listOf(existing.tags, obj.optString("tags"))
                            .flatMap { Ao3AutoTagger.splitMetadataValues(it) }
                            .forEach { t ->
                                val k = t.lowercase()
                                if (!mergedTagMap.containsKey(k)) mergedTagMap[k] = t
                            }
                        val backupTs = obj.optLong("lastReadTimestamp", 0L)
                        val useBackupProgress = backupTs > existing.lastReadTimestamp
                        dao.updateBook(
                            existing.copy(
                                tags = mergedTagMap.values.joinToString(", ").ifBlank { existing.tags },
                                description = existing.description.ifBlank { obj.optString("description") },
                                seriesName = existing.seriesName.ifBlank { obj.optString("series") },
                                collectionName = existing.collectionName.ifBlank { obj.optString("collection", "Library") },
                                lastChapterIndex = if (useBackupProgress) obj.optInt("lastChapterIndex", existing.lastChapterIndex) else existing.lastChapterIndex,
                                lastParagraphIndex = if (useBackupProgress) obj.optInt("lastParagraphIndex", existing.lastParagraphIndex) else existing.lastParagraphIndex,
                                lastWordIndex = if (useBackupProgress) obj.optInt("lastWordIndex", existing.lastWordIndex) else existing.lastWordIndex,
                                lastReadTimestamp = maxOf(existing.lastReadTimestamp, backupTs),
                                isHidden = existing.isHidden || obj.optBoolean("isHidden", false)
                            )
                        )
                        restored++
                    }
                }
            }

            val stats = root.optJSONArray("readingStats")
            if (stats != null) {
                for (i in 0 until stats.length()) {
                    val obj = stats.getJSONObject(i)
                    val key = obj.optString("dateKey")
                    if (key.isNotBlank()) {
                        val prev = dao.getStatForDate(key)
                        dao.upsertStat(
                            ReadingStatEntity(
                                dateKey = key,
                                readingSeconds = maxOf(prev?.readingSeconds ?: 0L, obj.optLong("readingSeconds", 0L)),
                                pagesTurned = maxOf(prev?.pagesTurned ?: 0, obj.optInt("pagesTurned", 0)),
                                wordsRead = maxOf(prev?.wordsRead ?: 0, obj.optInt("wordsRead", 0)),
                            )
                        )
                        restored++
                    }
                }
            }

            val rules = root.optJSONArray("pronunciationRules")
            if (rules != null) {
                for (i in 0 until rules.length()) {
                    val obj = rules.getJSONObject(i)
                    dao.insertPronunciationRule(
                        PronunciationRuleEntity(
                            pattern = obj.getString("pattern"),
                            replacement = obj.getString("replacement"),
                            isRegex = obj.optBoolean("isRegex", false),
                            isEnabled = obj.optBoolean("isEnabled", true),
                        )
                    )
                    restored++
                }
            }
            val vocab = root.optJSONArray("vocab")
            if (vocab != null) {
                for (i in 0 until vocab.length()) {
                    val obj = vocab.getJSONObject(i)
                    dao.insertVocab(
                        VocabEntity(
                            bookId = 0L,
                            word = obj.getString("word"),
                            translation = obj.optString("translation"),
                            contextSentence = obj.optString("context"),
                            targetLanguage = obj.optString("lang", "Spanish"),
                        )
                    )
                    restored++
                }
            }
            restored
        }
    }

    suspend fun pushWebDavBackup(url: String, user: String, pass: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(url.startsWith("http://") || url.startsWith("https://")) {
                    "Enter a valid http(s) WebDAV file URL"
                }
                val body = buildBackupJson().toRequestBody("application/json".toMediaType())
                val reqBuilder = Request.Builder().url(url.trim()).put(body)
                if (user.isNotBlank()) {
                    reqBuilder.header("Authorization", Credentials.basic(user, pass))
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("WebDAV HTTP ${resp.code}: ${resp.message}")
                    "Synced backup to WebDAV (${resp.code})"
                }
            }
        }

    suspend fun pullWebDavBackup(url: String, user: String, pass: String): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(url.startsWith("http://") || url.startsWith("https://")) {
                    "Enter a valid http(s) WebDAV file URL"
                }
                val reqBuilder = Request.Builder().url(url.trim()).get()
                if (user.isNotBlank()) {
                    reqBuilder.header("Authorization", Credentials.basic(user, pass))
                }
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) error("WebDAV HTTP ${resp.code}: ${resp.message}")
                    val text = resp.body?.string() ?: error("Empty WebDAV response")
                    restoreBackupJson(text).getOrThrow()
                }
            }
        }
}
