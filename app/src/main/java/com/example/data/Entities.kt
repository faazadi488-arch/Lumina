package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "books", indices = [Index("contentHash"), Index("seriesName")])
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "Unknown Author",
    val description: String = "",
    val tags: String = "",
    val collectionName: String = "General",
    val isHidden: Boolean = false,
    val seriesName: String = "",
    val seriesIndex: Int = 0,
    val sourceUrl: String = "",
    val mirrorUrl: String = "",
    val lastDownloadedChapter: Int = 0,
    val totalChapters: Int = 0,
    val lastChapterIndex: Int = 0,
    val lastParagraphIndex: Int = 0,
    val lastWordIndex: Int = 0,
    val lastReadTimestamp: Long = 0L,
    val filePath: String = "",
    val coverPath: String = "",
    val builtInCoverKey: String = "",
    val wordCount: Int = 0,
    val contentHash: String = "",
    val fileSizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "chapters", indices = [Index("bookId"), Index(value = ["bookId", "chapterIndex"])])
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val title: String,
    val arcLabel: String = "",
    val content: String,
    val sourceUrl: String = "",
    val wordCount: Int = 0,
    val isBroken: Boolean = false,
    val isDuplicate: Boolean = false,
    val summary: String = "",
)

@Entity(tableName = "highlights", indices = [Index("bookId")])
data class HighlightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val selectedText: String,
    val note: String = "",
    val colorIndex: Int = 0,
    val isBookmark: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "vocab", indices = [Index("bookId")])
data class VocabEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val word: String,
    val contextSentence: String,
    val translation: String,
    val targetLanguage: String = "Spanish",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "glossary", indices = [Index("bookId")])
data class GlossaryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val term: String,
    val role: String = "Character",
    val description: String = "",
    val firstChapterIndex: Int = 0,
    val customNote: String = "",
    val statsSummary: String = "",
)

@Entity(tableName = "pronunciation_rules")
data class PronunciationRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val replacement: String,
    val isRegex: Boolean = false,
    val isEnabled: Boolean = true,
    val note: String = "",
)

@Entity(tableName = "reading_stats")
data class ReadingStatEntity(
    @PrimaryKey val dateKey: String, // YYYY-MM-DD
    val readingSeconds: Long = 0L,
    val pagesTurned: Int = 0,
    val wordsRead: Int = 0,
)

@Entity(tableName = "scraper_jobs")
data class ScraperJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String = "Web Novel",
    val sourceUrl: String,
    val mirrorUrl: String = "",
    val titleSelector: String = "h1",
    val bodySelector: String = "article",
    val nextSelector: String = "a.next",
    val startChapter: Int = 1,
    val endChapter: Int = 10,
    val lastCompletedChapter: Int = 0,
    val totalDetected: Int = 0,
    val status: String = "PENDING", // PENDING, RUNNING, PAUSED, COMPLETED, FAILED
    val lastError: String = "",
    val cookiesHeader: String = "",
    val userAgent: String = "",
    val wifiOnly: Boolean = true,
    val useWebViewFallback: Boolean = false,
    val targetBookId: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "site_profiles", indices = [Index(value = ["domain"], unique = true)])
data class SiteProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val displayName: String,
    val titleSelector: String = "h1",
    val bodySelector: String = ".chapter-content",
    val nextSelector: String = "a[rel=next]",
    val tocSelector: String = ".chapter-list a",
    val authorSelector: String = ".author",
)

@Entity(tableName = "browser_bookmarks", indices = [Index(value = ["url"], unique = true)])
data class BrowserBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val isPinnedShortcut: Boolean = false,
    val lastVisitedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "collections", indices = [Index(value = ["name"], unique = true)])
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val isLocked: Boolean = false,
    val sortOrder: Int = 0,
)
