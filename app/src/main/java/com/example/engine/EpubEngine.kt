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
    private val PUNCT_ONLY_REGEX = Regex("""^[\*\-=_~•·\s]+$""")
    private val NON_CONTENT_TAG_REGEX = Regex(
        """<(script|style|noscript|iframe)\b(?![^>]*/>)[^>]*>[\s\S]*?</\1>""",
        RegexOption.IGNORE_CASE
    )
    private val HIDDEN_SPAN_REGEX = Regex(
        """<span\b[^>]*style\s*=\s*["'][^"']*(?:display\s*:\s*none|visibility\s*:\s*hidden|(?:^|;|\s)font-size\s*:\s*0(?:\.0+)?\s*(?:px|pt|em|rem|%)?\s*(?:;|$)|(?:^|;|\s)opacity\s*:\s*0(?:\.0+)?\s*(?:;|$))[^"']*["'][^>]*>[^<]*</span>""",
        RegexOption.IGNORE_CASE
    )
    private val HTML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
    private val BARE_AMP_REGEX = Regex("""&(?!(?:amp|lt|gt|quot|apos|nbsp|#\d+|#x[0-9a-fA-F]+);)""")
    private val BODY_EXTRACT_REGEX = Regex("""<body\b[^>]*>([\s\S]*?)</body>""", RegexOption.IGNORE_CASE)
    private val BLOCK_TAG_REGEX = Regex("""</?(?:p|div|br|h[1-6]|li|tr|blockquote|section|article)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")
    private val HORIZONTAL_WS_REGEX = Regex("""[ \t]+""")
    private val PARA_SPLIT_REGEX = Regex("""\n{2,}""")
    private val SINGLE_NL_REGEX = Regex("""\n+""")
    private val CHAPTER_SPLIT_REGEX = Regex(
        """(?m)^(?=(?:Chapter|CHAPTER|Prologue|Epilogue|Part|Volume)\s+[\dIVXLCDM]+.*$)"""
    )

    private fun countWords(text: String): Int {
        var count = 0
        var inWord = false
        for (i in 0 until text.length) {
            if (text[i].isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                count++
            }
        }
        return count
    }

    fun isClutterParagraph(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (PUNCT_ONLY_REGEX.matches(trimmed)) return true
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
        val nonContentHits = NON_CONTENT_TAG_REGEX.findAll(s).count()
        if (nonContentHits > 0) {
            issues += nonContentHits
            s = s.replace(NON_CONTENT_TAG_REGEX, "")
        }
        // Strip truly hidden anti-scraping spans without matching e.g. font-size:0.9em or opacity:0.8
        val hiddenHits = HIDDEN_SPAN_REGEX.findAll(s).count()
        if (hiddenHits > 0) {
            issues += hiddenHits
            s = s.replace(HIDDEN_SPAN_REGEX, "")
        }
        // Strip HTML comments / watermarks
        s = s.replace(HTML_COMMENT_REGEX, "")
        // Repair bare ampersands
        val repairedAmp = s.replace(BARE_AMP_REGEX, "&amp;")
        if (repairedAmp != s) {
            issues++
            s = repairedAmp
        }
        return s to issues
    }

    private fun stripHtmlTagsFallback(html: String): String =
        html.replace(TAG_STRIP_REGEX, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")

    fun htmlToCleanParagraphs(rawHtml: String): Pair<String, Int> {
        val bodyOnly = BODY_EXTRACT_REGEX.find(rawHtml)?.groupValues?.get(1) ?: rawHtml
        val (sanitized, issues) = sanitizeHtml(bodyOnly)
        val blockNormalized = sanitized.replace(BLOCK_TAG_REGEX, "\n\n")
        val decoded = runCatching {
            Html.fromHtml(blockNormalized, Html.FROM_HTML_MODE_LEGACY).toString()
        }.getOrNull().orEmpty().let { fromAndroid ->
            if (fromAndroid.isBlank() && blockNormalized.contains('<')) {
                stripHtmlTagsFallback(blockNormalized)
            } else {
                fromAndroid
            }
        }
        val plain = decoded
            .replace('\u00A0', ' ')
            .replace(HORIZONTAL_WS_REGEX, " ")
        val rawParagraphs = plain
            .split(PARA_SPLIT_REGEX)
            .map { it.trim().replace(SINGLE_NL_REGEX, " ") }
            .filter { it.isNotBlank() }
        val filtered = rawParagraphs.filter { !isClutterParagraph(it) }
        val finalParagraphs = if (filtered.isNotEmpty()) filtered else rawParagraphs
        return finalParagraphs.joinToString("\n\n") to issues
    }

    fun convertPlainTextToChapters(raw: String, fallbackTitle: String): List<ChapterEntity> {
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n").trim()
        val chunks = normalized.split(CHAPTER_SPLIT_REGEX).map { it.trim() }.filter { it.isNotBlank() }
        if (chunks.size <= 1) {
            val cleaned = normalized.split(PARA_SPLIT_REGEX).map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n\n")
            return listOf(
                ChapterEntity(
                    bookId = 0L,
                    chapterIndex = 0,
                    title = fallbackTitle.ifBlank { "Chapter 1" },
                    content = cleaned,
                    wordCount = countWords(cleaned)
                )
            )
        }
        return chunks.mapIndexed { idx, chunk ->
            val lines = chunk.lines()
            val title = lines.firstOrNull()?.trim()?.take(90) ?: "Chapter ${idx + 1}"
            val body = lines.drop(1).joinToString("\n").trim()
                .ifBlank { chunk }
            val paragraphs = body.split(PARA_SPLIT_REGEX).map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n\n")
            ChapterEntity(
                bookId = 0L,
                chapterIndex = idx,
                title = title,
                content = paragraphs,
                wordCount = countWords(paragraphs),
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
                val mimeType = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
                val isEpub = lower.endsWith(".epub") || mimeType.contains("epub", ignoreCase = true)
                if (isEpub && uri.scheme.equals("file", ignoreCase = true)) {
                    val filePath = uri.path
                    if (!filePath.isNullOrBlank()) {
                        val file = File(filePath)
                        if (file.exists() && file.canRead()) {
                            return@runCatching parseEpubFile(context, file, baseTitle)
                        }
                    }
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    when {
                        isEpub -> parseEpubStream(context, stream, baseTitle)
                        lower.endsWith(".html") || lower.endsWith(".htm") || lower.endsWith(".xhtml") || lower.endsWith(".xht") -> {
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
    private val MAX_EPUB_TEXT_BYTES = 64 * 1024 * 1024
    private val MAX_EPUB_IMAGE_BYTES = 24 * 1024 * 1024
    private val MAX_EPUB_ENTRIES = 6000

    private val XML_ENCODING_REGEX = Regex("""encoding\s*=\s*["']([A-Za-z0-9._-]+)["']""", RegexOption.IGNORE_CASE)
    private val CONTAINER_ROOTFILE_REGEX = Regex("""<(?:\w+:)?rootfile\b[^>]*\bfull-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OPF_ITEM_REGEX = Regex("""<(?:\w+:)?item\b([^>]+)/?>""", RegexOption.IGNORE_CASE)
    private val OPF_ITEMREF_REGEX = Regex("""<(?:\w+:)?itemref\b[^>]*\bidref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_ID_REGEX = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_HREF_REGEX = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ATTR_MEDIA_REGEX = Regex("""\bmedia-type\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val OPF_SUBJECT_REGEX = Regex("""<(?:dc:)?subject[^>]*>([\s\S]*?)</(?:dc:)?subject>""", RegexOption.IGNORE_CASE)
    private val IMG_TAG_REGEX = Regex("""<(?:img|image)\b[^>]+(?:src|href)\s*=\s*["']([^"']+)["'][^>]*/?>""", RegexOption.IGNORE_CASE)
    private val HEADING_EXTRACT_REGEX = Regex("""<h[1-3]\b[^>]*>([\s\S]*?)</h[1-3]>""", RegexOption.IGNORE_CASE)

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
        decodeTextBytes(readBoundedBytes(input, maxBytes))

    private fun decodeTextBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        val probe = String(bytes, 0, minOf(bytes.size, 512), Charsets.ISO_8859_1)
        val enc = XML_ENCODING_REGEX.find(probe)?.groupValues?.get(1)
        val charset = if (!enc.isNullOrBlank()) {
            runCatching { java.nio.charset.Charset.forName(enc) }.getOrElse { Charsets.UTF_8 }
        } else {
            Charsets.UTF_8
        }
        return String(bytes, charset).trimStart('\uFEFF')
    }

    private fun isImageEntry(low: String): Boolean =
        low.endsWith(".jpg") || low.endsWith(".jpeg") || low.endsWith(".png") || low.endsWith(".webp") || low.endsWith(".gif")

    private fun isTextOrMetaEntry(low: String): Boolean {
        val lastSeg = low.substringAfterLast('/')
        return low.endsWith(".opf") ||
            low.endsWith(".ncx") ||
            low.endsWith(".xhtml") ||
            low.endsWith(".html") ||
            low.endsWith(".htm") ||
            low.endsWith(".xht") ||
            low.endsWith(".html5") ||
            low.endsWith(".xml") ||
            (lastSeg.isNotEmpty() && lastSeg != "mimetype" && !lastSeg.contains('.'))
    }

    private fun normalizeZipEntryName(rawName: String): String {
        var s = rawName.replace('\\', '/').trimStart('/')
        while (s.startsWith("./")) s = s.substring(2)
        return s
    }

    private fun normalizeZipPath(baseDir: String, rawHref: String): String {
        val unescaped = rawHref.replace("&amp;", "&").trim()
        val noFrag = unescaped.substringBefore('#').substringBefore('?').trim()
        val decoded = runCatching {
            java.net.URLDecoder.decode(noFrag.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(noFrag)
        val combined = if (baseDir.isBlank() || decoded.startsWith("/")) {
            decoded.trimStart('/')
        } else {
            "$baseDir/$decoded"
        }
        val parts = ArrayDeque<String>()
        for (seg in combined.replace('\\', '/').split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isNotEmpty()) parts.removeLast()
                else -> parts.addLast(seg)
            }
        }
        return parts.joinToString("/")
    }

    internal fun parseEpubFile(context: Context, file: File, fallbackTitle: String): ParsedImportResult {
        val entries = linkedMapOf<String, ByteArray>()
        var totalTextBytes = 0
        var totalImageBytes = 0
        java.util.zip.ZipFile(file).use { zip ->
            val enumEntries = zip.entries()
            var count = 0
            while (enumEntries.hasMoreElements() && count < MAX_EPUB_ENTRIES) {
                val entry = enumEntries.nextElement()
                count++
                if (entry.isDirectory) continue
                val normalized = normalizeZipEntryName(entry.name)
                if (normalized.isBlank() || normalized.contains("../")) continue
                val low = normalized.lowercase()
                when {
                    isTextOrMetaEntry(low) -> {
                        val remaining = (MAX_EPUB_TEXT_BYTES - totalTextBytes).coerceAtLeast(0)
                        val cap = minOf(MAX_EPUB_ENTRY_BYTES, remaining)
                        if (cap > 0) {
                            val bytes = zip.getInputStream(entry).use { readBoundedBytes(it, cap) }
                            totalTextBytes += bytes.size
                            entries[normalized] = bytes
                        }
                    }
                    isImageEntry(low) -> {
                        val remaining = (MAX_EPUB_IMAGE_BYTES - totalImageBytes).coerceAtLeast(0)
                        val cap = minOf(8 * 1024 * 1024, remaining)
                        if (cap > 0) {
                            val bytes = zip.getInputStream(entry).use { readBoundedBytes(it, cap) }
                            totalImageBytes += bytes.size
                            entries[normalized] = bytes
                        }
                    }
                }
            }
        }
        return parseEpubEntries(context, entries, fallbackTitle)
    }

    internal fun parseEpubStream(context: Context, input: InputStream, fallbackTitle: String): ParsedImportResult {
        val entries = linkedMapOf<String, ByteArray>()
        var totalTextBytes = 0
        var totalImageBytes = 0
        var entryCount = 0
        ZipInputStream(java.io.BufferedInputStream(input, 32 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null && entryCount < MAX_EPUB_ENTRIES) {
                entryCount++
                val normalized = normalizeZipEntryName(entry.name)
                if (!entry.isDirectory && normalized.isNotBlank() && !normalized.contains("../")) {
                    val low = normalized.lowercase()
                    when {
                        isTextOrMetaEntry(low) -> {
                            val remaining = (MAX_EPUB_TEXT_BYTES - totalTextBytes).coerceAtLeast(0)
                            val cap = minOf(MAX_EPUB_ENTRY_BYTES, remaining)
                            if (cap > 0) {
                                val bytes = readBoundedBytes(zis, cap)
                                totalTextBytes += bytes.size
                                entries[normalized] = bytes
                            }
                        }
                        isImageEntry(low) -> {
                            val remaining = (MAX_EPUB_IMAGE_BYTES - totalImageBytes).coerceAtLeast(0)
                            val cap = minOf(8 * 1024 * 1024, remaining)
                            if (cap > 0) {
                                val bytes = readBoundedBytes(zis, cap)
                                totalImageBytes += bytes.size
                                entries[normalized] = bytes
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return parseEpubEntries(context, entries, fallbackTitle)
    }

    private fun parseEpubEntries(
        context: Context,
        entries: Map<String, ByteArray>,
        fallbackTitle: String,
    ): ParsedImportResult {
        val entriesLower = HashMap<String, Pair<String, ByteArray>>(entries.size * 2)
        entries.forEach { (k, v) -> entriesLower[k.lowercase()] = k to v }

        fun findEntry(path: String): Pair<String, ByteArray>? {
            entries[path]?.let { return path to it }
            return entriesLower[path.lowercase()]
        }

        // Locate OPF via META-INF/container.xml first, then fallback to first .opf
        val containerText = findEntry("META-INF/container.xml")?.second?.let(::decodeTextBytes).orEmpty()
        val containerOpfPath = CONTAINER_ROOTFILE_REGEX.find(containerText)?.groupValues?.get(1)?.let {
            normalizeZipPath("", it)
        }
        val opfEntry = containerOpfPath?.let { findEntry(it) }
            ?: entries.entries.firstOrNull { it.key.endsWith(".opf", ignoreCase = true) }?.toPair()
        val opfText = opfEntry?.second?.let(::decodeTextBytes).orEmpty()
        val opfDir = opfEntry?.first?.substringBeforeLast('/', "").orEmpty()

        fun tagValue(name: String): String? =
            Regex("""<(?:dc:)?$name[^>]*>([\s\S]*?)</(?:dc:)?$name>""", RegexOption.IGNORE_CASE)
                .find(opfText)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() }

        val title = tagValue("title") ?: fallbackTitle
        val author = tagValue("creator") ?: "Unknown Author"
        val description = tagValue("description").orEmpty()
        val subjectTags = linkedMapOf<String, String>()
        OPF_SUBJECT_REGEX.findAll(opfText).forEach { m ->
            val raw = Html.fromHtml(m.groupValues[1], Html.FROM_HTML_MODE_LEGACY).toString().trim()
            Ao3AutoTagger.splitMetadataValues(raw).forEach { clean ->
                val k = clean.lowercase()
                if (!subjectTags.containsKey(k)) subjectTags[k] = clean
            }
        }
        val sourceUrl = Regex("""<meta\s+name=["']lumina:sourceUrl["']\s+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(opfText)?.groupValues?.get(1).orEmpty()

        data class ManifestItem(val href: String, val mediaType: String)
        val manifest = mutableMapOf<String, ManifestItem>()
        OPF_ITEM_REGEX.findAll(opfText).forEach { m ->
            val attrs = m.groupValues[1]
            val id = ATTR_ID_REGEX.find(attrs)?.groupValues?.get(1)
            val href = ATTR_HREF_REGEX.find(attrs)?.groupValues?.get(1)
            val media = ATTR_MEDIA_REGEX.find(attrs)?.groupValues?.get(1).orEmpty()
            if (id != null && href != null) manifest[id] = ManifestItem(href, media)
        }

        val spineHrefs = OPF_ITEMREF_REGEX.findAll(opfText)
            .mapNotNull { manifest[it.groupValues[1]]?.href }
            .toList()

        // Extract all embedded images so chapters display illustrations inline
        val imgDir = File(context.filesDir, "epub_images/${UUID.randomUUID()}").apply { mkdirs() }
        val extractedImages = mutableMapOf<String, String>()
        entries.entries.forEach { (k, bytes) ->
            val low = k.lowercase()
            if (isImageEntry(low)) {
                val safeName = k.substringAfterLast('/').replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val outFile = File(imgDir, safeName)
                runCatching {
                    outFile.writeBytes(bytes)
                    extractedImages[k] = outFile.absolutePath
                    extractedImages[low] = outFile.absolutePath
                    extractedImages[k.substringAfterLast('/')] = outFile.absolutePath
                }
            }
        }

        fun resolveHrefCandidate(rawHref: String): Pair<String, ByteArray>? {
            val resolved = normalizeZipPath(opfDir, rawHref)
            findEntry(resolved)?.let { return it }
            val rawNoFrag = normalizeZipPath("", rawHref)
            findEntry(rawNoFrag)?.let { return it }
            val base = resolved.substringAfterLast('/')
            if (base.isNotBlank()) {
                val byBase = entries.entries.firstOrNull {
                    it.key.substringAfterLast('/').equals(base, ignoreCase = true)
                }
                if (byBase != null) return byBase.key to byBase.value
            }
            return null
        }

        val spineCandidates = spineHrefs.mapNotNull { resolveHrefCandidate(it) }
        val fallbackHtmlCandidates by lazy {
            entries.entries
                .filter { (k, _) ->
                    val low = k.lowercase()
                    (low.endsWith(".xhtml") || low.endsWith(".html") || low.endsWith(".htm") || low.endsWith(".xht") || low.endsWith(".html5")) &&
                        !low.startsWith("meta-inf/")
                }
                .sortedBy { it.key }
                .map { it.key to it.value }
        }
        val manifestHtmlCandidates by lazy {
            manifest.values
                .filter { item ->
                    val mt = item.mediaType.lowercase()
                    val h = item.href.lowercase()
                    mt.contains("html") || h.endsWith(".xhtml") || h.endsWith(".html") || h.endsWith(".htm") || h.endsWith(".xht") || h.endsWith(".html5")
                }
                .mapNotNull { resolveHrefCandidate(it.href) }
                .distinctBy { it.first }
        }

        val xhtmlCandidates = when {
            spineCandidates.isNotEmpty() -> spineCandidates
            manifestHtmlCandidates.isNotEmpty() -> manifestHtmlCandidates
            else -> fallbackHtmlCandidates
        }

        var totalRepairs = 0
        val seenTitles = mutableSetOf<String>()

        fun extractChaptersFrom(candidates: List<Pair<String, ByteArray>>, minChars: Int): MutableList<ChapterEntity> {
            val out = mutableListOf<ChapterEntity>()
            candidates.forEach { (entryPath, bytes) ->
                val rawHtml = decodeTextBytes(bytes)
                val entryDir = entryPath.substringBeforeLast('/', "")
                val htmlWithMarkers = IMG_TAG_REGEX.replace(rawHtml) { m ->
                    val src = m.groupValues[1]
                    val resolved = normalizeZipPath(entryDir, src)
                    val baseName = resolved.substringAfterLast('/')
                    val localPath = extractedImages[resolved]
                        ?: extractedImages[resolved.lowercase()]
                        ?: extractedImages[baseName]
                    if (localPath != null) "\n\n[[LUMINA_IMG:$localPath]]\n\n" else ""
                }
                val (cleanText, repairs) = htmlToCleanParagraphs(htmlWithMarkers)
                totalRepairs += repairs
                if (cleanText.length < minChars && !cleanText.contains("[[LUMINA_IMG:")) return@forEach
                val heading = HEADING_EXTRACT_REGEX
                    .find(rawHtml)?.groupValues?.get(1)
                    ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf { it.isNotBlank() && it.length < 95 }
                    ?: "Chapter ${out.size + 1}"
                val isDup = !seenTitles.add(heading.lowercase())
                out.add(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = out.size,
                        title = heading,
                        content = cleanText,
                        wordCount = cleanText.split(HORIZONTAL_WS_REGEX).count { it.isNotBlank() && !it.startsWith("[[LUMINA_IMG:") },
                        isBroken = cleanText.length < 40 && !cleanText.contains("[[LUMINA_IMG:"),
                        isDuplicate = isDup
                    )
                )
            }
            return out
        }

        var chapters = extractChaptersFrom(xhtmlCandidates, minChars = 10)
        // If spine/manifest pointed only to cover/nav/short entries, fall back across all HTML/XHTML files in ZIP
        if (chapters.isEmpty()) {
            seenTitles.clear()
            chapters = extractChaptersFrom(fallbackHtmlCandidates, minChars = 2)
        }
        // Final fallback: check XML prose entries if an archive used .xml files for chapters
        if (chapters.isEmpty()) {
            val xmlCandidates = entries.entries
                .filter { (k, _) ->
                    val low = k.lowercase()
                    low.endsWith(".xml") &&
                        !low.startsWith("meta-inf/") &&
                        !low.endsWith("toc.xml")
                }
                .sortedBy { it.key }
                .map { it.key to it.value }
            if (xmlCandidates.isNotEmpty()) {
                seenTitles.clear()
                chapters = extractChaptersFrom(xmlCandidates, minChars = 2)
            }
        }

        val hasDrm = findEntry("META-INF/encryption.xml") != null || findEntry("META-INF/rights.xml") != null
        val finalChapters = if (chapters.isEmpty()) {
            val msg = if (hasDrm) {
                "This EPUB is DRM-protected and cannot be decrypted by Lumina."
            } else {
                "No readable text found in EPUB."
            }
            listOf(ChapterEntity(bookId = 0L, chapterIndex = 0, title = title, content = msg, isBroken = true))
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
