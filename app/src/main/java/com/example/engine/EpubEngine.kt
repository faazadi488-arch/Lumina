package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Html
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedImportResult(
    val book: BookEntity,
    val chapters: List<ChapterEntity>,
    val repairedIssues: Int,
)

object EpubEngine {

    private val CLUTTER_LINE_REGEX = Regex(
        """^\s*(author'?s?\s*note|translator'?s?\s*note|t/n:|editor'?s?\s*note|tl\s*note|\*{3,}|-{3,}|={3,}|_{3,}|support\s+us\s+on\s+patreon|read\s+latest\s+chapters?\s+at|prev\s+chapter\s*\|?\s*next\s+chapter).*$""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )

    fun isClutterParagraph(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.matches(Regex("""^[\*\-=_~•·\s]+$"""))) return true
        return CLUTTER_LINE_REGEX.matches(trimmed)
    }

    fun computeSha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(text.take(8000).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }.take(32)
    }

    fun sanitizeHtml(rawHtml: String): Pair<String, Int> {
        var issues = 0
        var s = rawHtml
        val scriptCount = Regex("""<(script|style|noscript|iframe|aside|nav|footer)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE)
            .findAll(s).count()
        if (scriptCount > 0) {
            issues += scriptCount
            s = s.replace(Regex("""<(script|style|noscript|iframe|aside|nav|footer)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE), "")
        }
        // Strip hidden anti-scraping spans (display:none, font-size:0, opacity:0, visibility:hidden)
        val hiddenRegex = Regex(
            """<span[^>]*style\s*=\s*["'][^"']*(display\s*:\s*none|font-size\s*:\s*0|opacity\s*:\s*0|visibility\s*:\s*hidden)[^"']*["'][^>]*>[\s\S]*?</span>""",
            RegexOption.IGNORE_CASE
        )
        val hiddenHits = hiddenRegex.findAll(s).count()
        if (hiddenHits > 0) {
            issues += hiddenHits
            s = s.replace(hiddenRegex, "")
        }
        // Strip HTML comments / watermarks
        s = s.replace(Regex("""<!--[\s\S]*?-->"""), "")
        // Repair bare ampersands
        val repairedAmp = s.replace(Regex("""&(?!(?:amp|lt|gt|quot|apos|#\d+|#x[0-9a-fA-F]+);)"""), "&amp;")
        if (repairedAmp != s) {
            issues++
            s = repairedAmp
        }
        return s to issues
    }

    fun htmlToCleanParagraphs(rawHtml: String): Pair<String, Int> {
        val (sanitized, issues) = sanitizeHtml(rawHtml)
        val blockNormalized = sanitized
            .replace(Regex("""</?(p|div|br|h[1-6]|li|tr|blockquote)[^>]*>""", RegexOption.IGNORE_CASE), "\n\n")
        val plain = Html.fromHtml(blockNormalized, Html.FROM_HTML_MODE_LEGACY).toString()
            .replace('\u00A0', ' ')
            .replace(Regex("""[ \t]+"""), " ")
        val paragraphs = plain
            .split(Regex("""\n{2,}"""))
            .map { it.trim().replace(Regex("""\n+"""), " ") }
            .filter { it.isNotBlank() && !isClutterParagraph(it) }
        return paragraphs.joinToString("\n\n") to issues
    }

    fun convertPlainTextToChapters(raw: String, fallbackTitle: String): List<ChapterEntity> {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
        val chapterSplitRegex = Regex(
            """(?m)^(?=(?:Chapter|CHAPTER|Prologue|Epilogue|Part|Volume)\s+[\dIVXLCDM]+.*$)"""
        )
        val chunks = normalized.split(chapterSplitRegex).map { it.trim() }.filter { it.isNotBlank() }
        if (chunks.size <= 1) {
            val cleaned = normalized.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n\n")
            return listOf(
                ChapterEntity(
                    bookId = 0L,
                    chapterIndex = 0,
                    title = fallbackTitle.ifBlank { "Chapter 1" },
                    content = cleaned,
                    wordCount = cleaned.split(Regex("\\s+")).count { it.isNotBlank() }
                )
            )
        }
        return chunks.mapIndexed { idx, chunk ->
            val lines = chunk.lines()
            val title = lines.firstOrNull()?.trim()?.take(90) ?: "Chapter ${idx + 1}"
            val body = lines.drop(1).joinToString("\n").trim()
                .ifBlank { chunk }
            val paragraphs = body.split(Regex("""\n{2,}""")).map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n\n")
            ChapterEntity(
                bookId = 0L,
                chapterIndex = idx,
                title = title,
                content = paragraphs,
                wordCount = paragraphs.split(Regex("\\s+")).count { it.isNotBlank() },
                isBroken = paragraphs.length < 30
            )
        }
    }

    suspend fun importFromUri(context: Context, uri: Uri, displayName: String): Result<ParsedImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val lower = displayName.lowercase()
                val baseTitle = displayName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
                    .ifBlank { "Imported Book" }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    when {
                        lower.endsWith(".epub") -> parseEpubStream(context, stream, baseTitle)
                        lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") -> {
                            val raw = readBoundedText(stream, MAX_TEXT_IMPORT_BYTES)
                            val (text, issues) = htmlToCleanParagraphs(raw)
                            val titleMatch = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(raw)
                            val title = titleMatch?.groupValues?.get(1)?.trim()?.takeIf { it.isNotBlank() } ?: baseTitle
                            val chapters = convertPlainTextToChapters(text, title)
                            val hash = computeSha256(text)
                            val coverPath = generateMinimalistCover(context, title, "Imported HTML")
                            ParsedImportResult(
                                book = BookEntity(
                                    title = title,
                                    author = "Imported Document",
                                    tags = "Converted, HTML",
                                    contentHash = hash,
                                    coverPath = coverPath,
                                    totalChapters = chapters.size,
                                    wordCount = chapters.sumOf { it.wordCount }
                                ),
                                chapters = chapters,
                                repairedIssues = issues
                            )
                        }
                        lower.endsWith(".fb2") -> {
                            val raw = readBoundedText(stream, MAX_TEXT_IMPORT_BYTES)
                            val (text, issues) = htmlToCleanParagraphs(raw)
                            val chapters = convertPlainTextToChapters(text, baseTitle)
                            val coverPath = generateMinimalistCover(context, baseTitle, "FictionBook")
                            ParsedImportResult(
                                book = BookEntity(
                                    title = baseTitle,
                                    author = "Imported FB2",
                                    tags = "Converted, FB2",
                                    contentHash = computeSha256(text),
                                    coverPath = coverPath,
                                    totalChapters = chapters.size,
                                    wordCount = chapters.sumOf { it.wordCount }
                                ),
                                chapters = chapters,
                                repairedIssues = issues
                            )
                        }
                        lower.endsWith(".rtf") -> {
                            val raw = readBoundedText(stream, MAX_TEXT_IMPORT_BYTES)
                            val stripped = raw
                                .replace(Regex("""\\[a-z]+\d* ?"""), " ")
                                .replace(Regex("""[{}]"""), "")
                                .replace(Regex("""\s{2,}"""), "\n\n")
                                .trim()
                            val chapters = convertPlainTextToChapters(stripped, baseTitle)
                            val coverPath = generateMinimalistCover(context, baseTitle, "Converted RTF")
                            ParsedImportResult(
                                book = BookEntity(
                                    title = baseTitle,
                                    author = "Imported Document",
                                    tags = "Converted, RTF",
                                    contentHash = computeSha256(stripped),
                                    coverPath = coverPath,
                                    totalChapters = chapters.size,
                                    wordCount = chapters.sumOf { it.wordCount }
                                ),
                                chapters = chapters,
                                repairedIssues = 0
                            )
                        }
                        else -> {
                            // TXT / MD / any written format
                            val raw = readBoundedText(stream, MAX_TEXT_IMPORT_BYTES)
                            val cleaned = raw
                                .replace(Regex("""^#{1,6}\s+""", RegexOption.MULTILINE), "")
                                .replace("**", "")
                                .replace("__", "")
                            val chapters = convertPlainTextToChapters(cleaned, baseTitle)
                            val coverPath = generateMinimalistCover(context, baseTitle, if (lower.endsWith(".md")) "Markdown" else "Text File")
                            ParsedImportResult(
                                book = BookEntity(
                                    title = baseTitle,
                                    author = "Imported Document",
                                    tags = if (lower.endsWith(".md")) "Converted, Markdown" else "Converted, TXT",
                                    contentHash = computeSha256(cleaned),
                                    coverPath = coverPath,
                                    totalChapters = chapters.size,
                                    wordCount = chapters.sumOf { it.wordCount }
                                ),
                                chapters = chapters,
                                repairedIssues = 0
                            )
                        }
                    }
                } ?: error("Unable to open selected file")
            }
        }

    private val MAX_TEXT_IMPORT_BYTES = 24 * 1024 * 1024
    private val MAX_EPUB_ENTRY_BYTES = 16 * 1024 * 1024
    private val MAX_EPUB_TOTAL_BYTES = 96 * 1024 * 1024
    private val MAX_EPUB_ENTRIES = 2500

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream(minOf(maxBytes, 16 * 1024))
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buffer, 0, minOf(buffer.size, maxBytes - total))
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return out.toByteArray()
    }

    private fun readBoundedText(input: InputStream, maxBytes: Int): String =
        readBoundedBytes(input, maxBytes).toString(Charsets.UTF_8)

    private fun shouldKeepEpubEntry(entryName: String): Boolean {
        val low = entryName.lowercase()
        return low.endsWith(".opf") ||
            low.endsWith(".ncx") ||
            low.endsWith(".xhtml") ||
            low.endsWith(".html") ||
            low.endsWith(".htm") ||
            low.endsWith(".xml") ||
            low.endsWith(".jpg") ||
            low.endsWith(".jpeg") ||
            low.endsWith(".png") ||
            low.endsWith(".webp") ||
            low.endsWith(".gif")
    }

    internal fun parseEpubStream(context: Context, input: InputStream, fallbackTitle: String): ParsedImportResult {
        val entries = mutableMapOf<String, ByteArray>()
        var totalBytesRead = 0
        var entryCount = 0
        ZipInputStream(java.io.BufferedInputStream(input, 32 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && entryCount < MAX_EPUB_ENTRIES && totalBytesRead < MAX_EPUB_TOTAL_BYTES) {
                entryCount++
                val normalized = entry.name.replace('\\', '/').trimStart('/')
                if (!entry.isDirectory && !normalized.contains("../") && shouldKeepEpubEntry(normalized)) {
                    val remaining = (MAX_EPUB_TOTAL_BYTES - totalBytesRead).coerceAtLeast(0)
                    val cap = minOf(MAX_EPUB_ENTRY_BYTES, remaining)
                    if (cap > 0) {
                        val bytes = readBoundedBytes(zis, cap)
                        totalBytesRead += bytes.size
                        entries[normalized] = bytes
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val opfEntry = entries.entries.firstOrNull { it.key.endsWith(".opf", ignoreCase = true) }
        val opfText = opfEntry?.value?.toString(Charsets.UTF_8).orEmpty()
        val opfDir = opfEntry?.key?.substringBeforeLast('/', "").orEmpty()

        fun tagValue(name: String): String? =
            Regex("""<(?:dc:)?$name[^>]*>([\s\S]*?)</(?:dc:)?$name>""", RegexOption.IGNORE_CASE)
                .find(opfText)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() }

        val title = tagValue("title") ?: fallbackTitle
        val author = tagValue("creator") ?: "Unknown Author"
        val description = tagValue("description").orEmpty()
        val subjectTags = linkedMapOf<String, String>()
        Regex("""<(?:dc:)?subject[^>]*>([\s\S]*?)</(?:dc:)?subject>""", RegexOption.IGNORE_CASE)
            .findAll(opfText)
            .forEach { m ->
                val raw = Html.fromHtml(m.groupValues[1], Html.FROM_HTML_MODE_LEGACY).toString().trim()
                Ao3AutoTagger.splitMetadataValues(raw).forEach { clean ->
                    val k = clean.lowercase()
                    if (!subjectTags.containsKey(k)) subjectTags[k] = clean
                }
            }
        val sourceUrl = Regex("""<meta\s+name="lumina:sourceUrl"\s+content="([^"]+)"""")
            .find(opfText)?.groupValues?.get(1).orEmpty()

        val manifest = mutableMapOf<String, String>()
        Regex("""<item\b([^>]+)/?>""", RegexOption.IGNORE_CASE).findAll(opfText).forEach { m ->
            val attrs = m.groupValues[1]
            val id = Regex("""id="([^"]+)"""").find(attrs)?.groupValues?.get(1)
            val href = Regex("""href="([^"]+)"""").find(attrs)?.groupValues?.get(1)
            if (id != null && href != null) manifest[id] = href
        }

        val spineHrefs = Regex("""<itemref\b[^>]*idref="([^"]+)"[^>]*>""", RegexOption.IGNORE_CASE)
            .findAll(opfText)
            .mapNotNull { manifest[it.groupValues[1]] }
            .toList()

        // Extract all embedded images so chapters display illustrations inline
        val imgDir = File(context.filesDir, "epub_images/${UUID.randomUUID()}").apply { mkdirs() }
        val extractedImages = mutableMapOf<String, String>()
        entries.entries.forEach { (k, bytes) ->
            val low = k.lowercase()
            if (low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp") || low.endsWith(".gif")) {
                val safeName = k.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(imgDir, safeName)
                runCatching {
                    outFile.writeBytes(bytes)
                    extractedImages[k] = outFile.absolutePath
                    extractedImages[k.substringAfterLast('/')] = outFile.absolutePath
                }
            }
        }

        val xhtmlCandidates = if (spineHrefs.isNotEmpty()) {
            spineHrefs.mapNotNull { href ->
                val full = if (opfDir.isBlank()) href else "$opfDir/$href"
                (entries[full] ?: entries[href])?.let { full to it }
            }
        } else {
            entries.entries
                .filter { it.key.endsWith(".xhtml", true) || it.key.endsWith(".html", true) || it.key.endsWith(".htm", true) }
                .sortedBy { it.key }
                .map { it.key to it.value }
        }

        var totalRepairs = 0
        val chapters = mutableListOf<ChapterEntity>()
        val seenTitles = mutableSetOf<String>()
        val imgTagRegex = Regex("""<(?:img|image)[^>]+(?:src|href)=["']([^"']+)["'][^>]*/?>""", RegexOption.IGNORE_CASE)
        xhtmlCandidates.forEach { (entryPath, bytes) ->
            val rawHtml = bytes.toString(Charsets.UTF_8)
            val entryDir = entryPath.substringBeforeLast('/', "")
            val htmlWithMarkers = imgTagRegex.replace(rawHtml) { m ->
                val src = m.groupValues[1].substringAfter('#').substringBefore('?')
                val resolved = if (entryDir.isBlank()) src else "$entryDir/$src"
                val baseName = src.substringAfterLast('/')
                val localPath = extractedImages[resolved] ?: extractedImages[src] ?: extractedImages[baseName]
                if (localPath != null) "\n\n[[LUMINA_IMG:$localPath]]\n\n" else ""
            }
            val (cleanText, repairs) = htmlToCleanParagraphs(htmlWithMarkers)
            totalRepairs += repairs
            if (cleanText.length < 10 && !cleanText.contains("[[LUMINA_IMG:")) return@forEach
            val heading = Regex("""<h[1-3][^>]*>([\s\S]*?)</h[1-3]>""", RegexOption.IGNORE_CASE)
                .find(rawHtml)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() && it.length < 95 }
                ?: "Chapter ${chapters.size + 1}"
            val isDup = !seenTitles.add(heading.lowercase())
            chapters.add(
                ChapterEntity(
                    bookId = 0L,
                    chapterIndex = chapters.size,
                    title = heading,
                    content = cleanText,
                    wordCount = cleanText.split(Regex("\\s+")).count { it.isNotBlank() && !it.startsWith("[[LUMINA_IMG:") },
                    isBroken = cleanText.length < 40 && !cleanText.contains("[[LUMINA_IMG:"),
                    isDuplicate = isDup
                )
            )
        }

        val finalChapters = if (chapters.isEmpty()) {
            listOf(ChapterEntity(bookId = 0L, chapterIndex = 0, title = title, content = "No readable text found in EPUB.", isBroken = true))
        } else chapters

        // Extract cover image if present
        val coverPath = extractedImages.entries.firstOrNull { (k, _) ->
            k.contains("cover", ignoreCase = true)
        }?.value ?: generateMinimalistCover(context, title, author)

        val hash = computeSha256(title + "|" + author + "|" + finalChapters.firstOrNull()?.content.orEmpty())
        return ParsedImportResult(
            book = BookEntity(
                title = title,
                author = author,
                description = description,
                tags = buildList {
                    addAll(subjectTags.values.take(Ao3AutoTagger.MAX_ALL_TAGS - 2))
                    if (none { it.equals("EPUB", ignoreCase = true) }) add("EPUB")
                    if (totalRepairs > 0 && none { it.equals("Auto-Repaired", ignoreCase = true) }) add("Auto-Repaired")
                }.joinToString(", "),
                sourceUrl = sourceUrl,
                lastDownloadedChapter = finalChapters.size,
                totalChapters = finalChapters.size,
                coverPath = coverPath,
                wordCount = finalChapters.sumOf { it.wordCount },
                contentHash = hash,
                fileSizeBytes = entries.values.sumOf { it.size.toLong() }
            ),
            chapters = finalChapters,
            repairedIssues = totalRepairs
        )
    }

    /**
     * Generates a real minimalist typographic book cover PNG for books missing artwork.
     */
    fun generateMinimalistCover(context: Context, title: String, author: String): String {
        val width = 600
        val height = 840
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val palettePairs = listOf(
            Color.parseColor("#131926") to Color.parseColor("#243047"),
            Color.parseColor("#23191A") to Color.parseColor("#3E2823"),
            Color.parseColor("#12211D") to Color.parseColor("#1E3B33"),
            Color.parseColor("#1E1A2A") to Color.parseColor("#332949"),
        )
        val pair = palettePairs[kotlin.math.abs(title.hashCode()) % palettePairs.size]
        val bgPaint = Paint().apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), pair.first, pair.second, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle brass editorial border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#66F5B041")
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRect(44f, 44f, width - 44f, height - 44f, borderPaint)

        // Top ornament line
        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F5B041")
            strokeWidth = 4f
        }
        canvas.drawLine(80f, 150f, 180f, 150f, accentPaint)

        // Title wrapped cleanly
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EDE6D8")
            textSize = 52f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        }
        val words = title.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val candidate = if (current.isEmpty()) w else "$current $w"
            if (titlePaint.measureText(candidate) > width - 160f && current.isNotEmpty()) {
                lines.add(current)
                current = w
            } else {
                current = candidate
            }
        }
        if (current.isNotEmpty()) lines.add(current)

        var y = 240f
        lines.take(5).forEach { line ->
            canvas.drawText(line, 80f, y, titlePaint)
            y += 66f
        }

        val authorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B5BCCF")
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText(author.take(36).uppercase(), 80f, height - 110f, authorPaint)

        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val file = File(dir, "gen_${UUID.randomUUID()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        bitmap.recycle()
        return file.absolutePath
    }

    /**
     * Compiles a real standards-compliant EPUB 3.0 zip archive to disk.
     */
    suspend fun writeEpubFile(
        context: Context,
        book: BookEntity,
        chapters: List<ChapterEntity>,
        outputFile: File? = null,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.filesDir, "epubs").apply { mkdirs() }
            val safeName = book.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifBlank { "book" }
            val target = outputFile ?: File(dir, "${safeName}_${System.currentTimeMillis()}.epub")
            val uuid = UUID.randomUUID().toString()

            fun esc(s: String): String = s
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")

            ZipOutputStream(FileOutputStream(target)).use { zos ->
                // 1. Stored uncompressed mimetype (EPUB spec requirement!)
                val mimeBytes = "application/epub+zip".toByteArray(Charsets.US_ASCII)
                val mimeEntry = ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimeBytes.size.toLong()
                    compressedSize = mimeBytes.size.toLong()
                    crc = CRC32().apply { update(mimeBytes) }.value
                }
                zos.putNextEntry(mimeEntry)
                zos.write(mimeBytes)
                zos.closeEntry()

                // 2. container.xml
                zos.putNextEntry(ZipEntry("META-INF/container.xml"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>""".toByteArray(Charsets.UTF_8)
                )
                zos.closeEntry()

                // 3. Cover image (embed if exists)
                val coverFile = book.coverPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
                val hasCover = coverFile != null
                if (coverFile != null) {
                    zos.putNextEntry(ZipEntry("OEBPS/cover.png"))
                    zos.write(coverFile.readBytes())
                    zos.closeEntry()
                }

                // 4. Chapters XHTML
                val manifestItems = StringBuilder()
                val spineItems = StringBuilder()
                val navItems = StringBuilder()
                if (hasCover) {
                    manifestItems.append("""    <item id="cover-image" href="cover.png" media-type="image/png" properties="cover-image"/>""" + "\n")
                }

                chapters.forEachIndexed { idx, ch ->
                    val fileName = "chap_${idx + 1}.xhtml"
                    val id = "chap_${idx + 1}"
                    manifestItems.append("""    <item id="$id" href="$fileName" media-type="application/xhtml+xml"/>""" + "\n")
                    spineItems.append("""    <itemref idref="$id"/>""" + "\n")
                    navItems.append("""      <li><a href="$fileName">${esc(ch.title)}</a></li>""" + "\n")

                    val bodyHtml = ch.content.split(Regex("""\n{2,}"""))
                        .filter { it.isNotBlank() }
                        .joinToString("\n") { p -> "  <p>${esc(p.trim())}</p>" }
                    zos.putNextEntry(ZipEntry("OEBPS/$fileName"))
                    zos.write(
                        """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml">
<head><title>${esc(ch.title)}</title></head>
<body>
  <h1>${esc(ch.title)}</h1>
$bodyHtml
</body>
</html>""".toByteArray(Charsets.UTF_8)
                    )
                    zos.closeEntry()
                }

                // 5. nav.xhtml
                zos.putNextEntry(ZipEntry("OEBPS/nav.xhtml"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
<head><title>Table of Contents</title></head>
<body>
  <nav epub:type="toc">
    <h1>Contents</h1>
    <ol>
$navItems    </ol>
  </nav>
</body>
</html>""".toByteArray(Charsets.UTF_8)
                )
                zos.closeEntry()

                // 6. content.opf
                val sourceMeta = if (book.sourceUrl.isNotBlank()) {
                    """    <meta name="lumina:sourceUrl" content="${esc(book.sourceUrl)}"/>"""
                } else ""
                zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zos.write(
                    """<?xml version="1.0" encoding="UTF-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="uid">urn:uuid:$uuid</dc:identifier>
    <dc:title>${esc(book.title)}</dc:title>
    <dc:creator>${esc(book.author)}</dc:creator>
    <dc:description>${esc(book.description)}</dc:description>
    <dc:language>en</dc:language>
$sourceMeta
  </metadata>
  <manifest>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
$manifestItems  </manifest>
  <spine>
$spineItems  </spine>
</package>""".toByteArray(Charsets.UTF_8)
                )
                zos.closeEntry()
            }
            target
        }
    }
}
