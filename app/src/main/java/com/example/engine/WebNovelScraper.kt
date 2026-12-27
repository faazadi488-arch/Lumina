package com.example.engine

import android.text.Html
import com.example.data.ChapterEntity
import com.example.data.SiteProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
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
)

object WebNovelScraper {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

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
                        val jitter = Random.nextLong(250L, 750L)
                        delay(backoffMs + jitter)
                        backoffMs *= 2
                        return@use null
                    }
                    if (!resp.isSuccessful) {
                        return@withContext Result.failure(Exception("HTTP ${resp.code}: ${resp.message}"))
                    }
                    val body = resp.body?.string() ?: return@withContext Result.failure(Exception("Empty page body"))
                    return@withContext Result.success(body)
                }
            } catch (e: Exception) {
                attempt++
                if (attempt >= maxRetries) {
                    return@withContext Result.failure(e)
                }
                delay(backoffMs + Random.nextLong(200L, 600L))
                backoffMs *= 2
            }
        }
        Result.failure(Exception("Rate limited (HTTP 429) after $maxRetries retries"))
    }

    suspend fun previewUrl(
        url: String,
        mirrorUrl: String = "",
        profile: SiteProfileEntity? = null,
        cookies: String = "",
        userAgent: String = "",
    ): Result<ScraperPreview> {
        val resolvedProfile = profile ?: SiteProfileCatalog.findBestProfile(url)
        var usedMirror = false
        var htmlResult = fetchWithBackoff(url, cookies, userAgent)
        if (htmlResult.isFailure && mirrorUrl.isNotBlank()) {
            usedMirror = true
            htmlResult = fetchWithBackoff(mirrorUrl, cookies, userAgent)
        }
        return htmlResult.map { rawHtml ->
            val (sanitized, issues) = EpubEngine.sanitizeHtml(rawHtml)
            val title = extractBySelectorList(sanitized, resolvedProfile?.titleSelector.orEmpty())
                ?: Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)
                    .find(sanitized)?.groupValues?.get(1)
                ?: Regex("""<title[^>]*>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE)
                    .find(sanitized)?.groupValues?.get(1)
                ?: "Web Novel"
            val cleanTitle = Html.fromHtml(title, Html.FROM_HTML_MODE_LEGACY).toString().trim().take(90)

            val author = extractBySelectorList(sanitized, resolvedProfile?.authorSelector.orEmpty())
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() && it.length < 60 }
                ?: Regex("""class=["'][^"']*author[^"']*["'][^>]*>([\s\S]*?)</""", RegexOption.IGNORE_CASE)
                    .find(sanitized)?.groupValues?.get(1)
                    ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf { it.isNotBlank() && it.length < 60 }
                ?: "Web Novel"

            val targetedBodyHtml = extractBySelectorList(sanitized, resolvedProfile?.bodySelector.orEmpty()) ?: sanitized
            val (cleanBody, _) = EpubEngine.htmlToCleanParagraphs(targetedBodyHtml)
            val excerpt = cleanBody.take(520)

            val chapterLinks = extractChapterLinks(url, sanitized)
            val nextUrl = extractNextLink(url, sanitized)

            ScraperPreview(
                title = cleanTitle.ifBlank { "Web Novel" },
                author = author,
                detectedChapterCount = chapterLinks.size.coerceAtLeast(1),
                sampleExcerpt = excerpt,
                nextUrl = nextUrl,
                chapterLinks = chapterLinks,
                repairedIssues = issues,
                usedMirror = usedMirror
            )
        }
    }

    /**
     * Pure-Kotlin CSS selector extractor for common #id, .class, and tag selectors
     * (including XenForo .bbWrapper, NovelBin #chr-content, AO3 .userstuff, etc.).
     */
    fun extractBySelectorList(html: String, selectorList: String): String? {
        if (selectorList.isBlank()) return null
        val selectors = selectorList.split(",").map { it.trim() }.filter { it.isNotBlank() }
        for (sel in selectors) {
            val idMatch = Regex("""#([a-zA-Z0-9_-]+)""").find(sel)?.groupValues?.get(1)
            val clsMatch = Regex("""\.([a-zA-Z0-9_-]+)""").find(sel)?.groupValues?.get(1)
            val tagMatch = Regex("""^([a-zA-Z0-9]+)(?:[.#\[:]|$)""").find(sel)?.groupValues?.get(1) ?: "[a-zA-Z0-9]+"
            val pattern = when {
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
            val found = pattern.find(html)?.groupValues?.get(1)?.trim()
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
        onProgress: (completed: Int, total: Int, currentTitle: String) -> Unit,
    ): Result<List<ChapterEntity>> {
        val totalWanted = (endChapter - startChapter + 1).coerceAtLeast(1)
        val previewRes = previewUrl(startUrl, mirrorUrl, cookies = cookies, userAgent = userAgent)
        if (previewRes.isFailure) return Result.failure(previewRes.exceptionOrNull()!!)

        val preview = previewRes.getOrThrow()
        val chapters = mutableListOf<ChapterEntity>()
        val seenTitles = mutableSetOf<String>()

        val resolvedProfile = SiteProfileCatalog.findBestProfile(startUrl)
        if (preview.chapterLinks.size >= 2) {
            val slice = preview.chapterLinks.drop((startChapter - 1).coerceAtLeast(0)).take(totalWanted)
            slice.forEachIndexed { idx, (chTitle, chUrl) ->
                // Adaptive rate limiting with randomized jitter
                if (idx > 0) delay(Random.nextLong(650L, 1450L))
                val res = fetchWithBackoff(chUrl, cookies, userAgent)
                val raw = res.getOrNull().orEmpty()
                val extractedTitle = extractBySelectorList(raw, resolvedProfile?.titleSelector.orEmpty())
                    ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf { it.isNotBlank() && it.length < 95 }
                    ?: chTitle
                val bodyHtml = extractBySelectorList(raw, resolvedProfile?.bodySelector.orEmpty()) ?: raw
                val (clean, _) = EpubEngine.htmlToCleanParagraphs(bodyHtml)
                val isDup = !seenTitles.add(extractedTitle.lowercase())
                val chapter = ChapterEntity(
                    bookId = 0L,
                    chapterIndex = startChapter - 1 + idx,
                    title = extractedTitle,
                    content = clean.ifBlank { "Failed to download chapter from $chUrl" },
                    sourceUrl = chUrl,
                    wordCount = clean.split(Regex("\\s+")).count { it.isNotBlank() },
                    isBroken = res.isFailure || clean.length < 40,
                    isDuplicate = isDup
                )
                chapters.add(chapter)
                onProgress(idx + 1, slice.size, extractedTitle)
            }
        } else {
            // Follow Next Chapter pagination sequentially
            var next: String? = startUrl
            var count = 0
            while (next != null && count < totalWanted) {
                if (count > 0) delay(Random.nextLong(650L, 1450L))
                val currentUrl = next
                val res = fetchWithBackoff(currentUrl, cookies, userAgent)
                val raw = res.getOrNull().orEmpty()
                val h1 = extractBySelectorList(raw, resolvedProfile?.titleSelector.orEmpty())
                    ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                    ?.takeIf { it.isNotBlank() && it.length < 95 }
                    ?: Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE)
                        .find(raw)?.groupValues?.get(1)
                        ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                        ?.takeIf { it.isNotBlank() }
                    ?: "Chapter ${startChapter + count}"
                val bodyHtml = extractBySelectorList(raw, resolvedProfile?.bodySelector.orEmpty()) ?: raw
                val (clean, _) = EpubEngine.htmlToCleanParagraphs(bodyHtml)
                val isDup = !seenTitles.add(h1.lowercase())
                chapters.add(
                    ChapterEntity(
                        bookId = 0L,
                        chapterIndex = startChapter - 1 + count,
                        title = h1,
                        content = clean.ifBlank { "Failed to download chapter from $currentUrl" },
                        sourceUrl = currentUrl,
                        wordCount = clean.split(Regex("\\s+")).count { it.isNotBlank() },
                        isBroken = res.isFailure || clean.length < 40,
                        isDuplicate = isDup
                    )
                )
                count++
                onProgress(count, totalWanted, h1)
                next = extractNextLink(currentUrl, raw)
            }
        }
        return Result.success(chapters)
    }

    private fun extractChapterLinks(baseUrl: String, html: String): List<Pair<String, String>> {
        val regex = Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val links = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        regex.findAll(html).forEach { m ->
            val href = m.groupValues[1].trim()
            val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().trim()
            if ((href.contains("chapter", true) || href.contains("/ch-", true) || label.contains("chapter", true)) &&
                label.length in 3..80
            ) {
                val absolute = resolveUrl(baseUrl, href)
                if (absolute != null && seen.add(absolute)) {
                    links.add(label to absolute)
                }
            }
        }
        return links
    }

    private fun extractNextLink(baseUrl: String, html: String): String? {
        val relNext = Regex("""<a[^>]+rel=["']next["'][^>]+href=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>\s*(?:next(?:\s+chapter)?|→|»)\s*</a>""", RegexOption.IGNORE_CASE).find(html)
        return relNext?.groupValues?.get(1)?.let { resolveUrl(baseUrl, it) }
    }

    private fun resolveUrl(base: String, href: String): String? {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        if (href.startsWith("#") || href.startsWith("javascript:")) return null
        return try {
            java.net.URI(base).resolve(href).toString()
        } catch (_: Exception) {
            null
        }
    }
}
