package com.example.engine

import android.text.Html
import com.example.data.SiteProfileEntity
import org.json.JSONObject
import java.net.URI

data class DetectedLink(
    val title: String,
    val url: String,
    val isChapter: Boolean,
    val reason: String,
    val chapterNumber: Int? = null,
    val score: Int = 0,
)

data class BrowserPageScanResult(
    val pageUrl: String,
    val novelTitle: String,
    val author: String,
    val chapterLinks: List<DetectedLink>,
    val skippedLinks: List<DetectedLink>,
    val firstChapterUrl: String? = null,
    val tocUrl: String? = null,
    val matchedSiteName: String? = null,
    val wasReversedToAscending: Boolean = false,
    val dedicatedAdapterLabel: String = "",
    val dedicatedStrategySummary: String = "",
) {
    val totalChapters: Int get() = chapterLinks.size
    val totalSkipped: Int get() = skippedLinks.size
}

/**
 * Smart multi-signal chapter vs. non-chapter detector.
 * Works on both live WebView DOM scans (handles JS-rendered TOCs) and raw HTML pages.
 */
object ChapterDetector {

    /**
     * Injected automatically inside BrowserScreen after each page load.
     * Collects page metadata and every anchor with container context for chapter classification.
     */
    const val USERSCRIPT_AUTO_SCAN_PAGE = """
        (function(){
          try {
            var tocSelector = '#list-chapter,.list-chapter,.chapter-list,#chapterlist,#chapter-table,.chapters,.toc,#toc,.table-of-contents,.wp-manga-chapter,.eplister,.clstyle,.story-parts,.episodes,.index_box,.novel_list,.p-eplist,.chapters-list,.chapter-items,.section-list,.threadmarks,.structItem-title,.work-chapters,.chapter-index,.listing-chapters_wrap,.version-chap';
            var titleEl = document.querySelector('h1.title, h1.novel-title, h1.fic-title, .book-info h1, .novel-info h1, .post-title h1, h1');
            var rawTitle = (titleEl ? titleEl.innerText : document.title || '').trim();
            var authorEl = document.querySelector('.author a, .author, [rel="author"], [itemprop="author"], .book-author, .novel-author, .byline a, .fic-header h4 a');
            var rawAuthor = (authorEl ? authorEl.innerText : '').trim();
            var anchors = Array.prototype.slice.call(document.querySelectorAll('a[href]')).slice(0, 1800);
            var links = [];
            for (var i = 0; i < anchors.length; i++) {
              var a = anchors[i];
              var href = a.href || '';
              if (!href || href.indexOf('javascript:') === 0 || href.indexOf('mailto:') === 0) continue;
              var txt = (a.innerText || a.textContent || a.getAttribute('title') || '').replace(/\s+/g, ' ').trim();
              if (!txt || txt.length > 140) continue;
              var inToc = !!a.closest(tocSelector);
              var inNav = !!a.closest('nav, header, footer, aside, .navbar, .breadcrumb, .breadcrumbs, .sidebar, .menu, .comments, #comments, .pagination, .pager, .share, .social');
              var rel = (a.getAttribute('rel') || '').toLowerCase();
              links.push({ h: href, t: txt, toc: inToc, nav: inNav, rel: rel });
            }
            // Dedicated dropdown chapter extractors (FanFiction.net #chap_select, TTH #chapterdropdown, AO3 #selected_id)
            var selectChapters = [];
            var ffSelect = document.getElementById('chap_select');
            if (ffSelect) {
              var m = location.pathname.match(/\/s\/(\d+)/);
              if (m) {
                for (var j = 0; j < ffSelect.options.length; j++) {
                  var o = ffSelect.options[j];
                  selectChapters.push({ t: (o.text || '').trim(), h: location.origin + '/s/' + m[1] + '/' + o.value + '/', r: 'FanFiction dropdown' });
                }
              }
            }
            var tthSelect = document.getElementById('chapterdropdown');
            if (tthSelect) {
              var tm = location.pathname.match(/\/s\/(\d+)/);
              if (tm) {
                for (var k = 0; k < tthSelect.options.length; k++) {
                  var to = tthSelect.options[k];
                  selectChapters.push({ t: (to.text || '').trim(), h: location.origin + '/s/' + tm[1] + '/' + to.value + '/', r: 'TTH dropdown' });
                }
              }
            }
            var ao3Select = document.getElementById('selected_id');
            if (ao3Select) {
              var am = location.href.match(/(https?:\/\/[^\/]+\/works\/\d+)/);
              if (am) {
                for (var z = 0; z < ao3Select.options.length; z++) {
                  var ao = ao3Select.options[z];
                  selectChapters.push({ t: (ao.text || '').trim(), h: am[1] + '/chapters/' + ao.value + '?view_adult=true', r: 'AO3 chapter selector' });
                }
              }
            }
            var payload = JSON.stringify({
              url: location.href,
              title: rawTitle.slice(0, 120),
              author: rawAuthor.slice(0, 80),
              links: links,
              selectChapters: selectChapters
            });
            if (window.LuminaBridge && window.LuminaBridge.onPageScanned) {
              window.LuminaBridge.onPageScanned(payload);
            }
          } catch (e) {}
        })();
    """

    private data class RawAnchor(
        val href: String,
        val label: String,
        val inTocContainer: Boolean,
        val inNavChrome: Boolean,
        val rel: String,
    )

    private val excludedUrlTokens = listOf(
        "/login", "/signin", "/sign-in", "/register", "/signup", "/sign-up", "/logout",
        "/account", "/profile", "/settings", "/preferences", "/dashboard", "/notifications",
        "/search", "/tag/", "/tags/", "/genre/", "/genres/", "/category/", "/categories/",
        "/author/", "/authors/", "/member/", "/members/", "/user/", "/users/",
        "/ranking", "/rankings", "/leaderboard", "/top-", "/popular", "/trending", "/latest",
        "/completed", "/new-releases", "/updates", "/browse", "/directory", "/filter",
        "/privacy", "/terms", "/tos", "/dmca", "/copyright", "/contact", "/about", "/faq",
        "/help", "/support", "/donate", "/donation", "/patreon", "/ko-fi", "/paypal",
        "/discord", "/twitter", "/facebook", "/instagram", "/reddit", "/tiktok", "/youtube",
        "/shop", "/store", "/merch", "/buy", "/subscription", "/subscribe", "/bookmark",
        "/review", "/reviews", "/comment", "/comments", "/report", "/feed", "/rss",
        "/sitemap", "/history", "/library", "/bookshelf", "/my-list", "/random",
        "/wp-login", "/wp-admin", "/cdn-cgi", "mailto:", "tel:", "javascript:"
    )

    private val excludedExactLabels = setOf(
        "home", "back", "top", "menu", "more", "share", "next", "prev", "previous",
        "login", "log in", "sign in", "sign up", "register", "logout", "account", "profile",
        "settings", "search", "bookmarks", "bookmark", "library", "bookshelf", "follow",
        "unfollow", "favorite", "favourite", "subscribe", "review", "reviews", "comments",
        "comment", "report", "discord", "patreon", "donate", "ko-fi", "support", "shop",
        "privacy", "terms", "dmca", "contact", "about", "faq", "help", "rss", "sitemap",
        "tags", "genres", "rankings", "latest", "popular", "completed", "browse", "home page",
        "read more", "show more", "view all", "see all", "load more", "expand", "collapse",
        "close", "cancel", "save", "submit", "vote", "gift", "power stone", "skip to content"
    )

    private val nonChapterLabelRegex = Regex(
        """\b(author'?s?\s*note|a/n|announcement|notice|hiatus|poll|giveaway|merch|commission|discord\s*server|patreon|ko-?fi|release\s*schedule|cover\s*reveal|character\s*art|fan\s*art|glossary|credits|translator'?s?\s*note|t/n|editor'?s?\s*note|update\s*schedule|thank\s*you\s*for\s*reading|join\s*our|support\s*us|privacy\s*policy|terms\s*of\s*(?:service|use))\b""",
        RegexOption.IGNORE_CASE
    )

    private val navActionLabelRegex = Regex(
        """^(?:start\s*reading|read\s*now|continue\s*reading|first\s*chapter|latest\s*chapter|last\s*chapter|next\s*chapter|prev(?:ious)?\s*chapter|table\s*of\s*contents?|contents?|toc|chapters?|index|chapter\s*list|←|→|«|»|<|>|\d+)$""",
        RegexOption.IGNORE_CASE
    )

    private val tocLinkLabelRegex = Regex(
        """\b(table\s*of\s*contents?|chapter\s*list|full\s*index|all\s*chapters|index\s*of\s*chapters|chapters?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val startReadingLabelRegex = Regex(
        """^(?:start\s*reading|read\s*first\s*chapter|first\s*chapter|read\s*now|begin\s*reading)$""",
        RegexOption.IGNORE_CASE
    )

    private val strongChapterUrlRegex = Regex(
        """(?:/chapter[-_/]?\d+|/ch[-_/]?\d+|/chap[-_/]?\d+|/episode[-_/]?\d+|/ep[-_/]?\d+|/works/\d+/chapters/\d+|/s/\d+/\d+|/p/\d+|/book/\d+/\d+|/novel/[^/]+/\d+|/\d+/\d+\.html|/threads/[^/]+/\d+.*reader|/episodes/\d+|chapter-?\d)""",
        RegexOption.IGNORE_CASE
    )

    private val mediumChapterUrlRegex = Regex(
        """(?:/chapter|/chap|/episode|/read/|/story/|/content/|/part[-_/]?\d+|/vol(?:ume)?[-_/]?\d+[-_/]ch)""",
        RegexOption.IGNORE_CASE
    )

    private val strongChapterTitleRegex = Regex(
        """(?:^|\b)(?:chapter|chap|ch\.?|episode|ep\.?|part|volume|vol\.?)\s*\d+|^(?:prologue|epilogue|interlude|side\s*story|extra|omake|preface|afterword|prelude)\b|第\s*\d+\s*[話章回节卷]|\d+\s*화""",
        RegexOption.IGNORE_CASE
    )

    private val numberedTitleRegex = Regex("""^\d{1,5}\s*[\.\:\-\–\—\)]\s*\S+""")

    private val chapterNumberExtractors = listOf(
        Regex("""(?:chapter|chap|ch\.?|episode|ep\.?|part)\s*#?\s*(\d{1,5})""", RegexOption.IGNORE_CASE),
        Regex("""第\s*(\d{1,5})\s*[話章回节]"""),
        Regex("""(\d{1,5})\s*화"""),
        Regex("""^(\d{1,5})\s*[\.\:\-\–\—\)]"""),
        Regex("""(?:chapter|ch|ep|episode)[-_](\d{1,5})""", RegexOption.IGNORE_CASE),
    )

    fun scanFromWebViewJson(
        jsonString: String,
        customProfiles: List<SiteProfileEntity> = emptyList(),
    ): BrowserPageScanResult? {
        return runCatching {
            val root = JSONObject(jsonString)
            val pageUrl = root.optString("url")
            if (pageUrl.isBlank()) return null
            val rawTitle = root.optString("title").ifBlank { "Web Novel" }
            val rawAuthor = root.optString("author").ifBlank { "" }
            val arr = root.optJSONArray("links") ?: return null
            val anchors = ArrayList<RawAnchor>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                anchors.add(
                    RawAnchor(
                        href = obj.optString("h"),
                        label = obj.optString("t"),
                        inTocContainer = obj.optBoolean("toc", false),
                        inNavChrome = obj.optBoolean("nav", false),
                        rel = obj.optString("rel"),
                    )
                )
            }
            val baseResult = classifyAnchors(pageUrl, rawTitle, rawAuthor, anchors, customProfiles)
            val selArr = root.optJSONArray("selectChapters")
            if (selArr != null && selArr.length() > 0) {
                val dropdownChapters = mutableListOf<DetectedLink>()
                for (i in 0 until selArr.length()) {
                    val obj = selArr.optJSONObject(i) ?: continue
                    val u = obj.optString("h")
                    val t = obj.optString("t").ifBlank { "Chapter ${i + 1}" }
                    val r = obj.optString("r").ifBlank { "Dropdown chapter list" }
                    if (u.isNotBlank()) {
                        dropdownChapters.add(DetectedLink(t.take(100), u, isChapter = true, reason = r, chapterNumber = i + 1, score = 10))
                    }
                }
                if (dropdownChapters.isNotEmpty()) {
                    return baseResult.copy(chapterLinks = dropdownChapters, firstChapterUrl = dropdownChapters.first().url)
                }
            }
            baseResult
        }.getOrNull()
    }

    fun scanFromHtml(
        baseUrl: String,
        html: String,
        title: String = "",
        author: String = "",
        profile: SiteProfileEntity? = null,
    ): BrowserPageScanResult {
        val anchorRegex = Regex("""<a\b([^>]+)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val hrefRegex = Regex("""href=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val relRegex = Regex("""rel=["']([^"']+)["']""", RegexOption.IGNORE_CASE)

        // Identify rough TOC container character ranges so container scoring also works on raw HTML
        val tocHintRegex = Regex(
            """<(?:div|ul|ol|section|table)[^>]+(?:id|class)=["'][^"']*(?:list-chapter|chapter-list|chapterlist|chapter-table|chapters|wp-manga-chapter|eplister|toc|p-eplist|section-list|story-parts|threadmarks)[^"']*["']""",
            RegexOption.IGNORE_CASE
        )
        val tocStarts = tocHintRegex.findAll(html).map { it.range.first }.toList()

        val anchors = mutableListOf<RawAnchor>()
        anchorRegex.findAll(html).forEach { m ->
            val attrs = m.groupValues[1]
            val href = hrefRegex.find(attrs)?.groupValues?.get(1)?.trim().orEmpty()
            val rel = relRegex.find(attrs)?.groupValues?.get(1)?.trim().orEmpty()
            if (href.isBlank()) return@forEach
            val abs = resolveUrl(baseUrl, href) ?: return@forEach
            val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY)
                .toString()
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (label.isBlank() || label.length > 140) return@forEach
            val pos = m.range.first
            val nearToc = tocStarts.any { start -> pos >= start && pos - start < 180_000 }
            anchors.add(RawAnchor(abs, label, nearToc, inNavChrome = false, rel = rel))
        }

        val resolvedTitle = title.ifBlank {
            Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() }
                ?: "Web Novel"
        }

        val profiles = if (profile != null) listOf(profile) else emptyList()
        return classifyAnchors(baseUrl, resolvedTitle, author, anchors, profiles)
    }

    private fun classifyAnchors(
        pageUrl: String,
        rawTitle: String,
        rawAuthor: String,
        anchors: List<RawAnchor>,
        customProfiles: List<SiteProfileEntity>,
    ): BrowserPageScanResult {
        val matched = SiteProfileCatalog.findBestProfile(pageUrl, customProfiles)
        val baseHost = extractHost(pageUrl)
        val normalizedSelf = normalizeUrl(pageUrl)

        val seenUrls = mutableSetOf<String>()
        val chapters = mutableListOf<DetectedLink>()
        val skipped = mutableListOf<DetectedLink>()
        var firstChapterUrl: String? = null
        var tocUrl: String? = null

        for (a in anchors) {
            val normUrl = normalizeUrl(a.href)
            if (normUrl.isBlank() || !seenUrls.add(normUrl)) continue
            if (normUrl == normalizedSelf) continue

            val label = a.label.trim()
            val lowerLabel = label.lowercase()
            val lowerUrl = a.href.lowercase()
            val linkHost = extractHost(a.href)

            // Capture intro-page shortcuts before filtering
            if (firstChapterUrl == null && startReadingLabelRegex.matches(label) && isSameSite(baseHost, linkHost)) {
                firstChapterUrl = a.href
            }
            if (tocUrl == null && (lowerUrl.contains("/toc") || lowerUrl.contains("chapter-list") || tocLinkLabelRegex.containsMatchIn(label)) && isSameSite(baseHost, linkHost)) {
                tocUrl = a.href
            }

            // Hard non-chapter filters
            val exclusionReason = when {
                !isSameSite(baseHost, linkHost) -> "External site"
                a.href.contains('#') && normalizeUrl(a.href.substringBefore('#')) == normalizedSelf -> "In-page anchor"
                excludedUrlTokens.any { lowerUrl.contains(it) } -> "Site menu / utility link"
                a.inNavChrome && !a.inTocContainer -> "Navigation header/footer"
                excludedExactLabels.contains(lowerLabel) -> "Button / navigation label"
                nonChapterLabelRegex.containsMatchIn(label) -> "Notice / author note / promo"
                navActionLabelRegex.matches(label) && !strongChapterUrlRegex.containsMatchIn(lowerUrl) -> "Navigation control"
                label.length < 2 -> "Too short"
                lowerUrl.matches(Regex(""".*[?&]page=\d+.*""")) && !strongChapterUrlRegex.containsMatchIn(lowerUrl) -> "Pagination link"
                else -> null
            }

            if (exclusionReason != null) {
                if (skipped.size < 250) {
                    skipped.add(DetectedLink(label, a.href, isChapter = false, reason = exclusionReason))
                }
                continue
            }

            // Multi-signal positive scoring
            var score = 0
            val reasons = mutableListOf<String>()

            if (a.inTocContainer) {
                score += 4
                reasons.add("In chapter list")
            }
            if (strongChapterUrlRegex.containsMatchIn(lowerUrl)) {
                score += 4
                reasons.add("Chapter URL")
            } else if (mediumChapterUrlRegex.containsMatchIn(lowerUrl)) {
                score += 2
                reasons.add("Reader path")
            }
            if (strongChapterTitleRegex.containsMatchIn(label)) {
                score += 4
                reasons.add("Chapter title")
            } else if (numberedTitleRegex.containsMatchIn(label)) {
                score += 2
                reasons.add("Numbered entry")
            }
            if (a.rel == "next" || a.rel == "prev") {
                score -= 2
            }

            // Also treat common sibling links sharing the novel slug path as likely chapters
            val baseSlug = extractNovelPathPrefix(pageUrl)
            if (baseSlug.length >= 6 && lowerUrl.contains(baseSlug) && a.href.length > pageUrl.length + 2) {
                score += 1
            }

            if (score >= 4) {
                val chNum = extractChapterNumber(label, a.href)
                chapters.add(
                    DetectedLink(
                        title = label.take(100),
                        url = a.href,
                        isChapter = true,
                        reason = reasons.distinct().joinToString(" · ").ifBlank { "Matched chapter" },
                        chapterNumber = chNum,
                        score = score
                    )
                )
            } else if (skipped.size < 250) {
                skipped.add(DetectedLink(label.take(100), a.href, isChapter = false, reason = "Not a chapter link", score = score))
            }
        }

        // Remove obvious lone "related novel" noise if there is a dominant URL pattern
        val refinedChapters = filterDominantPattern(chapters)

        // Auto-sort newest-first lists into natural ascending order (Ch. 1 → Latest)
        val nums = refinedChapters.mapNotNull { it.chapterNumber }
        var reversed = false
        val orderedChapters = if (nums.size >= 3 && nums.first() > nums.last()) {
            reversed = true
            refinedChapters.reversed()
        } else {
            refinedChapters
        }

        val cleanTitle = rawTitle
            .replace(Regex("""\s*[\|\-–—]\s*(?:NovelBin|FreeWebNovel|NovelFull|NovelFire|Royal Road|Scribble Hub|AO3|Archive of Our Own|WTR-Lab|Webnovel|Wattpad|Ranobes).*$""", RegexOption.IGNORE_CASE), "")
            .trim()
            .ifBlank { rawTitle.ifBlank { "Web Novel" } }

        val adapter = SiteAdapterEngine.resolveAdapter(pageUrl, customProfiles)
        return BrowserPageScanResult(
            pageUrl = pageUrl,
            novelTitle = cleanTitle.take(90),
            author = rawAuthor.replace(Regex("""^by\s+""", RegexOption.IGNORE_CASE), "").trim().take(60),
            chapterLinks = orderedChapters,
            skippedLinks = skipped,
            firstChapterUrl = firstChapterUrl ?: orderedChapters.firstOrNull()?.url,
            tocUrl = tocUrl,
            matchedSiteName = matched?.displayName ?: adapter.displayName,
            wasReversedToAscending = reversed,
            dedicatedAdapterLabel = adapter.strategy.label,
            dedicatedStrategySummary = adapter.strategy.summary
        )
    }

    /**
     * When a page has many chapter links (>= 5), drops isolated outliers that don't share
     * the dominant path directory (e.g., "Other novels you may like").
     */
    private fun filterDominantPattern(list: List<DetectedLink>): List<DetectedLink> {
        if (list.size < 5) return list
        val byPrefix = list.groupBy { url ->
            val path = runCatching { URI(url.url).path.orEmpty() }.getOrDefault("")
            path.split("/").filter { it.isNotBlank() }.take(2).joinToString("/")
        }
        val dominant = byPrefix.maxByOrNull { it.value.size } ?: return list
        return if (dominant.value.size >= (list.size * 0.6f)) {
            dominant.value
        } else {
            list
        }
    }

    private fun extractChapterNumber(label: String, url: String): Int? {
        for (regex in chapterNumberExtractors) {
            regex.find(label)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        }
        for (regex in chapterNumberExtractors) {
            regex.find(url)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    private fun extractNovelPathPrefix(url: String): String {
        val path = runCatching { URI(url).path.orEmpty().lowercase() }.getOrDefault("")
        val parts = path.split("/").filter { it.isNotBlank() }
        return if (parts.size >= 2) "/${parts[0]}/${parts[1]}" else if (parts.size == 1) "/${parts[0]}" else ""
    }

    private fun extractHost(url: String): String =
        runCatching { URI(url).host.orEmpty().lowercase().removePrefix("www.") }.getOrDefault("")

    private fun isSameSite(baseHost: String, otherHost: String): Boolean {
        if (baseHost.isBlank() || otherHost.isBlank()) return false
        return baseHost == otherHost || otherHost.endsWith(".$baseHost") || baseHost.endsWith(".$otherHost")
    }

    private fun normalizeUrl(url: String): String {
        return url.trim()
            .substringBefore('#')
            .trimEnd('/')
            .lowercase()
    }

    fun resolveUrl(base: String, href: String): String? {
        if (href.startsWith("http://") || href.startsWith("https://")) return href
        if (href.startsWith("#") || href.startsWith("javascript:") || href.startsWith("mailto:")) return null
        return try {
            URI(base).resolve(href).toString()
        } catch (_: Exception) {
            null
        }
    }
}
