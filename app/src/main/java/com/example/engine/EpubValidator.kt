package com.example.engine

import java.io.File
import java.util.zip.ZipFile

data class EpubValidationReport(
    val isValid: Boolean,
    val fileSizeBytes: Long,
    val chapterCount: Int,
    val readableChapters: Int,
    val totalWords: Int,
    val issues: List<String>,
) {
    fun summary(): String = if (isValid) {
        "Verified EPUB · $readableChapters/$chapterCount readable chapters · ${DeviceLibraryScanner.formatWordCount(totalWords)} · ${DeviceLibraryScanner.formatFileSize(fileSizeBytes)}"
    } else {
        "EPUB check failed: ${issues.joinToString("; ")}"
    }
}

data class ScrapedChapterPreview(
    val chapterIndex: Int,
    val title: String,
    val wordCount: Int,
    val excerpt: String,
)

data class ScrapedContentPreview(
    val bookId: Long,
    val title: String,
    val author: String,
    val sourceUrl: String,
    val validation: EpubValidationReport,
    val chapters: List<ScrapedChapterPreview>,
    val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Verifies every compiled EPUB archive before handing it to the reader or Downloads folder:
 *  - Valid ZIP structure & non-empty size
 *  - mimetype == application/epub+zip
 *  - META-INF/container.xml present
 *  - .opf package metadata present & readable
 *  - Chapter XHTML entries exist and contain actual readable text
 */
object EpubValidator {

    fun validate(epubFile: File?): EpubValidationReport {
        if (epubFile == null || !epubFile.exists()) {
            return EpubValidationReport(false, 0L, 0, 0, 0, listOf("EPUB file was not created"))
        }
        val size = epubFile.length()
        if (size < 512L) {
            return EpubValidationReport(false, size, 0, 0, 0, listOf("EPUB file is unexpectedly tiny ($size bytes)"))
        }
        return runCatching {
            ZipFile(epubFile).use { zip ->
                val issues = mutableListOf<String>()
                val mimeEntry = zip.getEntry("mimetype")
                if (mimeEntry == null) {
                    issues.add("Missing mimetype entry")
                } else {
                    val mime = zip.getInputStream(mimeEntry).bufferedReader(Charsets.UTF_8).use { it.readText().trim() }
                    if (mime != "application/epub+zip") {
                        issues.add("Invalid mimetype: $mime")
                    }
                }
                val containerEntry = zip.getEntry("META-INF/container.xml")
                if (containerEntry == null) {
                    issues.add("Missing META-INF/container.xml")
                }
                val opfEntry = zip.entries().asSequence().firstOrNull { !it.isDirectory && it.name.endsWith(".opf", ignoreCase = true) }
                if (opfEntry == null) {
                    issues.add("Missing OPF package document")
                }
                val chapterEntries = zip.entries().asSequence()
                    .filter {
                        !it.isDirectory &&
                            (it.name.endsWith(".xhtml", ignoreCase = true) || it.name.endsWith(".html", ignoreCase = true)) &&
                            !it.name.lowercase().contains("nav.xhtml") &&
                            !it.name.lowercase().contains("toc.xhtml")
                    }
                    .toList()

                var readable = 0
                var words = 0
                chapterEntries.forEach { ce ->
                    val raw = runCatching {
                        zip.getInputStream(ce).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    }.getOrDefault("")
                    val plain = raw
                        .replace(Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("""<[^>]+>"""), " ")
                        .replace(Regex("""\s+"""), " ")
                        .trim()
                    val wc = plain.split(' ').count { it.isNotBlank() }
                    if (wc >= 8) readable++
                    words += wc
                }
                if (chapterEntries.isEmpty()) {
                    issues.add("EPUB contains no chapter documents")
                } else if (readable == 0) {
                    issues.add("Chapters appear empty or contain no readable text")
                }
                EpubValidationReport(
                    isValid = issues.isEmpty(),
                    fileSizeBytes = size,
                    chapterCount = chapterEntries.size,
                    readableChapters = readable,
                    totalWords = words,
                    issues = issues
                )
            }
        }.getOrElse { e ->
            EpubValidationReport(
                isValid = false,
                fileSizeBytes = size,
                chapterCount = 0,
                readableChapters = 0,
                totalWords = 0,
                issues = listOf("ZIP/EPUB archive is unreadable: ${e.localizedMessage ?: "unknown error"}")
            )
        }
    }
}
