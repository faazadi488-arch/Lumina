package com.example.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LuminaDao {
    // Books
    @Query("SELECT * FROM books ORDER BY CASE WHEN lastReadTimestamp > 0 THEN 0 ELSE 1 END, lastReadTimestamp DESC, addedAt DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId")
    fun observeBook(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE contentHash = :hash AND contentHash != '' LIMIT 1")
    suspend fun findBookByHash(hash: String): BookEntity?

    @Query("SELECT * FROM books WHERE LOWER(title) = LOWER(:title) AND LOWER(author) = LOWER(:author) LIMIT 1")
    suspend fun findBookByTitleAuthor(title: String, author: String): BookEntity?

    @Query("SELECT * FROM books")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: BookEntity): Long

    @Update
    suspend fun updateBook(book: BookEntity)

    @Delete
    suspend fun deleteBook(book: BookEntity)

    @Query("UPDATE books SET lastChapterIndex = :chapterIndex, lastParagraphIndex = :paragraphIndex, lastWordIndex = :wordIndex, lastReadTimestamp = :timestamp WHERE id = :bookId")
    suspend fun updateReadingProgress(bookId: Long, chapterIndex: Int, paragraphIndex: Int, wordIndex: Int, timestamp: Long)

    @Query("UPDATE books SET lastReadTimestamp = 0 WHERE id = :bookId")
    suspend fun clearRecentRead(bookId: Long)

    @Query("UPDATE books SET tags = :tags WHERE id = :bookId")
    suspend fun updateBookTags(bookId: Long, tags: String)

    // Chapters
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    fun observeChapters(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: Long): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId AND chapterIndex = :index LIMIT 1")
    suspend fun getChapter(bookId: Long, index: Int): ChapterEntity?

    @Query(
        """
        SELECT id, bookId, chapterIndex, title, arcLabel,
               substr(content, MAX(1, CASE WHEN instr(LOWER(content), LOWER(:query)) > 0 THEN instr(LOWER(content), LOWER(:query)) - 70 ELSE 1 END), 240) AS content,
               sourceUrl, wordCount, summary, isBroken, isDuplicate
        FROM chapters
        WHERE content LIKE '%' || :query || '%' OR title LIKE '%' || :query || '%'
        LIMIT 30
        """
    )
    suspend fun searchAcrossChapters(query: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapter(chapter: ChapterEntity): Long

    @Query("UPDATE chapters SET summary = :summary WHERE bookId = :bookId AND chapterIndex = :chapterIndex")
    suspend fun updateChapterSummary(bookId: Long, chapterIndex: Int, summary: String)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: Long)

    // Highlights & Bookmarks
    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, paragraphIndex ASC, createdAt DESC")
    fun observeHighlights(bookId: Long): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights ORDER BY createdAt DESC")
    fun observeAllHighlights(): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, paragraphIndex ASC")
    suspend fun getHighlightsOnce(bookId: Long): List<HighlightEntity>

    @Query("SELECT * FROM highlights ORDER BY createdAt DESC")
    suspend fun getAllHighlightsOnce(): List<HighlightEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHighlight(highlight: HighlightEntity): Long

    @Delete
    suspend fun deleteHighlight(highlight: HighlightEntity)

    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun deleteHighlightsForBook(bookId: Long)

    // Vocab
    @Query("SELECT * FROM vocab ORDER BY createdAt DESC")
    fun observeVocab(): Flow<List<VocabEntity>>

    @Query("SELECT * FROM vocab ORDER BY createdAt DESC")
    suspend fun getVocabOnce(): List<VocabEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVocab(entry: VocabEntity): Long

    @Delete
    suspend fun deleteVocab(entry: VocabEntity)

    // Glossary & Stat Tracker
    @Query("SELECT * FROM glossary WHERE bookId = :bookId ORDER BY term ASC")
    fun observeGlossary(bookId: Long): Flow<List<GlossaryEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGlossaryEntry(entry: GlossaryEntryEntity): Long

    @Query("SELECT * FROM glossary WHERE bookId = :bookId ORDER BY term ASC")
    suspend fun getGlossaryOnce(bookId: Long): List<GlossaryEntryEntity>

    @Query("DELETE FROM glossary WHERE bookId = :bookId")
    suspend fun deleteGlossaryForBook(bookId: Long)

    @Delete
    suspend fun deleteGlossaryEntry(entry: GlossaryEntryEntity)

    // Pronunciation Rules
    @Query("SELECT * FROM pronunciation_rules ORDER BY id DESC")
    fun observePronunciationRules(): Flow<List<PronunciationRuleEntity>>

    @Query("SELECT * FROM pronunciation_rules WHERE isEnabled = 1")
    suspend fun getEnabledPronunciationRules(): List<PronunciationRuleEntity>

    @Query("SELECT * FROM pronunciation_rules")
    suspend fun getAllPronunciationRulesOnce(): List<PronunciationRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPronunciationRule(rule: PronunciationRuleEntity): Long

    @Update
    suspend fun updatePronunciationRule(rule: PronunciationRuleEntity)

    @Delete
    suspend fun deletePronunciationRule(rule: PronunciationRuleEntity)

    // Stats
    @Query("SELECT * FROM reading_stats ORDER BY dateKey DESC LIMIT 90")
    fun observeRecentStats(): Flow<List<ReadingStatEntity>>

    @Query("SELECT * FROM reading_stats ORDER BY dateKey DESC")
    suspend fun getAllStatsOnce(): List<ReadingStatEntity>

    @Query("SELECT * FROM reading_stats WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getStatForDate(dateKey: String): ReadingStatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStat(stat: ReadingStatEntity)

    // Scraper Jobs
    @Query("SELECT * FROM scraper_jobs ORDER BY updatedAt DESC")
    fun observeScraperJobs(): Flow<List<ScraperJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScraperJob(job: ScraperJobEntity): Long

    @Update
    suspend fun updateScraperJob(job: ScraperJobEntity)

    @Delete
    suspend fun deleteScraperJob(job: ScraperJobEntity)

    // Site Profiles
    @Query("SELECT * FROM site_profiles ORDER BY displayName ASC")
    fun observeSiteProfiles(): Flow<List<SiteProfileEntity>>

    @Query("SELECT * FROM site_profiles")
    suspend fun getSiteProfilesOnce(): List<SiteProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSiteProfile(profile: SiteProfileEntity): Long

    @Delete
    suspend fun deleteSiteProfile(profile: SiteProfileEntity)

    // Browser Bookmarks & Shortcuts
    @Query("SELECT * FROM browser_bookmarks ORDER BY isPinnedShortcut DESC, lastVisitedAt DESC")
    fun observeBrowserBookmarks(): Flow<List<BrowserBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBrowserBookmark(bookmark: BrowserBookmarkEntity): Long

    @Delete
    suspend fun deleteBrowserBookmark(bookmark: BrowserBookmarkEntity)

    // Collections
    @Query("SELECT * FROM collections ORDER BY sortOrder ASC, name ASC")
    fun observeCollections(): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllCollectionsOnce(): List<CollectionEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Delete
    suspend fun deleteCollection(collection: CollectionEntity)
}
