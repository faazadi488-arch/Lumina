package com.example.engine

import android.content.Context
import android.net.Uri
import com.example.data.BookEntity
import com.example.data.HighlightEntity
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Fast partial file hashing for duplicate detection across large books without reading
 * the full file into memory. Hashes: fileSize + first 64KB + last 64KB.
 */
object FileHashUtil {
    private const val CHUNK_SIZE = 64 * 1024

    fun computePartialHash(file: File): String? = runCatching {
        if (!file.exists() || !file.isFile) return null
        val size = file.length()
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(size.toString().toByteArray(Charsets.UTF_8))

        RandomAccessFile(file, "r").use { raf ->
            val buffer = ByteArray(CHUNK_SIZE)
            val headRead = raf.read(buffer, 0, CHUNK_SIZE.coerceAtMost(size.toInt().coerceAtLeast(0)))
            if (headRead > 0) digest.update(buffer, 0, headRead)

            if (size > CHUNK_SIZE) {
                val tailOffset = (size - CHUNK_SIZE).coerceAtLeast(0L)
                raf.seek(tailOffset)
                val tailRead = raf.read(buffer, 0, CHUNK_SIZE)
                if (tailRead > 0) digest.update(buffer, 0, tailRead)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    fun computePartialHash(context: Context, uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        val fd = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return null
        val size = fd.length.coerceAtLeast(0L)
        digest.update(size.toString().toByteArray(Charsets.UTF_8))
        fd.use {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val head = ByteArray(CHUNK_SIZE)
                val headRead = stream.read(head)
                if (headRead > 0) digest.update(head, 0, headRead)

                // Read trailing window if file exceeds head chunk
                val tailRing = ByteArray(CHUNK_SIZE)
                var totalTailBytes = 0
                val scratch = ByteArray(8192)
                var read = stream.read(scratch)
                while (read != -1) {
                    if (read >= CHUNK_SIZE) {
                        System.arraycopy(scratch, read - CHUNK_SIZE, tailRing, 0, CHUNK_SIZE)
                        totalTailBytes = CHUNK_SIZE
                    } else {
                        val keep = (CHUNK_SIZE - read).coerceAtMost(totalTailBytes)
                        if (keep > 0) {
                            System.arraycopy(tailRing, totalTailBytes - keep, tailRing, 0, keep)
                        }
                        System.arraycopy(scratch, 0, tailRing, keep, read)
                        totalTailBytes = (keep + read).coerceAtMost(CHUNK_SIZE)
                    }
                    read = stream.read(scratch)
                }
                if (totalTailBytes > 0) digest.update(tailRing, 0, totalTailBytes)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}

/**
 * Strips common web novel watermark lines, anti-scraping zero-width characters,
 * and excessive blank space while preserving story formatting.
 */
object BoilerplateScrubber {
    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200D\\uFEFF\\u2060]")
    private val MULTI_BLANK_LINES = Regex("\\n{3,}")
    private val WATERMARK_PATTERNS = listOf(
        Regex("(?im)^\\s*(?:read|find|enjoy)\\s+(?:the\\s+)?(?:latest|more|full)?\\s*(?:chapters?|novel|story)\\s+(?:at|on)\\s+.+$"),
        Regex("(?im)^\\s*(?:novel(?:full|bin|pub|next)|webnovel|wuxiaworld|boxnovel|lightnovelpub|freewebnovel|readnovelfull)\\.(?:com|net|org|me|co|io).*$"),
        Regex("(?im)^\\s*(?:if you find any errors|please report them|advertisement|sponsored content)\\s*.*$"),
        Regex("(?im)^\\s*\\[?\\s*(?:this chapter is updated by|source:|tl:|ed:|pr:)\\s*[^\\n]{0,80}\\]?\\s*$")
    )

    fun clean(raw: String): String {
        if (raw.isBlank()) return raw
        var text = raw.replace("\r\n", "\n").replace("\r", "\n")
        text = ZERO_WIDTH_REGEX.replace(text, "")
        for (pattern in WATERMARK_PATTERNS) {
            text = pattern.replace(text, "")
        }
        text = MULTI_BLANK_LINES.replace(text, "\n\n")
        return text.trim()
    }
}

data class EpubRepairResult(
    val success: Boolean,
    val outputFile: File? = null,
    val entriesRepaired: Int = 0,
    val xmlFilesSanitized: Int = 0,
    val message: String
)

/**
 * Repairs common EPUB packaging issues: missing/compressed `mimetype`, invalid XML control
 * characters inside XHTML/OPF/NCX files, and missing `META-INF/container.xml` pointer.
 */
object EpubRepairTool {
    private val INVALID_XML_CHARS = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]")

    fun repair(inputFile: File, outputFile: File): EpubRepairResult {
        if (!inputFile.exists() || inputFile.length() == 0L) {
            return EpubRepairResult(success = false, message = "Input EPUB file is missing or empty.")
        }
        return runCatching {
            val entries = linkedMapOf<String, ByteArray>()
            var opfCandidate: String? = null
            var hasContainerXml = false
            var xmlSanitized = 0
            var entriesRepaired = 0

            ZipFile(inputFile).use { zip ->
                val enumEntries = zip.entries()
                while (enumEntries.hasMoreElements()) {
                    val entry = enumEntries.nextElement()
                    if (entry.isDirectory) continue
                    val normalizedName = entry.name.replace('\\', '/').trimStart('/')
                    if (normalizedName.isBlank() || normalizedName.equals("mimetype", ignoreCase = true)) {
                        if (normalizedName.equals("mimetype", ignoreCase = true) &&
                            entry.method != ZipEntry.STORED
                        ) {
                            entriesRepaired++
                        }
                        continue
                    }
                    if (normalizedName.equals("META-INF/container.xml", ignoreCase = true)) {
                        hasContainerXml = true
                    }
                    if (normalizedName.endsWith(".opf", ignoreCase = true) && opfCandidate == null) {
                        opfCandidate = normalizedName
                    }

                    val rawBytes = zip.getInputStream(entry).use { it.readBytes() }
                    val lower = normalizedName.lowercase(Locale.ROOT)
                    if (lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".xml") ||
                        lower.endsWith(".opf") || lower.endsWith(".ncx")
                    ) {
                        val originalText = rawBytes.toString(Charsets.UTF_8)
                        val cleanedText = INVALID_XML_CHARS.replace(originalText, "")
                            .replace("\uFEFF", "")
                        if (cleanedText.length != originalText.length) {
                            xmlSanitized++
                            entriesRepaired++
                        }
                        entries[normalizedName] = cleanedText.toByteArray(Charsets.UTF_8)
                    } else {
                        entries[normalizedName] = rawBytes
                    }
                }
            }

            if (!hasContainerXml && opfCandidate != null) {
                val containerXml = """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                      <rootfiles>
                        <rootfile full-path="$opfCandidate" media-type="application/oebps-package+xml"/>
                      </rootfiles>
                    </container>
                """.trimIndent()
                entries["META-INF/container.xml"] = containerXml.toByteArray(Charsets.UTF_8)
                entriesRepaired++
            }

            if (entries.isEmpty()) {
                return EpubRepairResult(success = false, message = "No readable entries found in EPUB archive.")
            }

            outputFile.parentFile?.mkdirs()
            val tempOut = File(outputFile.parentFile, "${outputFile.name}.tmp")
            ZipOutputStream(FileOutputStream(tempOut)).use { zos ->
                // Spec requires uncompressed `mimetype` as the very first archive entry
                val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
                val crc = CRC32().apply { update(mimeBytes) }
                val mimeEntry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    this.crc = crc.value
                }
                zos.putNextEntry(mimeEntry)
                zos.write(mimeBytes)
                zos.closeEntry()

                for ((name, data) in entries) {
                    val outEntry = ZipEntry(name)
                    zos.putNextEntry(outEntry)
                    zos.write(data)
                    zos.closeEntry()
                }
            }

            if (outputFile.exists()) outputFile.delete()
            if (!tempOut.renameTo(outputFile)) {
                FileInputStream(tempOut).use { input ->
                    FileOutputStream(outputFile).use { output -> input.copyTo(output) }
                }
                tempOut.delete()
            }

            val summary = "Repaired ${entries.size} entries ($xmlSanitized XML sanitized, $entriesRepaired fixes applied)."
            AppErrorDiagnostics.log("EpubRepair", summary)
            EpubRepairResult(
                success = true,
                outputFile = outputFile,
                entriesRepaired = entriesRepaired,
                xmlFilesSanitized = xmlSanitized,
                message = summary
            )
        }.getOrElse { err ->
            AppErrorDiagnostics.log("EpubRepair", "Repair failed: ${err.message}")
            EpubRepairResult(
                success = false,
                message = "Could not repair EPUB: ${err.message ?: "Archive corrupted"}"
            )
        }
    }
}

enum class BookReadingStatus(val label: String) {
    WANT_TO_READ("Want to Read"),
    READING("Reading"),
    ON_HOLD("On Hold"),
    COMPLETED("Completed"),
    DNF("DNF");

    companion object {
        fun fromName(name: String?): BookReadingStatus? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.label.equals(name, ignoreCase = true) }
    }
}

data class BookUserMeta(
    val status: String = BookReadingStatus.READING.name,
    val rating: Int = 0, // 0 = unrated, 1..5 stars
    val note: String = ""
)

/**
 * Persists lightweight per-book user metadata (reading status, star rating, private notes)
 * inside DataStore JSON so upgrading never requires a destructive Room schema migration.
 */
object BookMetaStore {
    fun parse(json: String): Map<Long, BookUserMeta> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val root = JSONObject(json)
            val result = mutableMapOf<Long, BookUserMeta>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val bookId = key.toLongOrNull() ?: continue
                val obj = root.optJSONObject(key) ?: continue
                result[bookId] = BookUserMeta(
                    status = obj.optString("status", BookReadingStatus.READING.name),
                    rating = obj.optInt("rating", 0).coerceIn(0, 5),
                    note = obj.optString("note", "")
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun serialize(map: Map<Long, BookUserMeta>): String {
        val root = JSONObject()
        for ((bookId, meta) in map) {
            val obj = JSONObject()
                .put("status", meta.status)
                .put("rating", meta.rating.coerceIn(0, 5))
                .put("note", meta.note)
            root.put(bookId.toString(), obj)
        }
        return root.toString()
    }

    fun update(currentJson: String, bookId: Long, meta: BookUserMeta): String {
        val mutable = parse(currentJson).toMutableMap()
        mutable[bookId] = meta
        return serialize(mutable)
    }
}

/**
 * Exports book highlights and private notes as clean Obsidian/Notion-ready Markdown.
 */
object HighlightsExporter {
    fun toMarkdown(
        book: BookEntity,
        highlights: List<HighlightEntity>,
        meta: BookUserMeta? = null
    ): String {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        return buildString {
            appendLine("# ${book.title}")
            appendLine()
            appendLine("- **Author:** ${book.author.ifBlank { "Unknown" }}")
            appendLine("- **Exported:** $dateStr")
            if (meta != null) {
                val statusLabel = BookReadingStatus.fromName(meta.status)?.label ?: meta.status
                appendLine("- **Status:** $statusLabel")
                if (meta.rating > 0) appendLine("- **Rating:** ${"★".repeat(meta.rating)}${"☆".repeat(5 - meta.rating)} (${meta.rating}/5)")
            }
            if (book.tags.isNotBlank()) {
                appendLine("- **Tags:** ${book.tags}")
            }
            if (meta != null && meta.note.isNotBlank()) {
                appendLine()
                appendLine("## Notes")
                appendLine(meta.note.trim())
            }
            appendLine()
            appendLine("## Highlights (${highlights.size})")
            appendLine()
            if (highlights.isEmpty()) {
                appendLine("_No highlights saved for this book yet._")
            } else {
                highlights.forEach { hl ->
                    val kind = if (hl.isBookmark) "Bookmark" else "Highlight"
                    appendLine("- **Ch. ${hl.chapterIndex + 1} ($kind):**")
                    appendLine("> ${hl.selectedText.trim().replace("\n", "\n> ")}")
                    if (hl.note.isNotBlank()) {
                        appendLine()
                        appendLine("  - *Note:* ${hl.note.trim()}")
                    }
                    appendLine()
                }
            }
        }.trimEnd()
    }
}

/**
 * Writes edited title, author, and description directly back into an `.epub` archive's OPF
 * package file while preserving the uncompressed `mimetype` entry as first ZIP member.
 */
object EpubMetadataWriter {
    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    fun updateMetadata(
        epubFile: File,
        newTitle: String,
        newAuthor: String,
        newDescription: String = ""
    ): Result<String> = runCatching {
        if (!epubFile.exists() || !epubFile.isFile) {
            return Result.failure(IllegalArgumentException("EPUB file not found on disk."))
        }
        val entries = linkedMapOf<String, ByteArray>()
        var opfPath: String? = null

        ZipFile(epubFile).use { zip ->
            val enumEntries = zip.entries()
            while (enumEntries.hasMoreElements()) {
                val entry = enumEntries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name.replace('\\', '/').trimStart('/')
                if (name.equals("mimetype", ignoreCase = true) || name.isBlank()) continue
                if (name.endsWith(".opf", ignoreCase = true) && opfPath == null) opfPath = name
                entries[name] = zip.getInputStream(entry).use { it.readBytes() }
            }
        }

        val targetOpf = opfPath ?: return Result.failure(IllegalStateException("No .opf manifest found in EPUB."))
        var opfXml = entries[targetOpf]?.toString(Charsets.UTF_8)
            ?: return Result.failure(IllegalStateException("Could not read OPF XML."))

        val safeTitle = escapeXml(newTitle.trim().ifBlank { "Untitled" })
        val safeAuthor = escapeXml(newAuthor.trim().ifBlank { "Unknown" })
        val safeDesc = escapeXml(newDescription.trim())

        val titleRegex = Regex("""<dc:title[^>]*>[\s\S]*?</dc:title>""", RegexOption.IGNORE_CASE)
        opfXml = if (titleRegex.containsMatchIn(opfXml)) {
            titleRegex.replaceFirst(opfXml, "<dc:title>$safeTitle</dc:title>")
        } else {
            opfXml.replaceFirst("</metadata>", "  <dc:title>$safeTitle</dc:title>\n  </metadata>")
        }

        val creatorRegex = Regex("""<dc:creator[^>]*>[\s\S]*?</dc:creator>""", RegexOption.IGNORE_CASE)
        opfXml = if (creatorRegex.containsMatchIn(opfXml)) {
            creatorRegex.replaceFirst(opfXml, "<dc:creator>$safeAuthor</dc:creator>")
        } else {
            opfXml.replaceFirst("</metadata>", "  <dc:creator>$safeAuthor</dc:creator>\n  </metadata>")
        }

        if (safeDesc.isNotBlank()) {
            val descRegex = Regex("""<dc:description[^>]*>[\s\S]*?</dc:description>""", RegexOption.IGNORE_CASE)
            opfXml = if (descRegex.containsMatchIn(opfXml)) {
                descRegex.replaceFirst(opfXml, "<dc:description>$safeDesc</dc:description>")
            } else {
                opfXml.replaceFirst("</metadata>", "  <dc:description>$safeDesc</dc:description>\n  </metadata>")
            }
        }

        entries[targetOpf] = opfXml.toByteArray(Charsets.UTF_8)

        val tempOut = File(epubFile.parentFile ?: epubFile.absoluteFile.parentFile, "${epubFile.name}.meta.tmp")
        ZipOutputStream(FileOutputStream(tempOut)).use { zos ->
            val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
            val crc = CRC32().apply { update(mimeBytes) }
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimeBytes.size.toLong()
                compressedSize = mimeBytes.size.toLong()
                this.crc = crc.value
            }
            zos.putNextEntry(mimeEntry)
            zos.write(mimeBytes)
            zos.closeEntry()
            for ((name, data) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(data)
                zos.closeEntry()
            }
        }
        if (epubFile.delete() && tempOut.renameTo(epubFile)) {
            AppErrorDiagnostics.log("EpubMeta", "Updated OPF in ${epubFile.name}")
            "Updated OPF metadata in ${epubFile.name}"
        } else {
            FileInputStream(tempOut).use { inp -> FileOutputStream(epubFile).use { out -> inp.copyTo(out) } }
            tempOut.delete()
            AppErrorDiagnostics.log("EpubMeta", "Updated OPF (copy) in ${epubFile.name}")
            "Updated OPF metadata in ${epubFile.name}"
        }
    }
}

data class CacheBreakdown(
    val tempCacheBytes: Long,
    val coverCacheBytes: Long,
    val repairedBytes: Long,
    val totalBytes: Long
)

object StorageCacheManager {
    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var sum = 0L
        dir.walkTopDown().forEach { f -> if (f.isFile) sum += f.length() }
        return sum
    }

    fun inspect(context: Context): CacheBreakdown {
        val coverDir = File(context.cacheDir, "image_cache")
        val repairedDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "RepairedEPUBs")
        val allCache = dirSize(context.cacheDir)
        val coverBytes = dirSize(coverDir)
        val tempBytes = (allCache - coverBytes).coerceAtLeast(0L)
        val repairedBytes = dirSize(repairedDir)
        return CacheBreakdown(
            tempCacheBytes = tempBytes,
            coverCacheBytes = coverBytes,
            repairedBytes = repairedBytes,
            totalBytes = tempBytes + coverBytes + repairedBytes
        )
    }

    fun clearTempCache(context: Context): Long {
        val coverDir = File(context.cacheDir, "image_cache")
        var freed = 0L
        context.cacheDir.listFiles()?.forEach { child ->
            if (child.absolutePath != coverDir.absolutePath) {
                freed += dirSize(child)
                child.deleteRecursively()
            }
        }
        AppErrorDiagnostics.log("Cache", "Cleared temp cache (${formatBytes(freed)})")
        return freed
    }

    fun clearCoverCache(context: Context): Long {
        val coverDir = File(context.cacheDir, "image_cache")
        val freed = dirSize(coverDir)
        coverDir.deleteRecursively()
        AppErrorDiagnostics.log("Cache", "Cleared cover cache (${formatBytes(freed)})")
        return freed
    }

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024f * 1024f * 1024f))
    }
}

