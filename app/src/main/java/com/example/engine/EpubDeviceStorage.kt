package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.ChapterEntity
import java.io.File

data class DeviceSaveResult(
    val epubPublicLocation: String,
    val chaptersFolderPath: String,
    val savedChapterFiles: Int,
)

/**
 * Zero-permission device storage exporter:
 *  - Exports the compiled EPUB to the user-visible Downloads/Lumina/ folder via MediaStore (API 29+)
 *    or app-external Downloads/Lumina/ (API 24-28).
 *  - Persists every scraped chapter as an individual UTF-8 .txt file inside
 *    Documents/LuminaChapters/<Novel Title (Ch. First–Last)>/ on device storage.
 */
object EpubDeviceStorage {

    private fun sanitizeFileName(raw: String, maxLen: Int = 90): String =
        raw.trim()
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '.', '_')
            .take(maxLen)
            .ifBlank { "Web_Novel" }

    fun saveNovelAndChapters(
        context: Context,
        epubFile: File?,
        namedNovelTitle: String,
        chapters: List<ChapterEntity>,
    ): DeviceSaveResult {
        val safeNovel = sanitizeFileName(namedNovelTitle)

        // 1. Save every individual chapter as a real UTF-8 .txt file on device storage
        val docsRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val chaptersDir = File(docsRoot, "LuminaChapters/$safeNovel").apply { mkdirs() }
        var writtenCount = 0
        chapters.forEachIndexed { idx, ch ->
            runCatching {
                val numPrefix = String.format("%04d", (ch.chapterIndex + 1).coerceAtLeast(idx + 1))
                val chName = sanitizeFileName(ch.title, maxLen = 60)
                val outFile = File(chaptersDir, "${numPrefix}_$chName.txt")
                outFile.writeText(
                    buildString {
                        appendLine(ch.title)
                        appendLine()
                        append(ch.content)
                    },
                    Charsets.UTF_8
                )
                writtenCount++
            }
        }

        // 2. Copy the compiled EPUB into the user-visible Downloads/Lumina/ folder (zero storage permissions!)
        val publicLocation = if (epubFile != null && epubFile.exists()) {
            val fileName = "$safeNovel.epub"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    val resolver = context.contentResolver
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                        put(MediaStore.Downloads.MIME_TYPE, "application/epub+zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/Lumina")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@runCatching ""
                    resolver.openOutputStream(uri)?.use { out ->
                        epubFile.inputStream().use { inp -> inp.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Downloads/Lumina/$fileName"
                }.getOrDefault("")
            } else {
                runCatching {
                    val dlRoot = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
                    val targetDir = File(dlRoot, "Lumina").apply { mkdirs() }
                    val target = File(targetDir, fileName)
                    epubFile.copyTo(target, overwrite = true)
                    target.absolutePath
                }.getOrDefault("")
            }
        } else ""

        return DeviceSaveResult(
            epubPublicLocation = publicLocation,
            chaptersFolderPath = chaptersDir.absolutePath,
            savedChapterFiles = writtenCount
        )
    }
}
