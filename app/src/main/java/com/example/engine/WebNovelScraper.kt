package com.example.engine

import android.text.Html
import com.example.data.ChapterEntity
import com.example.data.SiteProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import java.nio.charset.Charset
import kotlin.random.Random

data class ScraperPreview(
    val title: String,
    val author: String,
    val detectedChapterCount: Int,
    val sampleExcerpt: String,
    val nextUrl: String?,
    val chapterLinks: List<Pair<String, String>>, // title to url
    val repairedIssues: Int,
    val usedMirror: Boolean = false,
    val adapterLabel: String = "",
    val adapterSummary: String = "",
)

object WebNovelScraper {

    private val client get() = SharedHttpClient.instance

    private val H1_TITLE_REGEX = Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)
    private val HTML_TITLE_REGEX = Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
    private val AUTHOR_CLASS_REGEX = Regex("""class=["'][^"']*author[^"']*["'][^>]*>([\s\S]*?)</""", RegexOption.IGNORE_CASE)
    private val SEL_ID_REGEX = Regex("""#([a-zA-Z0-9_-]+)""")
    private val SEL_CLASS_REGEX = Regex("""\.([a-zA-Z0-9_-]+)""")
    private val SEL_TAG_REGEX = Regex("""^([a-zA-Z0-9]+)(?:[.#\[:]|$)""")
    private val REL_NEXT_REGEX = Regex("""<a[^>]+rel=["']next["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val TEXT_NEXT_REGEX = Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>\s*(?:next(?:\s+chapter)?|→|»)\s*</a>""", RegexOption.IGNORE_CASE)

    private val selectorRegexCache = object : LinkedHashMap<String, Regex>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>?): Boolean = size > 64
    }

    private fun compiledSelectorRegex(sel: String): Regex {
        synchronized(selectorRegexCache) {
            selectorRegexCache[sel]?.let { return it }
        }
        val idMatch = SEL_ID_REGEX.find(sel)?.groupValues?.get(1)
        val clsMatch = SEL_CLASS_REGEX.find(sel)?.groupValues?.get(1)
        val tagMatch = SEL_TAG_REGEX.find(sel)?.groupValues?.get(1) ?: "[a-zA-Z0-9]+"
        val compiled = when {
            idMatch != null -> Regex(
                """<$tagMatch[^>]*\bid=["']$idMatch["'][^>]*>([\s\S]*?)(?=</(?:div|article|main|section|pre|blockquote)>|\z)""",
                RegexOption.IGNORE_CASE
            )
            clsMatch != null -> Regex(
                """<$tagMatch[^>]*\bclass=["'][^"']*\b$clsMatch\b[^"']*["'][^>]*>([\s\S]*?)(?=</(?:div|article|main|section|h[1-6]|p|pre|blockquote)>|\z)""",
                RegexOption.IGNORE_CASE
            )
            else -> Regex(
                """<$tagMatch[^>]*>([\s\S]*?)</$tagMatch>""",
                RegexOption.IGNORE_CASE
            )
        }
        synchronized(selectorRegexCache) {
            selectorRegexCache[sel] = compiled
        }
        return compiled
    }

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

    // Lightweight ad/tracker/popup host blocklist for the internal browser
    val adHostBlocklist = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adnxs.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "exoclick.com",
        "taboola.com",
        "outbrain.com",
        "mgid.com",
        "adsterra.com",
        "highperformanceformat.com",
        "profitabledisplaynetwork.com",
        "histats.com",
        "juicyads.com",
    )

    fun isBlockedAdUrl(url: String): Boolean {
        val lower = url.lowercase()
        return adHostBlocklist.any { host -> lower.contains(host) }
    }

    const val USERSCRIPT_UNLOCK_COPY = """
        (function(){
          document.querySelectorAll('*').forEach(function(el){
            el.style.userSelect = 'auto';
            el.style.webkitUserSelect = 'auto';
          });
          document.oncontextmenu = null;
          document.oncopy = null;
          document.onselectstart = null;
          document.querySelectorAll('.collapsed, .chapter-list-hidden, details').forEach(function(el){
            if (el.tagName === 'DETAILS') el.open = true;
            el.style.maxHeight = 'none';
            el.style.display = 'block';
          });
        })();
    """

    const val USERSCRIPT_VISUAL_PICKER = """
        (function(){
          if (window.__luminaPickerActive) return;
          window.__luminaPickerActive = true;
          function cssPath(el){
            if (!el || el.nodeType !== 1) return '';
            if (el.id) return '#' + el.id;
            var cls = (el.className && typeof el.className === 'string') ? el.className.trim().split(/\s+/).filter(Boolean).slice(0,2).join('.') : '';
            return el.tagName.toLowerCase() + (cls ? '.' + cls : '');
          }
          document.addEventListener('click', function handler(e){
            e.preventDefault();
            e.stopPropagation();
            el = e.target;
            el.style.outline = '3px solid #F5B041';
            var sel = cssPath(el);
            var txt = (el.innerText || '').trim().slice(0, 80);
            if (window.LuminaBridge && window.LuminaBridge.onElementPicked) {
              window.LuminaBridge.onElementPicked(sel, txt);
            }
            window.__luminaPickerActive = false;
            document.removeEventListener('click', handler, true);
          }, true);
        })();
    """

    private suspend fun fetchWithBackoff(
        url: String,
        cookies: String = "",
        userAgent: String = "",
        maxRetries: Int = 3,
    ): Result<String> = withContext(Dispatchers.IO) {
        var attempt = 0
        var backoffMs = 1200L
        while (attempt < maxRetries) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent.ifBlank {
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Mobile Safari/537.36"
                    })
                    .header("Accept", "text/html,application/xhtml+xml,*/*;q=0.8")
                if (cookies.isNotBlank()) {
                    reqBuilder.header("Cookie", cookies)
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 429 || resp.code == 503) {
                        attempt++
                        val retryAfterSec = resp.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 30L)
                        val waitMs = if (retryAfterSec != null) retryAfterSec * 1000L else backoffMs + Random.nextLong(250L, 750L)
                        val peekBody = if (resp.code == 503) runCatching { resp.peekBody(1024).string() }.getOrDefault("") else ""
                        if (resp.code == 503 && (peekBody.contains("cf-browser-verification", true) || peekBody.contains("cloudflare", true))) {
                            AppErrorDiagnostics.log("Scraper", "Cloudflare challenge (503) on $url")
                            return@withContext Result.failure(
                                Exception("Cloudflare/CAPTCHA challenge detected (HTTP 503). Open this link in the Browser tab, solve the check, and retry to reuse cookies.")
                            )
                        }
                        delay(waitMs)
                        backoffMs *= 2
                        return@use null
                    }
                    if (resp.code == 403) {
                        val peekBody = runCatching { resp.peekBody(2048).string() }.getOrDefault("")
                        if (peekBody.contains("cloudflare", true) || peekBody.contains("captcha", true) || peekBody.contains("attention required", true)) {
                            AppErrorDiagnostics.log("Scraper", "Anti-bot challenge (403) on $url")
                            return@withContext Result.failure(
                                Exception("Anti-bot verification required (HTTP 403). Open this site in the Browser tab to solve the challenge and share cookies.")
                            )
                        }
                        return@withContext Result.failure(Exception("HTTP 403: Access denied by site."))
                    }
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP ${resp.code}: ${resp.message}"))
                    }
                    val bytes = resp.body?.bytes() ?: return@withContext Result.failure(Exception("Empty page body"))
                    val body = decodeHtmlBytes(bytes, resp.header("Content-Type"), url)
                    return@withContext Result.success(body)
                }
            } catch (e: Exception) {
                attempt++
                if (attempt >= maxRetries) {
                    AppErrorDiagnostics.log("Scraper", "Fetch failed ($url): ${e.message}")
                    return@withContext Result.failure(e)
                }
                delay(backoffMs + Random.nextLong(200L, 600L))
                backoffMs *= 2
            }
        }
        Result.failure(Exception("Rate limited (HTTP 429) after $maxRetries retries"))
    }

    private suspend fun fetchPostFormWithBackoff(
        url: String,
        formParams: Map<String, String>,
        cookies: String = "",
        userAgent: String = "",
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            val formBuilder = FormBody.Builder()
            formParams.forEach { (k, v) -> formBuilder.add(k, v) }
            val reqBuilder = Request.Builder()
                .url(url)
                .post(formBuilder.build())
                .header("User-Agent", userAgent.ifBlank {
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
                })
                .header("X-Requested-With", "XMLHttpRequest")
            if (cookies.isNotBlank()) reqBuilder.header("Cookie", cookies)
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string() else null
            }
        }.getOrNull()
    }

    private fun decodeHtmlBytes(bytes: ByteArray, contentType: String?, url: String): String {
        val headerLower = contentType.orEmpty().lowercase()
        val isChineseLegacy = url.contains("jjwxc.net", ignoreCase = true) ||
            headerLower.contains("gbk") || headerLower.contains("gb2312") || headerLower.contains("gb18030")
        return if (isChineseLegacy) {
            runCatching { String(bytes, Charset.forName("GB18030")) }.getOrElse { String(bytes, Charsets.UTF_8) }
        } else {
            String(bytes, Charsets.UTF_8)
        }
    }

    suspend fun previewUrl(
        url: String,
        mirrorUrl: String = "",
        profile: SiteProfileEntity? = null,
        cookies: String = "",
        userAgent: String = "",
    ): Result<ScraperPreview> {
        val resolvedProfile = profile ?: SiteProfileCatalog.findBestProfile(url)
        val adapter = SiteAdapterEngine.resolveAdapter(url, listOfNotNull(resolvedProfile))
        val effectiveUa = if (adapter.forceDesktopUa) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
        } else userAgent
        val targetUrl = SiteAdapterEngine.prepareChapterUrl(url, adapter)

        var usedMirror = false
        var htmlResult = fetchWithBackoff(targetUrl, cookies, effectiveUa)
        if (htmlResult.isFailure && mirrorUrl.isNotBlank()) {
            usedMirror = true
            htmlResult = fetchWithBackoff(mirrorUrl, cookies, effectiveUa)
        }
        if (htmlResult.isFailure) return Result.failure(
            htmlResult.exceptionOrNull() ?: IllegalStateException("Failed to load page")
        )

        val rawHtml = htmlResult.getOrThrow()
        val (sanitized, issues) = EpubEngine.sanitizeHtml(rawHtml)
        val title = extractBySelectorList(sanitized, resolvedProfile?.titleSelector.orEmpty())
            ?: H1_TITLE_REGEX.find(sanitized)?.groupValues?.get(1)
            ?: HTML_TITLE_REGEX.find(sanitized)?.groupValues?.get(1)
            ?: "Web Novel"
        val cleanTitle = Html.fromHtml(title, Html.FROM_HTML_MODE_LEGACY).toString().trim().take(90)

        val author = extractBySelectorList(sanitized, resolvedProfile?.authorSelector.orEmpty())
            ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
            ?.takeIf { it.isNotBlank() && it.length < 60 }
            ?: AUTHOR_CLASS_REGEX.find(sanitized)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() && it.length < 60 }
            ?: "Web Novel"

        val extracted = SiteAdapterEngine.extractChapter(targetUrl, sanitized, cleanTitle, adapter)
        val excerpt = BoilerplateScrubber.clean(extracted.content).take(520)

        // Use the dedicated per-site chapter discovery adapter (AJAX, threadmarks, dropdown, navigate, etc.)
        val chapterLinks = SiteAdapterEngine.discoverChapters(
            sourceUrl = targetUrl,
            initialHtml = sanitized,
            adapter = adapter,
            fetchGet = { u -> fetchWithBackoff(SiteAdapterEngine.prepareChapterUrl(u, adapter), cookies, effectiveUa).getOrNull() },
            fetchPostForm = { u, form -> fetchPostFormWithBackoff(u, form, cookies, effectiveUa) }
        )
        val nextUrl = extractNextLink(url, sanitized)

        return Result.success(
            ScraperPreview(
                title = cleanTitle.ifBlank { "Web Novel" },
                author = author,
                detectedChapterCount = chapterLinks.size.coerceAtLeast(1),
                sampleExcerpt = excerpt,
                nextUrl = nextUrl,
                chapterLinks = chapterLinks,
                repairedIssues = issues,
                usedMirror = usedMirror,
                adapterLabel = adapter.strategy.label,
                adapterSummary = adapter.strategy.summary
            )
        )
    }

    /**
     * Pure-Kotlin CSS selector extractor for common #id, .class, and tag selectors
     * (including XenForo .bbWrapper, NovelBin #chr-content, AO3 .userstuff, etc.).
     */
    fun extractBySelectorList(html: String, selectorList: String): String? {
        if (selectorList.isBlank()) return null
        val boundedHtml = if (html.length > 1_500_000) html.substring(0, 1_500_000) else html
        val selectors = selectorList.split(',')
        for (rawSel in selectors) {
            val sel = rawSel.trim()
            if (sel.isEmpty()) continue
            val found = compiledSelectorRegex(sel).find(boundedHtml)?.groupValues?.get(1)?.trim()
            if (!found.isNullOrBlank() && found.length > 8) return found
        }
        return null
    }

    suspend fun scrapeChapters(
        startUrl: String,
        mirrorUrl: String,
        startChapter: Int,
        endChapter: Int,
        cookies: String,
        userAgent: String,
        speedConfig: ScrapeSpeedConfig = ScrapeSpeedConfig(),
        shouldStop: () -> Boolean = { false },
        onProgress: (completed: Int, total: Int, currentTitle: String) -> Unit,
    ): Result<List<ChapterEntity>> {
        val totalWanted = (endChapter - startChapter + 1).coerceAtLeast(1)
        val previewRes = previewUrl(startUrl, mirrorUrl, cookies = cookies, userAgent = userAgent)
        if (previewRes.isFailure) return Result.failure(
            previewRes.exceptionOrNull() ?: IllegalStateException("Failed to preview novel URL")
        )

        val preview = previewRes.getOrThrow()
        val chapters = mutableListOf<ChapterEntity>()
        val seenTitles = mutableSetOf<String>()

        val adapter = SiteAdapterEngine.resolveAdapter(startUrl)
        val effectiveUa = if (adapter.forceDesktopUa) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
        } else userAgent

        if (preview.chapterLinks.size >= 2) {
            val slice = preview.chapterLinks.drop((startChapter - 1).coerceAtLeast(0)).take(totalWanted)
            for ((idx, pair) in slice.withIndex()) {
                if (shouldStop()) break
                val (chTitle, rawChUrl) = pair
                val chUrl = SiteAdapterEngine.prepareChapterUrl(rawChUrl, adapter)
                if (idx > 0) {
                    val waitMs = speedConfig.nextDelayMs()
                    if (waitMs > 0L) delay(waitMs)
                    if (shouldStop()) break
                }
                val res = fetchWithBackoff(chUrl, cookies, effectiveUa)
                val raw = res.getOrNull().orEmpty()
                val extracted = SiteAdapterEngine.extractChapter(chUrl, raw, chTitle, adapter)
                val cleanedContent = BoilerplateScrubber.clean(extracted.content)
                val isDup = !seenTitles.add(extracted.title.lowercase())
                val chapter = ChapterEntity(
                    bookId = 0L,
                    chapterIndex = startChapter - 1 + idx,
                    title = extracted.title,
                    content = cleanedContent,
                    sourceUrl = chUrl,
                    wordCount = countWords(cleanedContent),
                    isBroken = res.isFailure || cleanedContent.length < 40,
                    isDuplicate = isDup
                )
                chapters.add(chapter)
                onProgress(idx + 1, slice.size, extracted.title)
            }
        } else {
            // Follow Next Chapter pagination sequentially
            var next: String? = startUrl
            var count = 0
            while (next != null && count < totalWanted && !shouldStop()) {
                if (count > 0) {
                    val waitMs = speedConfig.nextDelayMs()
                    if (waitMs > 0L) delay(waitMs)
                    if (shouldStop()) break
                }
                val currentUrl = SiteAdapterEngine.prepareChapterUrl(next, adapter)
                val res = fetchWithBackoff(currentUrl, cookies, effectiveUa)
                val raw = res.getOrNull().orEmpty()
                val extracted = SiteAdapterEngine.extractChapter(currentUrl, raw, "Chapter ${startChapter + count}", adapter)
                val cleanedContent = BoilerplateScrubber.clean(extracted.content)
                val isDup = !seenTitles.add(extracted.title.lowercase())
                chapters.add(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = startChapter - 1 + count,
                        title = extracted.title,
                        content = cleanedContent,
                        sourceUrl = currentUrl,
                        wordCount = countWords(cleanedContent),
                        isBroken = res.isFailure || cleanedContent.length < 40,
                        isDuplicate = isDup
                    )
                )
                count++
                onProgress(count, totalWanted, extracted.title)
                next = extractNextLink(currentUrl, raw)
            }
        }
        return Result.success(chapters)
    }

    /**
     * Fetches the actual full text of every selected chapter link (never just links),
     * cleans HTML, extracts real chapter titles & body prose, and returns ChapterEntity list
     * ready to be compiled directly into a real offline .epub file.
     */
    suspend fun scrapeDetectedChapters(
        sourceUrl: String,
        chapterLinks: List<Pair<String, String>>,
        tocUrl: String? = null,
        firstChapterUrl: String? = null,
        maxFallbackChapters: Int = 50,
        cookies: String = "",
        userAgent: String = "",
        speedConfig: ScrapeSpeedConfig = ScrapeSpeedConfig(),
        shouldStop: () -> Boolean = { false },
        onProgress: (completed: Int, total: Int, currentTitle: String) -> Unit,
    ): Result<List<ChapterEntity>> {
        val adapter = SiteAdapterEngine.resolveAdapter(sourceUrl)
        val effectiveUa = if (adapter.forceDesktopUa) {
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"
        } else userAgent
        var targetLinks = chapterLinks

        // If user started on an intro page with fewer than 2 inline links, run the dedicated site adapter
        if (targetLinks.size < 2 && !shouldStop()) {
            onProgress(0, 1, "Running ${adapter.strategy.label}…")
            val entryUrl = tocUrl ?: sourceUrl
            val entryRes = fetchWithBackoff(SiteAdapterEngine.prepareChapterUrl(entryUrl, adapter), cookies, effectiveUa)
            val entryHtml = entryRes.getOrNull().orEmpty()
            if (entryHtml.isNotBlank()) {
                val (sanitizedEntry, _) = EpubEngine.sanitizeHtml(entryHtml)
                val discovered = SiteAdapterEngine.discoverChapters(
                    sourceUrl = entryUrl,
                    initialHtml = sanitizedEntry,
                    adapter = adapter,
                    fetchGet = { u -> fetchWithBackoff(SiteAdapterEngine.prepareChapterUrl(u, adapter), cookies, effectiveUa).getOrNull() },
                    fetchPostForm = { u, form -> fetchPostFormWithBackoff(u, form, cookies, effectiveUa) }
                )
                if (discovered.size >= 2) {
                    targetLinks = discovered
                }
            }
        }

        val chapters = mutableListOf<ChapterEntity>()
        val seenTitles = mutableSetOf<String>()

        if (targetLinks.isNotEmpty()) {
            for ((idx, pair) in targetLinks.withIndex()) {
                if (shouldStop()) break
                val (chTitle, rawChUrl) = pair
                val chUrl = SiteAdapterEngine.prepareChapterUrl(rawChUrl, adapter)
                if (idx > 0) {
                    val waitMs = speedConfig.nextDelayMs()
                    if (waitMs > 0L) delay(waitMs)
                    if (shouldStop()) break
                }
                val res = fetchWithBackoff(chUrl, cookies, effectiveUa)
                val raw = res.getOrNull().orEmpty()
                val extracted = SiteAdapterEngine.extractChapter(chUrl, raw, chTitle, adapter)
                val cleanedContent = BoilerplateScrubber.clean(extracted.content)
                val isDup = !seenTitles.add(extracted.title.lowercase())
                chapters.add(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = idx,
                        title = extracted.title,
                        content = cleanedContent,
                        sourceUrl = chUrl,
                        wordCount = countWords(cleanedContent),
                        isBroken = res.isFailure || cleanedContent.length < 40,
                        isDuplicate = isDup
                    )
                )
                onProgress(idx + 1, targetLinks.size, extracted.title)
            }
            return Result.success(chapters)
        }

        // Fallback: follow "Start Reading" / first chapter link and chain Next Chapter links
        var next: String? = firstChapterUrl ?: sourceUrl
        val visited = mutableSetOf<String>()
        var count = 0
        while (next != null && count < maxFallbackChapters && !shouldStop() && visited.add(next.lowercase().trimEnd('/'))) {
            if (count > 0) {
                val waitMs = speedConfig.nextDelayMs()
                if (waitMs > 0L) delay(waitMs)
                if (shouldStop()) break
            }
            val currentUrl = SiteAdapterEngine.prepareChapterUrl(next, adapter)
            val res = fetchWithBackoff(currentUrl, cookies, effectiveUa)
            if (res.isFailure && count == 0) {
                return Result.failure(
                    res.exceptionOrNull() ?: IllegalStateException("Failed to fetch initial chapter")
                )
            }
            val raw = res.getOrNull().orEmpty()
            val (sanitized, _) = EpubEngine.sanitizeHtml(raw)
            val extracted = SiteAdapterEngine.extractChapter(currentUrl, sanitized, "Chapter ${count + 1}", adapter)
            val cleanedContent = BoilerplateScrubber.clean(extracted.content)
            if (cleanedContent.length >= 80 || count == 0) {
                val isDup = !seenTitles.add(extracted.title.lowercase())
                chapters.add(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = chapters.size,
                        title = extracted.title,
                        content = cleanedContent,
                        sourceUrl = currentUrl,
                        wordCount = countWords(cleanedContent),
                        isBroken = res.isFailure || cleanedContent.length < 40,
                        isDuplicate = isDup
                    )
                )
                onProgress(chapters.size, maxFallbackChapters, extracted.title)
            }
            count++
            next = extractNextLink(currentUrl, sanitized)
        }
        return Result.success(chapters)
    }

    private fun extractChapterLinks(baseUrl: String, html: String): List<Pair<String, String>> {
        val profile = SiteProfileCatalog.findBestProfile(baseUrl)
        val scan = ChapterDetector.scanFromHtml(baseUrl, html, profile = profile)
        return scan.chapterLinks.map { it.title to it.url }
    }

    private fun extractNextLink(baseUrl: String, html: String): String? {
        val relNext = REL_NEXT_REGEX.find(html) ?: TEXT_NEXT_REGEX.find(html)
        return relNext?.groupValues?.get(1)?.let { resolveUrl(baseUrl, it) }
    }

    private fun resolveUrl(base: String, href: String): String? = ChapterDetector.resolveUrl(base, href)
}
