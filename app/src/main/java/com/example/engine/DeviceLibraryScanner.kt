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
     * Ultra-fast zero-copy scan scoped to user-selected SAF folders.
     * Indexes only file references (title, size, original URI) so importing takes milliseconds.
     * Chapters load lazily when opened, and tags are analyzed silently in the background later.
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

        data class FoundDoc(val uri: Uri, val name: String, val size: Long, val lastMod: Long)
        val foundDocs = mutableListOf<FoundDoc>()

        fun walkTree(treeUri: Uri, parentDocId: String, depth: Int) {
            if (depth > 6 || foundDocs.size >= 1000) return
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

        onProgress("Finding books in ${folderUriStrings.size} folder(s)…")
        folderUriStrings.forEach { raw ->
            val treeUri = runCatching { Uri.parse(raw) }.getOrNull() ?: return@forEach
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return@forEach
            walkTree(treeUri, rootDocId, 0)
        }

        foundDocs.forEachIndexed { idx, doc ->
            val uriStr = doc.uri.toString()
            if (existingByPath.containsKey(uriStr)) return@forEachIndexed
            val quickHash = EpubEngine.computeSha256("${doc.name}|${doc.size}")
            if (existingByHash.containsKey(quickHash)) return@forEachIndexed
            if (idx % 10 == 0) {
                onProgress("Indexing ${idx + 1}/${foundDocs.size}…")
            }
            val lower = doc.name.lowercase()
            val cleanTitle = doc.name.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
            val isEpub = lower.endsWith(".epub")
            val isScrapedFolder = uriStr.contains("Lumina", ignoreCase = true)
            val approxWords = if (!isEpub && doc.size > 0L) ((doc.size / 1024L) * 45L).toInt().coerceIn(500, 1_500_000) else 0
            val (_, isDup) = repository.insertBookReference(
                BookEntity(
                    title = cleanTitle.ifBlank { doc.name },
                    author = if (isEpub) "EPUB" else "PDF Document",
                    tags = if (isEpub) "EPUB" else "PDF",
                    collectionName = when {
                        isScrapedFolder -> "Web Novels"
                        isEpub -> "Watched Folders"
                        else -> "PDFs"
                    },
                    sourceUrl = if (isScrapedFolder) "local://scraped" else "",
                    totalChapters = 0, // Lazy-loaded on open — zero copying!
                    filePath = uriStr,
                    wordCount = approxWords,
                    fileSizeBytes = doc.size,
                    contentHash = quickHash,
                    addedAt = doc.lastMod
                ),
                skipIfDuplicateHash = true
            )
            if (!isDup) added++
        }
        added to 0
    }

    /**
     * Ultra-fast zero-copy scan of device storage for .epub and .pdf files.
     * Registers lightweight references instantly without copying files or parsing chapters upfront.
     * Background tagging analyzes each file silently afterward.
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
        onProgress("Finding EPUB & PDF files…")
        val root = Environment.getExternalStorageDirectory()
        val files = collectDeviceBookFiles(root)
        val existingByPath = existingBooks.filter { it.filePath.isNotBlank() }.associateBy { it.filePath }
        val existingByHash = existingBooks.filter { it.contentHash.isNotBlank() }.associateBy { it.contentHash }

        var newlyAdded = 0
        files.forEachIndexed { idx, file ->
            val path = file.absolutePath
            if (existingByPath.containsKey(path)) return@forEachIndexed
            val fileSize = file.length()
            val quickHash = EpubEngine.computeSha256("${file.name}|$fileSize")
            if (existingByHash.containsKey(quickHash)) return@forEachIndexed
            if (idx % 15 == 0) {
                onProgress("Indexing ${idx + 1}/${files.size}…")
            }
            val isEpub = file.extension.equals("epub", ignoreCase = true)
            val cleanTitle = file.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
            val isScrapedDir = path.contains("/Lumina/", ignoreCase = true)
            val approxWords = if (!isEpub) ((fileSize / 1024L) * 45L).toInt().coerceIn(500, 1_500_000) else 0
            val (_, isDup) = repository.insertBookReference(
                BookEntity(
                    title = cleanTitle.ifBlank { file.name },
                    author = if (isEpub) "EPUB" else "PDF Document",
                    tags = if (isEpub) "EPUB" else "PDF",
                    collectionName = when {
                        isScrapedDir -> "Web Novels"
                        isEpub -> "Device Storage"
                        else -> "PDFs"
                    },
                    sourceUrl = if (isScrapedDir) "local://scraped" else "",
                    totalChapters = 0, // Lazy-loaded on open — zero copying!
                    filePath = path,
                    wordCount = approxWords,
                    fileSizeBytes = fileSize,
                    contentHash = quickHash,
                    addedAt = file.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis()
                ),
                skipIfDuplicateHash = true
            )
            if (!isDup) newlyAdded++
        }
        newlyAdded to 0
    }

    /**
     * Zero-copy background tagger: reads metadata & opening text directly from the original
     * file path or SAF content:// URI (never copies the file to disk!), runs AO3-style tagging
     * + fandom detection + embedded OPF tags, and updates the book row silently.
     */
    suspend fun analyzeAndTagBookInBackground(
        context: Context,
        book: BookEntity,
        repository: LuminaRepository,
    ): Boolean = withContext(Dispatchers.IO) {
        val path = book.filePath
        if (path.isBlank()) {
            val chs = repository.getChaptersForBook(book.id)
            if (chs.isEmpty()) return@withContext false
            val ao3 = Ao3AutoTagger.analyzeAndTag(book, chs)
            val merged = ao3.allTags.joinToString(", ")
            if (merged.isNotBlank() && merged != book.tags) {
                repository.updateBook(book.copy(tags = merged))
                return@withContext true
            }
            return@withContext false
        }

        val isPdf = book.collectionName.equals("PDFs", true) || path.endsWith(".pdf", true) || book.tags.equals("PDF", true)
        if (isPdf) {
            val fandoms = detectFandoms(book.title)
            val nextTags = (listOf("PDF") + fandoms).distinct().joinToString(", ")
            if (nextTags != book.tags) {
                repository.updateBook(book.copy(tags = nextTags))
                return@withContext true
            }
            return@withContext false
        }

        val rawAnalysis: EpubAnalysisResult? = runCatching {
            if (path.startsWith("content://")) {
                val uri = Uri.parse(path)
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    analyzeEpubStreamZeroCopy(stream, book.title)
                }
            } else {
                val file = File(path)
                if (file.exists()) analyzeEpubFile(file) else null
            }
        }.getOrNull()
        val analysis = rawAnalysis ?: return@withContext false

        val sampleChapter = listOf(
            ChapterEntity(
                bookId = book.id,
                chapterIndex = 0,
                title = analysis.title,
                content = analysis.description,
                wordCount = analysis.wordCount
            )
        )
        val mergedInside = buildTagString(
            existing = book.tags,
            insideTags = analysis.insideTags,
            fandomTags = analysis.fandomTags,
            formatTag = "EPUB"
        )
        val candidateBook = book.copy(
            title = if (book.title.isBlank() || book.title.contains("_")) analysis.title.ifBlank { book.title } else book.title,
            author = if (book.author == "EPUB" || book.author == "Unknown Author" || book.author.isBlank()) analysis.author.ifBlank { book.author } else book.author,
            description = book.description.ifBlank { analysis.description.take(600) },
            tags = mergedInside,
            wordCount = if (analysis.wordCount > 0) analysis.wordCount else book.wordCount,
            totalChapters = if (book.totalChapters <= 0 && analysis.chapterCount > 0) analysis.chapterCount else book.totalChapters
        )
        val ao3Tags = Ao3AutoTagger.analyzeAndTag(candidateBook, sampleChapter).allTags
        val finalTags = ao3Tags.joinToString(", ").ifBlank { mergedInside }
        repository.updateBook(candidateBook.copy(tags = finalTags))
        true
    }

    private fun analyzeEpubStreamZeroCopy(input: java.io.InputStream, fallbackTitle: String): EpubAnalysisResult {
        var title = fallbackTitle
        var author = "Unknown Author"
        var description = ""
        val insideTags = linkedSetOf<String>()
        val fandomHints = StringBuilder()
        val frontSample = StringBuilder()
        var totalWords = 0
        var chapterCount = 0

        java.util.zip.ZipInputStream(java.io.BufferedInputStream(input, 32 * 1024)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.lowercase()
                if (!entry.isDirectory) {
                    when {
                        name.endsWith(".opf") -> {
                            val opf = readBoundedString(zis, 128 * 1024)
                            Regex("""<dc:title[^>]*>([\s\S]*?)</dc:title>""", RegexOption.IGNORE_CASE)
                                .find(opf)?.groupValues?.get(1)?.let { cleanXmlText(it) }
                                ?.takeIf { it.isNotBlank() }?.let { title = it }
                            Regex("""<dc:creator[^>]*>([\s\S]*?)</dc:creator>""", RegexOption.IGNORE_CASE)
                                .find(opf)?.groupValues?.get(1)?.let { cleanXmlText(it) }
                                ?.takeIf { it.isNotBlank() }?.let { author = it }
                            Regex("""<dc:description[^>]*>([\s\S]*?)</dc:description>""", RegexOption.IGNORE_CASE)
                                .find(opf)?.groupValues?.get(1)?.let { cleanXmlText(it) }
                                ?.let { description = it.take(600) }
                            Regex("""<dc:subject[^>]*>([\s\S]*?)</dc:subject>""", RegexOption.IGNORE_CASE)
                                .findAll(opf).forEach { m ->
                                    cleanXmlText(m.groupValues[1]).split(Regex("""[,;|/]+""")).forEach { piece ->
                                        val clean = piece.trim()
                                        if (clean.length in 2..36 && !clean.equals("unknown", true)) {
                                            insideTags.add(clean)
                                            fandomHints.append(' ').append(clean)
                                        }
                                    }
                                }
                        }
                        (name.endsWith(".xhtml") || name.endsWith(".html") || name.endsWith(".htm")) &&
                            !name.contains("nav.xhtml") && !name.contains("toc.xhtml") -> {
                            chapterCount++
                            val html = readBoundedString(zis, 48 * 1024)
                            val plain = html
                                .replace(Regex("""<(script|style)[^>]*>[\s\S]*?</\1>""", RegexOption.IGNORE_CASE), " ")
                                .replace(Regex("""<[^>]+>"""), " ")
                                .replace(Regex("""\s+"""), " ")
                                .trim()
                            totalWords += plain.split(' ').count { it.isNotBlank() }
                            if (chapterCount <= 3 && frontSample.length < 9000) {
                                val slice = plain.take(3200)
                                frontSample.append(' ').append(slice)
                                extractInlineMetaTags(slice, insideTags, fandomHints)
                            }
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val combinedForFandom = "$title $description $fandomHints ${frontSample.take(4500)}"
        val detectedFandoms = detectFandoms(combinedForFandom)
        return EpubAnalysisResult(
            title = title,
            author = author,
            description = (description + "\n" + frontSample.take(1500)).trim(),
            insideTags = insideTags.take(12),
            fandomTags = detectedFandoms,
            wordCount = totalWords,
            chapterCount = chapterCount.coerceAtLeast(1)
        )
    }

    private fun readBoundedString(input: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buf = ByteArray(4096)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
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
