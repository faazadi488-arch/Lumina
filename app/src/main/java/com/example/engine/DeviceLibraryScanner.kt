package com.example.engine

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.Html
import androidx.core.content.ContextCompat
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.LuminaRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class EpubAnalysisResult(
    val title: String,
    val author: String,
    val description: String,
    val insideTags: List<String>,
    val fandomTags: List<String>,
    val wordCount: Int,
    val chapterCount: Int,
)

/**
 * Scans device storage for all .epub and .pdf files, indexes them into the Library with real
 * file sizes & word counts, and analyzes each EPUB in the background to assign tags based on:
 *   1. Tags embedded inside the EPUB (OPF dc:subject + AO3/FFN header metadata tags)
 *   2. The fandom(s) the work belongs to
 */
object DeviceLibraryScanner {

    fun hasStoragePermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 100.0 -> "${mb.toInt()} MB"
            mb >= 1.0 -> String.format("%.1f MB", mb)
            kb >= 1.0 -> "${kb.toInt()} KB"
            else -> "$bytes B"
        }
    }

    fun formatWordCount(words: Int): String = when {
        words >= 1_000_000 -> String.format("%.1fM w", words / 1_000_000.0)
        words >= 1000 -> String.format("%.1fk w", words / 1000.0).replace(".0k", "k")
        words > 0 -> "$words w"
        else -> "—"
    }

    // Curated fandom keyword/alias dictionary for reliable offline fandom detection
    private val fandomSignatures: List<Pair<String, List<String>>> = listOf(
        "Harry Potter" to listOf("harry potter", "hogwarts", "dumbledore", "voldemort", "hermione granger", "draco malfoy", "slytherin", "gryffindor", "marauders", "severus snape", "azkaban"),
        "Naruto" to listOf("naruto", "konoha", "konohagakure", "sharingan", "uchiha", "uzumaki", "hokage", "akatsuki", "kyuubi", "kurama", "kakashi", "sasuke"),
        "Worm" to listOf("worm - wildbow", "parahumans", "taylor hebert", "brockton bay", "skitter", "endbringer", "protectorate", "undersiders", "earth bet", "shard"),
        "Percy Jackson" to listOf("percy jackson", "camp half-blood", "olympians", "annabeth chase", "poseidon", "demigod", "camp jupiter", "nico di angelo", "heroes of olympus"),
        "My Hero Academia" to listOf("my hero academia", "boku no hero", "izuku midoriya", "deku", "bakugou", "bakugo", "all might", "u.a. high", "quirk", "shoto todoroki"),
        "One Piece" to listOf("one piece", "monkey d. luffy", "straw hat", "grand line", "devil fruit", "roronoa zoro", "marineford", "haki", "yonko"),
        "Bleach" to listOf("bleach", "ichigo kurosaki", "soul society", "zanpakuto", "shinigami", "espada", "aizen", "seireitei", "bankai", "gotei 13"),
        "Jujutsu Kaisen" to listOf("jujutsu kaisen", "satoru gojo", "yuji itadori", "sukuna", "megumi fushiguro", "cursed energy", "domain expansion"),
        "Attack on Titan" to listOf("attack on titan", "shingeki no kyojin", "eren yeager", "levi ackerman", "survey corps", "mikasa", "paradis", "titans"),
        "Demon Slayer" to listOf("demon slayer", "kimetsu no yaiba", "tanjiro", "nezuko", "hashira", "muzan", "nichirin"),
        "Dragon Ball" to listOf("dragon ball", "goku", "vegeta", "saiyan", "super saiyan", "kamehameha", "frieza", "namek"),
        "Hunter x Hunter" to listOf("hunter x hunter", "gon freecss", "killua", "nen", "phantom troupe", "hisoka", "kurapika"),
        "Fullmetal Alchemist" to listOf("fullmetal alchemist", "edward elric", "amestris", "philosopher's stone", "roy mustang", "homunculus"),
        "Fate" to listOf("fate/stay night", "fate/grand order", "fate/zero", "chaldea", "holy grail war", "shirou emiya", "rin tohsaka", "artoria", "noble phantasm"),
        "Re:Zero" to listOf("re:zero", "subaru natsuki", "emilia", "lugnica", "return by death", "rem"),
        "Overlord" to listOf("overlord", "ainz ooal gown", "nazarick", "momonga", "albedo", "demiurge"),
        "Star Wars" to listOf("star wars", "jedi", "sith", "lightsaber", "darth vader", "luke skywalker", "obi-wan", "mandalorian", "clone wars", "coruscant", "tatooine"),
        "Marvel" to listOf("marvel", "avengers", "tony stark", "iron man", "peter parker", "spider-man", "x-men", "wolverine", "thor", "loki", "hydra", "s.h.i.e.l.d."),
        "DC" to listOf("dc universe", "batman", "bruce wayne", "gotham", "superman", "clark kent", "justice league", "nightwing", "jason todd", "red hood", "wonder woman"),
        "Lord of the Rings" to listOf("lord of the rings", "middle-earth", "tolkien", "frodo", "aragorn", "gandalf", "mordor", "hobbit", "silmarillion", "rivendell"),
        "A Song of Ice and Fire" to listOf("game of thrones", "asoiaf", "song of ice and fire", "westeros", "winterfell", "jon snow", "daenerys", "targaryen", "stark", "lannister"),
        "Witcher" to listOf("the witcher", "geralt of rivia", "kaer morhen", "ciri", "yennefer", "nilfgaard", "temeria"),
        "Pokemon" to listOf("pokemon", "pokémon", "ash ketchum", "pikachu", "kanto", "johto", "hoenn", "sinnoh", "pokeball", "pokémon trainer"),
        "RWBY" to listOf("rwby", "ruby rose", "weiss schnee", "beacon academy", "remnant", "semblance", "grimm", "jaune arc"),
        "Elden Ring" to listOf("elden ring", "tarnished", "lands between", "melina", "ranni", "malenia", "erdtree"),
        "Skyrim" to listOf("skyrim", "elder scrolls", "dragonborn", "dovahkiin", "whiterun", "tamriel", "daedric"),
        "Fallout" to listOf("fallout", "wasteland", "vault-tec", "pip-boy", "new vegas", "brotherhood of steel"),
        "Mass Effect" to listOf("mass effect", "commander shepard", "normandy", "citadel", "reapers", "turian", "asari", "krogan"),
        "Cyberpunk" to listOf("cyberpunk 2077", "edgerunners", "night city", "arasaka", "netrunner", "sandevistan"),
        "Genshin Impact" to listOf("genshin impact", "teyvat", "mondstadt", "liyue", "inazuma", "fontaine", "archon"),
        "Honkai" to listOf("honkai", "star rail", "astral express", "stellaron"),
        "Twilight" to listOf("twilight", "bella swan", "edward cullen", "forks", "volturi", "jacob black"),
        "Sherlock" to listOf("sherlock holmes", "baker street", "john watson", "moriarty"),
        "Supernatural" to listOf("supernatural", "sam winchester", "dean winchester", "castiel", "impala"),
        "Doctor Who" to listOf("doctor who", "tardis", "gallifrey", "time lord", "dalek"),
        "Lord of the Mysteries" to listOf("lord of the mysteries", "klein moretti", "beyonder", "tarot club", "the fool", "backlund", "tingen"),
        "Reverend Insanity" to listOf("reverend insanity", "fang yuan", "gu master", "spring autumn cicada", "gu world"),
        "Shadow Slave" to listOf("shadow slave", "sunless", "nephis", "nightmare spell", "forgotten shore"),
        "Solo Leveling" to listOf("solo leveling", "sung jinwoo", "jin-woo", "shadow monarch", "s-rank hunter"),
        "Cradle" to listOf("cradle", "wei shi lindon", "yerin", "eithan", "sacred valley", "madra"),
        "Wandering Inn" to listOf("wandering inn", "erin solstice", "liscor", "ryoka"),
        "Omniscient Reader" to listOf("omniscient reader", "kim dokja", "yoo joonghyuk", "star stream", "dokja"),
        "Classroom of the Elite" to listOf("classroom of the elite", "ayanokouji", "ayanokoji", "horikita"),
        "Mushoku Tensei" to listOf("mushoku tensei", "rudeus greyrat", "eris", "roxy"),
        "Sword Art Online" to listOf("sword art online", "kirito", "asuna", "aincrad"),
        "Teen Wolf" to listOf("teen wolf", "stiles stilinski", "beacon hills", "scott mccall", "derek hale"),
        "Buffy" to listOf("buffy the vampire slayer", "sunnydale", "scooby gang", "angelus"),
        "Stranger Things" to listOf("stranger things", "hawkins", "upside down", "demogorgon"),
    )

    private fun detectFandoms(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val lower = text.lowercase()
        val hits = mutableListOf<String>()
        for ((fandom, keywords) in fandomSignatures) {
            if (keywords.any { kw ->
                    if (kw.length <= 4) {
                        Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(lower)
                    } else {
                        lower.contains(kw)
                    }
                }
            ) {
                hits.add(fandom)
                if (hits.size >= 3) break
            }
        }
        return hits
    }

    /**
     * Deeply inspects an EPUB file on disk to extract:
     *  - Embedded OPF metadata tags (<dc:subject>)
     *  - AO3/FFN-style frontmatter tags (Fandom:, Additional Tags:, Characters:, Relationship:, Rating:)
     *  - Auto-detected Fandom tags from title/subjects/description/opening text
     *  - Real total word count & chapter count
     */
    fun analyzeEpubFile(file: File): EpubAnalysisResult? = runCatching {
        ZipFile(file).use { zip ->
            var title = file.nameWithoutExtension.replace('_', ' ').trim()
            var author = "Unknown Author"
            var description = ""
            val insideTags = linkedSetOf<String>()
            val fandomHints = StringBuilder()

            // 1. Parse OPF metadata
            val opfEntry = zip.entries().asSequence().firstOrNull {
                !it.isDirectory && it.name.endsWith(".opf", ignoreCase = true)
            }
            if (opfEntry != null) {
                val opf = zip.getInputStream(opfEntry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                Regex("""<dc:title[^>]*>([\s\S]*?)</dc:title>""", RegexOption.IGNORE_CASE)
                    .find(opf)?.groupValues?.get(1)
                    ?.let { cleanXmlText(it) }
                    ?.takeIf { it.isNotBlank() }
                    ?.let { title = it }
                Regex("""<dc:creator[^>]*>([\s\S]*?)</dc:creator>""", RegexOption.IGNORE_CASE)
                    .find(opf)?.groupValues?.get(1)
                    ?.let { cleanXmlText(it) }
                    ?.takeIf { it.isNotBlank() }
                    ?.let { author = it }
                Regex("""<dc:description[^>]*>([\s\S]*?)</dc:description>""", RegexOption.IGNORE_CASE)
                    .find(opf)?.groupValues?.get(1)
                    ?.let { cleanXmlText(it) }
                    ?.let { description = it.take(600) }

                // All <dc:subject> tags embedded inside the EPUB
                Regex("""<dc:subject[^>]*>([\s\S]*?)</dc:subject>""", RegexOption.IGNORE_CASE)
                    .findAll(opf)
                    .forEach { m ->
                        val rawSub = cleanXmlText(m.groupValues[1])
                        rawSub.split(Regex("""[,;|/]+""")).forEach { piece ->
                            val clean = piece.trim()
                            if (clean.length in 2..36 && !clean.equals("unknown", true)) {
                                insideTags.add(clean)
                                fandomHints.append(' ').append(clean)
                            }
                        }
                    }
            }

            // 2. Scan XHTML/HTML chapters for word count + AO3/FFN header tags
            val contentEntries = zip.entries().asSequence()
                .filter {
                    !it.isDirectory && (
                        it.name.endsWith(".xhtml", ignoreCase = true) ||
                            it.name.endsWith(".html", ignoreCase = true) ||
                            it.name.endsWith(".htm", ignoreCase = true)
                        )
                }
                .filterNot { n ->
                    val l = n.name.lowercase()
                    l.contains("nav.xhtml") || l.contains("toc.xhtml")
                }
                .sortedBy { it.name }
                .toList()

            var totalWords = 0
            val frontSample = StringBuilder()
            contentEntries.forEachIndexed { idx, entry ->
                val raw = runCatching {
                    zip.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrDefault("")
                if (raw.isBlank()) return@forEachIndexed
                val plain = raw
                    .replace(Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE), " ")
                    .replace(Regex("""<[^>]+>"""), " ")
                    .replace(Regex("""\s+"""), " ")
                    .trim()
                totalWords += plain.split(' ').count { it.isNotBlank() }

                if (idx < 3) {
                    val slice = plain.take(5000)
                    frontSample.append(' ').append(slice)
                    // Extract AO3 / FanFictionDownloader / Calibre style labels inside first pages
                    extractInlineMetaTags(slice, insideTags, fandomHints)
                }
            }

            val combinedForFandom = "$title $description $fandomHints ${frontSample.take(4500)}"
            val detectedFandoms = detectFandoms(combinedForFandom)

            EpubAnalysisResult(
                title = title,
                author = author,
                description = description,
                insideTags = insideTags.take(12),
                fandomTags = detectedFandoms,
                wordCount = totalWords,
                chapterCount = contentEntries.size.coerceAtLeast(1)
            )
        }
    }.getOrNull()

    private fun extractInlineMetaTags(
        text: String,
        insideTags: MutableSet<String>,
        fandomHints: StringBuilder,
    ) {
        val labelRegex = Regex(
            """\b(Fandoms?|Additional Tags?|Freeform Tags?|Genres?|Category|Rating|Tags)\s*:\s*([^\n]{2,180})""",
            RegexOption.IGNORE_CASE
        )
        labelRegex.findAll(text).forEach { m ->
            val label = m.groupValues[1].lowercase()
            val rawVal = m.groupValues[2].trim()
            if (label.startsWith("fandom")) {
                fandomHints.append(' ').append(rawVal)
            }
            rawVal.split(Regex("""[,;|]+""")).take(5).forEach { part ->
                val cleaned = part.trim().trim('.', ':', '-')
                if (cleaned.length in 2..32 && !cleaned.contains("http", true)) {
                    insideTags.add(cleaned)
                }
            }
        }
    }

    private fun cleanXmlText(raw: String): String =
        Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("""\s+"""), " ").trim()

    private fun collectDeviceBookFiles(root: File): List<File> {
        val found = mutableListOf<File>()
        val skipDirs = setOf("data", "obb", ".thumbnails", ".trash", "cache", "code_cache")
        fun walk(dir: File, depth: Int) {
            if (depth > 8 || found.size >= 600) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.name.startsWith('.')) continue
                if (child.isDirectory) {
                    if (child.name.lowercase() in skipDirs && dir.name.equals("Android", ignoreCase = true)) continue
                    if (child.name.lowercase() in setOf(".thumbnails", "cache")) continue
                    walk(child, depth + 1)
                } else {
                    val ext = child.extension.lowercase()
                    if ((ext == "epub" || ext == "pdf") && child.length() > 1024L) {
                        found.add(child)
                    }
                }
            }
        }
        walk(root, 0)
        return found
    }

    /**
     * Blazing-fast scan scoped strictly to user-selected SAF folders (no All Files Access required).
     * Extracts embedded tags, detected fandoms, file size, and word count for every EPUB & PDF.
     */
    suspend fun scanCustomFolders(
        context: Context,
        folderUriStrings: List<String>,
        repository: LuminaRepository,
        existingBooks: List<BookEntity>,
        onProgress: (String) -> Unit,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (folderUriStrings.isEmpty()) return@withContext 0 to 0
        val resolver = context.contentResolver
        val existingByHash = existingBooks.filter { it.contentHash.isNotBlank() }.associateBy { it.contentHash }
        val existingByPath = existingBooks.filter { it.filePath.isNotBlank() }.associateBy { it.filePath }
        var added = 0
        var updated = 0

        data class FoundDoc(val uri: Uri, val name: String, val size: Long, val lastMod: Long)
        val foundDocs = mutableListOf<FoundDoc>()

        fun walkTree(treeUri: Uri, parentDocId: String, depth: Int) {
            if (depth > 6 || foundDocs.size >= 600) return
            val childrenUri = runCatching {
                DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            }.getOrNull() ?: return
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            )
            runCatching {
                resolver.query(childrenUri, projection, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val docId = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2).orEmpty()
                        val size = if (c.isNull(3)) 0L else c.getLong(3)
                        val mod = if (c.isNull(4)) System.currentTimeMillis() else c.getLong(4)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (!name.startsWith('.')) walkTree(treeUri, docId, depth + 1)
                        } else {
                            val lower = name.lowercase()
                            if (lower.endsWith(".epub") || lower.endsWith(".pdf")) {
                                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                                foundDocs.add(FoundDoc(docUri, name, size, mod))
                            }
                        }
                    }
                }
            }
        }

        onProgress("Scanning ${folderUriStrings.size} selected folder(s)…")
        folderUriStrings.forEach { raw ->
            val treeUri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@forEach
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return@forEach
            walkTree(treeUri, rootDocId, 0)
        }

        foundDocs.forEachIndexed { idx, doc ->
            onProgress("Folder scan ${idx + 1}/${foundDocs.size}: ${doc.name.substringBeforeLast('.').take(26)}")
            val uriStr = doc.uri.toString()
            if (existingByPath.containsKey(uriStr)) return@forEachIndexed
            val quickHash = EpubEngine.computeSha256("${doc.name}|${doc.size}")
            if (existingByHash.containsKey(quickHash)) return@forEachIndexed
            val lower = doc.name.lowercase()
            if (lower.endsWith(".epub")) {
                val tmp = File(context.cacheDir, "scan_${System.currentTimeMillis()}_$idx.epub")
                try {
                    resolver.openInputStream(doc.uri)?.use { inp ->
                        tmp.outputStream().use { out -> inp.copyTo(out) }
                    }
                    if (!tmp.exists() || tmp.length() < 512L) return@forEachIndexed
                    val analysis = analyzeEpubFile(tmp)
                    val parsedRes = runCatching {
                        tmp.inputStream().use { inp -> EpubEngine.parseEpubStream(context, inp, doc.name) }
                    }.getOrNull()
                    val baseTitle = analysis?.title?.takeIf { it.isNotBlank() }
                        ?: parsedRes?.book?.title
                        ?: doc.name.substringBeforeLast('.').replace('_', ' ')
                    val baseAuthor = analysis?.author?.takeIf { it.isNotBlank() && it != "Unknown Author" }
                        ?: parsedRes?.book?.author
                        ?: "Unknown Author"
                    val mergedTags = buildTagString("", analysis?.insideTags.orEmpty(), analysis?.fandomTags.orEmpty(), "EPUB")
                    val chapters = parsedRes?.chapters.orEmpty().ifEmpty {
                        listOf(ChapterEntity(bookId = 0L, chapterIndex = 0, title = baseTitle, content = analysis?.description.orEmpty(), wordCount = analysis?.wordCount ?: 0))
                    }
                    val finalWords = analysis?.wordCount?.takeIf { it > 0 } ?: chapters.sumOf { it.wordCount }
                    val coverPath = parsedRes?.book?.coverPath?.takeIf { it.isNotBlank() }
                        ?: EpubEngine.generateMinimalistCover(context, baseTitle, baseAuthor)
                    val isScrapedFolder = uriStr.contains("Lumina", ignoreCase = true)
                    repository.saveBookWithChapters(
                        BookEntity(
                            title = baseTitle,
                            author = baseAuthor,
                            description = analysis?.description.orEmpty(),
                            tags = mergedTags,
                            collectionName = if (isScrapedFolder) "Web Novels" else "Watched Folders",
                            sourceUrl = if (isScrapedFolder) "local://scraped" else "",
                            totalChapters = chapters.size,
                            filePath = uriStr,
                            coverPath = coverPath,
                            wordCount = finalWords,
                            fileSizeBytes = doc.size.takeIf { it > 0L } ?: tmp.length(),
                            contentHash = quickHash,
                            addedAt = doc.lastMod
                        ),
                        chapters,
                        skipIfDuplicateHash = true
                    )
                    added++
                } finally {
                    tmp.delete()
                }
            } else if (lower.endsWith(".pdf")) {
                val cleanTitle = doc.name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
                val fandoms = detectFandoms(cleanTitle)
                val pdfTags = (listOf("PDF") + fandoms).distinct().joinToString(", ")
                val approxWords = ((doc.size / 1024L) * 45L).toInt().coerceIn(500, 1_500_000)
                val cover = EpubEngine.generateMinimalistCover(context, cleanTitle, "PDF Document")
                repository.saveBookWithChapters(
                    BookEntity(
                        title = cleanTitle,
                        author = "PDF Document",
                        description = "PDF indexed from selected folder (${formatFileSize(doc.size)})",
                        tags = pdfTags,
                        collectionName = "PDFs",
                        totalChapters = 1,
                        filePath = uriStr,
                        coverPath = cover,
                        wordCount = approxWords,
                        fileSizeBytes = doc.size,
                        contentHash = quickHash,
                        addedAt = doc.lastMod
                    ),
                    listOf(
                        ChapterEntity(
                            bookId = 0L,
                            chapterIndex = 0,
                            title = "PDF Document",
                            content = "File: ${doc.name}\n\nSize: ${formatFileSize(doc.size)}\n\nEstimated length: ${formatWordCount(approxWords)}",
                            wordCount = approxWords
                        )
                    ),
                    skipIfDuplicateHash = true
                )
                added++
            }
        }
        added to updated
    }

    /**
     * Scans all device storage for .epub and .pdf files, imports any new files into Room,
     * and checks every EPUB in the background to assign tags from:
     *   1) Embedded tags inside the EPUB
     *   2) Detected fandom(s)
     */
    suspend fun scanDeviceStorage(
        context: Context,
        repository: LuminaRepository,
        existingBooks: List<BookEntity>,
        onProgress: (String) -> Unit,
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (!hasStoragePermission(context)) {
            return@withContext 0 to 0
        }
        onProgress("Scanning storage for EPUB & PDF files…")
        val root = Environment.getExternalStorageDirectory()
        val files = collectDeviceBookFiles(root)
        val existingByPath = existingBooks
            .filter { it.filePath.isNotBlank() }
            .associateBy { it.filePath }
        val existingByHash = existingBooks
            .filter { it.contentHash.isNotBlank() }
            .associateBy { it.contentHash }

        var newlyAdded = 0
        var updatedTags = 0

        files.forEachIndexed { idx, file ->
            val ext = file.extension.lowercase()
            val fileSize = file.length()
            onProgress("Checking ${idx + 1}/${files.size}: ${file.nameWithoutExtension.take(28)}")

            val existing = existingByPath[file.absolutePath]
            if (existing != null) {
                // Re-analyze existing EPUBs if missing tags, fandoms, fileSizeBytes, or wordCount
                if (ext == "epub" && (existing.fileSizeBytes <= 0L || existing.wordCount <= 0 || existing.tags.isBlank() || existing.tags == "EPUB")) {
                    val analysis = analyzeEpubFile(file)
                    if (analysis != null) {
                        val mergedTags = buildTagString(existing.tags, analysis.insideTags, analysis.fandomTags, "EPUB")
                        repository.updateBook(
                            existing.copy(
                                tags = mergedTags,
                                fileSizeBytes = fileSize,
                                wordCount = if (analysis.wordCount > 0) analysis.wordCount else existing.wordCount,
                                totalChapters = if (existing.totalChapters <= 0) analysis.chapterCount else existing.totalChapters
                            )
                        )
                        updatedTags++
                    }
                } else if (existing.fileSizeBytes <= 0L) {
                    repository.updateBook(existing.copy(fileSizeBytes = fileSize))
                }
                return@forEachIndexed
            }

            if (ext == "epub") {
                val quickHash = EpubEngine.computeSha256("${file.name}|$fileSize")
                if (existingByHash.containsKey(quickHash)) return@forEachIndexed

                val analysis = analyzeEpubFile(file)
                val parsedRes = runCatching {
                    file.inputStream().use { inp -> EpubEngine.parseEpubStream(context, inp, file.name) }
                }.getOrNull()

                val baseTitle = analysis?.title?.takeIf { it.isNotBlank() }
                    ?: parsedRes?.book?.title
                    ?: file.nameWithoutExtension.replace('_', ' ')
                val baseAuthor = analysis?.author?.takeIf { it.isNotBlank() && it != "Unknown Author" }
                    ?: parsedRes?.book?.author
                    ?: "Unknown Author"
                val mergedTags = buildTagString(
                    existing = "",
                    insideTags = analysis?.insideTags.orEmpty(),
                    fandomTags = analysis?.fandomTags.orEmpty(),
                    formatTag = "EPUB"
                )
                val chapters = parsedRes?.chapters.orEmpty().ifEmpty {
                    listOf(
                        ChapterEntity(
                            bookId = 0L,
                            chapterIndex = 0,
                            title = baseTitle,
                            content = analysis?.description?.ifBlank { "Indexed from device storage: ${file.absolutePath}" }.orEmpty(),
                            wordCount = analysis?.wordCount ?: 0
                        )
                    )
                }
                val finalWords = analysis?.wordCount?.takeIf { it > 0 } ?: chapters.sumOf { it.wordCount }
                val coverPath = parsedRes?.book?.coverPath?.takeIf { it.isNotBlank() }
                    ?: EpubEngine.generateMinimalistCover(context, baseTitle, baseAuthor)

                val book = BookEntity(
                    title = baseTitle,
                    author = baseAuthor,
                    description = analysis?.description.orEmpty(),
                    tags = mergedTags,
                    collectionName = if (file.absolutePath.contains("/Lumina/", ignoreCase = true)) "Web Novels" else "Device Storage",
                    sourceUrl = if (file.absolutePath.contains("/Lumina/", ignoreCase = true)) "local://scraped" else "",
                    totalChapters = chapters.size,
                    filePath = file.absolutePath,
                    coverPath = coverPath,
                    wordCount = finalWords,
                    fileSizeBytes = fileSize,
                    contentHash = quickHash,
                    addedAt = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                )
                repository.saveBookWithChapters(book, chapters, skipIfDuplicateHash = true)
                newlyAdded++
            } else if (ext == "pdf") {
                val quickHash = EpubEngine.computeSha256("${file.name}|$fileSize")
                if (existingByHash.containsKey(quickHash)) return@forEachIndexed
                val cleanTitle = file.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
                val fandoms = detectFandoms(cleanTitle)
                val pdfTags = (listOf("PDF") + fandoms).distinct().joinToString(", ")
                val approxWords = ((fileSize / 1024L) * 45L).toInt().coerceIn(500, 1_500_000)
                val cover = EpubEngine.generateMinimalistCover(context, cleanTitle, "PDF Document")
                val book = BookEntity(
                    title = cleanTitle,
                    author = "PDF Document",
                    description = "PDF stored at ${file.absolutePath} (${formatFileSize(fileSize)})",
                    tags = pdfTags,
                    collectionName = "PDFs",
                    totalChapters = 1,
                    filePath = file.absolutePath,
                    coverPath = cover,
                    wordCount = approxWords,
                    fileSizeBytes = fileSize,
                    contentHash = quickHash,
                    addedAt = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                )
                val infoChapter = listOf(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = 0,
                        title = "PDF Document",
                        content = "File: ${file.name}\n\nSize: ${formatFileSize(fileSize)}\n\nLocation: ${file.absolutePath}\n\nEstimated length: ${formatWordCount(approxWords)}\n\nThis PDF is indexed from your device storage. Use your PDF viewer from Book Options to inspect formatted pages.",
                        wordCount = approxWords
                    )
                )
                repository.saveBookWithChapters(book, infoChapter, skipIfDuplicateHash = true)
                newlyAdded++
            }
        }

        // Also analyze any already-imported EPUBs in the Library that didn't come from the root scan
        existingBooks
            .filter { it.filePath.endsWith(".epub", ignoreCase = true) && (it.tags.isBlank() || it.tags == "EPUB" || it.fileSizeBytes <= 0L) }
            .forEach { b ->
                val f = File(b.filePath)
                if (f.exists() && f.canRead()) {
                    val analysis = analyzeEpubFile(f) ?: return@forEach
                    val mergedTags = buildTagString(b.tags, analysis.insideTags, analysis.fandomTags, "EPUB")
                    repository.updateBook(
                        b.copy(
                            tags = mergedTags,
                            fileSizeBytes = f.length(),
                            wordCount = if (analysis.wordCount > 0) analysis.wordCount else b.wordCount
                        )
                    )
                    updatedTags++
                }
            }

        newlyAdded to updatedTags
    }

    private fun buildTagString(
        existing: String,
        insideTags: List<String>,
        fandomTags: List<String>,
        formatTag: String,
    ): String {
        val merged = linkedSetOf<String>()
        existing.split(",").map { it.trim() }.filter { it.isNotBlank() }.forEach { merged.add(it) }
        fandomTags.forEach { merged.add(it) }
        insideTags.forEach { merged.add(it) }
        merged.add(formatTag)
        return merged.take(14).joinToString(", ")
    }
}
