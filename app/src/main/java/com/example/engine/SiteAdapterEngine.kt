package com.example.engine

import android.text.Html
import com.example.data.SiteProfileEntity
import java.net.URI

enum class ScraperStrategy(val label: String, val summary: String) {
    NOVELBIN_AJAX("NovelBin AJAX Archive", "Reads novel ID and fetches the full chapter archive endpoint."),
    NOVELFULL_AJAX("NovelFull AJAX & Pages", "Fetches /ajax/chapter-option or walks paginated chapter lists."),
    NOVELFIRE_PAGINATED("NovelFire Chapter Pages", "Walks /chapters?page=N to gather every chapter cleanly."),
    ROYALROAD_TABLE("Royal Road Chapters Table", "Parses table#chapters & embedded chapter list JSON."),
    SCRIBBLEHUB_AJAX("Scribble Hub Full TOC", "Calls admin-ajax.php (pagenum=-1) for the complete chapter list."),
    WEBNOVEL_CATALOG("Catalog Endpoint", "Automatically opens /catalog to collect all volume chapters."),
    AO3_NAVIGATE("AO3 Navigate & Adult Bypass", "Uses /navigate with view_adult=true to grab every chapter cleanly."),
    FFNET_DROPDOWN("FanFiction Dropdown", "Parses <select id='chap_select'> to build every chapter URL."),
    TTH_DROPDOWN("TTH Chapter Dropdown", "Parses <select id='chapterdropdown'> for all story chapters."),
    XENFORO_THREADMARKS("XenForo Threadmarks", "Opens /threadmarks to grab story posts and skip forum chatter."),
    SYOSETU_PAGINATED("Syosetu Multi-Page TOC", "Collects .p-eplist / .subtitle links across TOC pages."),
    KAKUYOMU_TOC("Kakuyomu Episode List", "Extracts .widget-toc-episode links and .widget-episodeBody prose."),
    WTRLAB_NEXT("WTR-Lab Chapter List", "Extracts chapter links and __NEXT_DATA__ metadata cleanly."),
    RANOBES_LIST("Ranobes Chapters", "Reads .chapters-scroll-list and embedded __DATA__ chapter paths."),
    JJWXC_TABLE("JJWXC Table (GB18030)", "Parses #oneboolt chapter table with Chinese charset decoding."),
    READLIGHTNOVEL_CHS("ReadLightNovel List", "Reads .chapter-chs tabs and cleans #growfoodsmart body."),
    FREEWEBNOVEL_LIST("FreeWebNovel / NovelLive", "Reads #idData chapter list and cleans #article body."),
    KOREAN_RAW("Korean Viewer Adapter", "Matches episode lists and Korean viewer body containers."),
    CHINESE_RAW("Chinese Raw Adapter", "Matches volume chapter lists and cleans raw reader content."),
    WATTPAD_PARTS("Wattpad Story Parts", "Collects .story-parts links and extracts clean <pre> text."),
    TAPAS_EPISODES("Tapas Episode List", "Collects episode links and extracts .ep-epub-content text."),
    DIRECTORY_INDEX("Directory Release Index", "Reads release table links (e.g. NovelUpdates #myTable)."),
    GENERIC_TOC("Smart Multi-Signal TOC", "Uses site selectors with automatic chapter vs. clutter filtering."),
}

data class SiteAdapterInfo(
    val displayName: String,
    val domain: String,
    val strategy: ScraperStrategy,
    val profile: SiteProfileEntity?,
    val clutterSelectors: List<String> = emptyList(),
    val forceDesktopUa: Boolean = false,
)

data class AdapterChapterPayload(
    val title: String,
    val content: String,
    val wordCount: Int,
)

/**
 * Dedicated per-site scraping adapters covering every novel platform, aggregator,
 * Asian raw site, XenForo questing forum, and fanfiction archive in [SiteProfileCatalog].
 */
object SiteAdapterEngine {

    private val defaultClutterClasses = listOf(
        "ads", "ad-container", "ad-box", "adsbygoogle", "advertisement", "ad-unit",
        "author-note", "author-note-portlet", "sharedaddy", "jp-relatedposts",
        "chapternav", "chapter-nav", "nav-links", "social-share", "comments",
        "report-error", "btn-group", "hidden", "watermark", "notice-box", "support-us"
    )

    fun resolveAdapter(url: String, customProfiles: List<SiteProfileEntity> = emptyList()): SiteAdapterInfo {
        val host = runCatching { URI(url).host.orEmpty().lowercase() }.getOrDefault(url.lowercase())
        val profile = SiteProfileCatalog.findBestProfile(url, customProfiles)

        val strategy = when {
            host.contains("novelbin") -> ScraperStrategy.NOVELBIN_AJAX
            host.contains("novelfull") -> ScraperStrategy.NOVELFULL_AJAX
            host.contains("novelfire") -> ScraperStrategy.NOVELFIRE_PAGINATED
            host.contains("freewebnovel") || host.contains("novellive") -> ScraperStrategy.FREEWEBNOVEL_LIST
            host.contains("ranobes") -> ScraperStrategy.RANOBES_LIST
            host.contains("readlightnovel") -> ScraperStrategy.READLIGHTNOVEL_CHS
            host.contains("wtr-lab") -> ScraperStrategy.WTRLAB_NEXT
            host.contains("royalroad") -> ScraperStrategy.ROYALROAD_TABLE
            host.contains("scribblehub") -> ScraperStrategy.SCRIBBLEHUB_AJAX
            host.contains("webnovel") || host.contains("chereads") || host.contains("goodnovel") || host.contains("meganovel") -> ScraperStrategy.WEBNOVEL_CATALOG
            host.contains("wattpad") -> ScraperStrategy.WATTPAD_PARTS
            host.contains("tapas.io") -> ScraperStrategy.TAPAS_EPISODES
            host.contains("syosetu.com") -> ScraperStrategy.SYOSETU_PAGINATED
            host.contains("kakuyomu.jp") -> ScraperStrategy.KAKUYOMU_TOC
            host.contains("jjwxc.net") -> ScraperStrategy.JJWXC_TABLE
            host.contains("qidian.com") || host.contains("ciweimao.com") -> ScraperStrategy.CHINESE_RAW
            host.contains("munpia.com") || host.contains("novelpia.com") || host.contains("kakao.com") || host.contains("naver.com") -> ScraperStrategy.KOREAN_RAW
            host.contains("spacebattles.com") || host.contains("sufficientvelocity.com") ||
                host.contains("questionablequesting.com") || host.contains("bulbagarden.net") ||
                host.contains("thefanfictionforum.net") || host.contains("novelupdatesforum.com") -> ScraperStrategy.XENFORO_THREADMARKS
            host.contains("archiveofourown.org") -> ScraperStrategy.AO3_NAVIGATE
            host.contains("fanfiction.net") -> ScraperStrategy.FFNET_DROPDOWN
            host.contains("tthfanfic.org") -> ScraperStrategy.TTH_DROPDOWN
            host.contains("novelupdates.com") || host.contains("webnovelfinder.com") || host.contains("novelpedia.net") -> ScraperStrategy.DIRECTORY_INDEX
            else -> ScraperStrategy.GENERIC_TOC
        }

        val extraClutter = when (strategy) {
            ScraperStrategy.ROYALROAD_TABLE -> listOf("author-note-portlet", "portlet-title")
            ScraperStrategy.AO3_NAVIGATE -> listOf("landmark", "notes", "summary", "kudos")
            ScraperStrategy.XENFORO_THREADMARKS -> listOf("bbCodeBlock--quote", "js-expandLink", "message-signature")
            ScraperStrategy.SYOSETU_PAGINATED -> listOf("novel_bn", "c-pager")
            ScraperStrategy.NOVELBIN_AJAX, ScraperStrategy.NOVELFULL_AJAX -> listOf("chr-nav", "chr-end", "unlock-buttons", "notice")
            ScraperStrategy.SCRIBBLEHUB_AJAX -> listOf("wi_authornotes", "chp_byauthor")
            else -> emptyList()
        }

        return SiteAdapterInfo(
            displayName = profile?.displayName ?: host.removePrefix("www.").ifBlank { "Web Novel" },
            domain = profile?.domain ?: host.removePrefix("www."),
            strategy = strategy,
            profile = profile,
            clutterSelectors = defaultClutterClasses + extraClutter,
            forceDesktopUa = strategy == ScraperStrategy.FFNET_DROPDOWN ||
                strategy == ScraperStrategy.JJWXC_TABLE ||
                strategy == ScraperStrategy.ROYALROAD_TABLE
        )
    }

    /**
     * Site-aware URL normalization before fetching (e.g. AO3 adult-warning bypass).
     */
    fun prepareChapterUrl(url: String, adapter: SiteAdapterInfo): String {
        return when (adapter.strategy) {
            ScraperStrategy.AO3_NAVIGATE -> {
                if (!url.contains("view_adult=true")) {
                    val sep = if (url.contains('?')) "&" else "?"
                    "${url}${sep}view_adult=true"
                } else url
            }
            else -> url
        }
    }

    /**
     * Dedicated chapter-list discovery tailored to each site's exact structure:
     * AJAX endpoints, dropdown <select> lists, XenForo /threadmarks, AO3 /navigate,
     * paginated TOCs, and embedded JSON catalogs.
     */
    suspend fun discoverChapters(
        sourceUrl: String,
        initialHtml: String,
        adapter: SiteAdapterInfo,
        fetchGet: suspend (String) -> String?,
        fetchPostForm: suspend (String, Map<String, String>) -> String?,
    ): List<Pair<String, String>> {
        val results = mutableListOf<Pair<String, String>>()

        when (adapter.strategy) {
            ScraperStrategy.NOVELBIN_AJAX -> {
                val novelId = extractNovelId(initialHtml, sourceUrl)
                if (!novelId.isNullOrBlank()) {
                    val origin = extractOrigin(sourceUrl)
                    val ajaxHtml = fetchGet("$origin/ajax/chapter-archive?novelId=$novelId")
                        ?: fetchGet("$origin/ajax/chapter-option?novelId=$novelId")
                    if (!ajaxHtml.isNullOrBlank()) {
                        results.addAll(extractAnchorLinksSimple(sourceUrl, ajaxHtml))
                    }
                }
            }

            ScraperStrategy.NOVELFULL_AJAX -> {
                val novelId = extractNovelId(initialHtml, sourceUrl)
                val origin = extractOrigin(sourceUrl)
                if (!novelId.isNullOrBlank()) {
                    val ajaxHtml = fetchGet("$origin/ajax/chapter-option?novelId=$novelId")
                        ?: fetchGet("$origin/ajax-chapter-option?novelId=$novelId")
                    if (!ajaxHtml.isNullOrBlank()) {
                        val opts = extractSelectOptions(sourceUrl, ajaxHtml, null)
                        results.addAll(opts.ifEmpty { extractAnchorLinksSimple(sourceUrl, ajaxHtml) })
                    }
                }
                if (results.size < 2) {
                    results.addAll(walkPaginatedToc(sourceUrl, initialHtml, adapter.profile, maxPages = 10, fetchGet = fetchGet))
                }
            }

            ScraperStrategy.NOVELFIRE_PAGINATED -> {
                val base = sourceUrl.substringBefore('?').trimEnd('/')
                val chaptersBase = if (base.endsWith("/chapters")) base else "$base/chapters"
                val firstPage = if (base.endsWith("/chapters")) initialHtml else (fetchGet(chaptersBase) ?: initialHtml)
                results.addAll(walkPaginatedToc(chaptersBase, firstPage, adapter.profile, maxPages = 12, fetchGet = fetchGet))
            }

            ScraperStrategy.SCRIBBLEHUB_AJAX -> {
                val postId = Regex("""data-post-id=["'](\d+)["']|mypostid["']?\s*[:=]\s*["']?(\d+)|/series/(\d+)/""", RegexOption.IGNORE_CASE)
                    .find(initialHtml + " " + sourceUrl)
                    ?.let { m -> listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3]).firstOrNull { it.isNotBlank() } }
                if (!postId.isNullOrBlank()) {
                    val origin = extractOrigin(sourceUrl)
                    val ajaxHtml = fetchPostForm(
                        "$origin/wp-admin/admin-ajax.php",
                        mapOf(
                            "action" to "wi_getreleases_pagination",
                            "pagenum" to "-1",
                            "mypostid" to postId
                        )
                    )
                    if (!ajaxHtml.isNullOrBlank()) {
                        results.addAll(extractAnchorLinksSimple(sourceUrl, ajaxHtml).reversed())
                    }
                }
            }

            ScraperStrategy.ROYALROAD_TABLE -> {
                // Royal Road embeds full chapter list JSON (window.chapters = [...]) AND table#chapters
                val jsonMatch = Regex("""window\.chapters\s*=\s*(\[[\s\S]*?\]);""").find(initialHtml)?.groupValues?.get(1)
                if (!jsonMatch.isNullOrBlank()) {
                    val origin = extractOrigin(sourceUrl)
                    val itemRegex = Regex(""""title"\s*:\s*"([^"]+)"[\s\S]*?"url"\s*:\s*"([^"]+)"""")
                    itemRegex.findAll(jsonMatch).forEach { m ->
                        val t = unescapeJson(m.groupValues[1])
                        val u = ChapterDetector.resolveUrl(origin, m.groupValues[2].replace("\\/", "/"))
                        if (u != null && t.isNotBlank()) results.add(t to u)
                    }
                }
                if (results.isEmpty()) {
                    val tableHtml = WebNovelScraper.extractBySelectorList(initialHtml, "table#chapters, #chapters") ?: initialHtml
                    results.addAll(extractAnchorLinksSimple(sourceUrl, tableHtml))
                }
            }

            ScraperStrategy.AO3_NAVIGATE -> {
                val workMatch = Regex("""(https?://[^/]+/works/\d+)""").find(sourceUrl)?.groupValues?.get(1)
                if (!workMatch.isNullOrBlank()) {
                    val navHtml = fetchGet("$workMatch/navigate?view_adult=true")
                    if (!navHtml.isNullOrBlank()) {
                        val olHtml = Regex("""<ol[^>]*class=["'][^"']*chapter[^"']*["'][^>]*>([\s\S]*?)</ol>""", RegexOption.IGNORE_CASE)
                            .find(navHtml)?.groupValues?.get(1) ?: navHtml
                        results.addAll(extractAnchorLinksSimple(workMatch, olHtml))
                    }
                }
                if (results.isEmpty()) {
                    results.addAll(extractSelectOptions(sourceUrl, initialHtml, "selected_id") { value ->
                        val workBase = workMatch ?: sourceUrl.substringBefore("/chapters")
                        "$workBase/chapters/$value?view_adult=true"
                    })
                }
            }

            ScraperStrategy.FFNET_DROPDOWN -> {
                val storyId = Regex("""/s/(\d+)""").find(sourceUrl)?.groupValues?.get(1)
                if (!storyId.isNullOrBlank()) {
                    val origin = extractOrigin(sourceUrl)
                    results.addAll(extractSelectOptions(sourceUrl, initialHtml, "chap_select") { value ->
                        "$origin/s/$storyId/$value/"
                    })
                }
            }

            ScraperStrategy.TTH_DROPDOWN -> {
                val storyId = Regex("""/s/(\d+)""").find(sourceUrl)?.groupValues?.get(1)
                if (!storyId.isNullOrBlank()) {
                    val origin = extractOrigin(sourceUrl)
                    results.addAll(extractSelectOptions(sourceUrl, initialHtml, "chapterdropdown") { value ->
                        "$origin/s/$storyId/$value/"
                    })
                }
            }

            ScraperStrategy.XENFORO_THREADMARKS -> {
                val threadBase = Regex("""(https?://[^/]+/threads/[^/]+?)(?:/(?:page-\d+|reader|threadmarks|post-\d+).*)?$""")
                    .find(sourceUrl.substringBefore('?'))?.groupValues?.get(1)?.trimEnd('/')
                if (!threadBase.isNullOrBlank()) {
                    val tmHtml = if (sourceUrl.contains("/threadmarks")) initialHtml else fetchGet("$threadBase/threadmarks")
                    if (!tmHtml.isNullOrBlank()) {
                        val listRegex = Regex("""<a[^>]+href=["']([^"']*/(?:posts|threads)/[^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
                        val seen = mutableSetOf<String>()
                        listRegex.findAll(tmHtml).forEach { m ->
                            val rawHref = m.groupValues[1]
                            val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().replace(Regex("""\s+"""), " ").trim()
                            if (label.length in 2..100 && !rawHref.contains("/threadmarks") && !label.equals("Threadmarks", true)) {
                                val abs = ChapterDetector.resolveUrl(threadBase, rawHref)
                                if (abs != null && seen.add(abs)) results.add(label to abs)
                            }
                        }
                    }
                }
            }

            ScraperStrategy.WEBNOVEL_CATALOG -> {
                val catalogUrl = if (sourceUrl.contains("/catalog")) sourceUrl else "${sourceUrl.substringBefore('?').trimEnd('/')}/catalog"
                val catHtml = if (sourceUrl.contains("/catalog")) initialHtml else (fetchGet(catalogUrl) ?: initialHtml)
                val scan = ChapterDetector.scanFromHtml(catalogUrl, catHtml, profile = adapter.profile)
                results.addAll(scan.chapterLinks.map { it.title to it.url })
            }

            ScraperStrategy.SYOSETU_PAGINATED -> {
                results.addAll(walkPaginatedToc(sourceUrl, initialHtml, adapter.profile, maxPages = 8, pageParam = "p", fetchGet = fetchGet))
            }

            ScraperStrategy.JJWXC_TABLE -> {
                val tableHtml = WebNovelScraper.extractBySelectorList(initialHtml, "#oneboolt, .cytable") ?: initialHtml
                val linkRegex = Regex("""<a[^>]+href=["']([^"']*chapterid=\d+[^"']*)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
                val seen = mutableSetOf<String>()
                linkRegex.findAll(tableHtml).forEach { m ->
                    val abs = ChapterDetector.resolveUrl(sourceUrl, m.groupValues[1]) ?: return@forEach
                    val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().trim()
                    if (label.isNotBlank() && seen.add(abs)) results.add(label to abs)
                }
            }

            ScraperStrategy.WTRLAB_NEXT -> {
                // Parse embedded JSON chapter refs if present before falling back to HTML scan
                val seen = mutableSetOf<String>()
                val chRegex = Regex(""""order"\s*:\s*(\d+)[\s\S]{0,120}?"title"\s*:\s*"([^"]+)"[\s\S]{0,120}?"slug"\s*:\s*"([^"]+)"""")
                chRegex.findAll(initialHtml).forEach { m ->
                    val num = m.groupValues[1]
                    val t = unescapeJson(m.groupValues[2])
                    val chUrl = "${sourceUrl.substringBefore('?').trimEnd('/')}/chapter-$num"
                    if (seen.add(chUrl)) results.add(t to chUrl)
                }
            }

            ScraperStrategy.RANOBES_LIST -> {
                val chSection = WebNovelScraper.extractBySelectorList(initialHtml, ".chapters-scroll-list, #chapters-list") ?: initialHtml
                results.addAll(extractAnchorLinksSimple(sourceUrl, chSection))
            }

            ScraperStrategy.DIRECTORY_INDEX -> {
                val tableHtml = WebNovelScraper.extractBySelectorList(initialHtml, "#myTable, table") ?: initialHtml
                val linkRegex = Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
                val seen = mutableSetOf<String>()
                linkRegex.findAll(tableHtml).forEach { m ->
                    val abs = ChapterDetector.resolveUrl(sourceUrl, m.groupValues[1]) ?: return@forEach
                    val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().trim()
                    if (label.isNotBlank() && label.length <= 80 && seen.add(abs)) {
                        results.add(label to abs)
                    }
                }
            }

            else -> {
                // Handled by smart multi-signal ChapterDetector fallback below
            }
        }

        // Deduplicate & fall back to ChapterDetector when adapter returned fewer than 2 chapters
        val deduped = results.distinctBy { it.second.substringBefore('#').trimEnd('/').lowercase() }
        if (deduped.size >= 2) return deduped

        val fallbackScan = ChapterDetector.scanFromHtml(sourceUrl, initialHtml, profile = adapter.profile)
        return if (fallbackScan.chapterLinks.size >= deduped.size) {
            fallbackScan.chapterLinks.map { it.title to it.url }
        } else deduped
    }

    /**
     * Site-specific chapter extraction: targets exact title & body selectors,
     * removes ad/watermark/author-note clutter, and converts to clean reading paragraphs.
     */
    fun extractChapter(
        url: String,
        rawHtml: String,
        fallbackTitle: String,
        adapter: SiteAdapterInfo,
    ): AdapterChapterPayload {
        val (sanitized, _) = EpubEngine.sanitizeHtml(rawHtml)

        val title = WebNovelScraper.extractBySelectorList(sanitized, adapter.profile?.titleSelector.orEmpty())
            ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
            ?.takeIf { it.isNotBlank() && it.length < 110 }
            ?: Regex("""<h1[^>]*>([\s\S]*?)</h1>""", RegexOption.IGNORE_CASE).find(sanitized)?.groupValues?.get(1)
                ?.let { Html.fromHtml(it, Html.FROM_HTML_MODE_LEGACY).toString().trim() }
                ?.takeIf { it.isNotBlank() && it.length < 110 }
            ?: fallbackTitle.ifBlank { "Chapter" }

        // Special XenForo extraction: pick the longest/first message body matching the threadmark anchor if present
        val postId = Regex("""post-(\d+)""").find(url)?.groupValues?.get(1)
        val targetedBody = if (adapter.strategy == ScraperStrategy.XENFORO_THREADMARKS && !postId.isNullOrBlank()) {
            Regex("""id=["']js-post-$postId["'][\s\S]*?class=["'][^"']*bbWrapper[^"']*["'][^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE)
                .find(sanitized)?.groupValues?.get(1)
                ?: WebNovelScraper.extractBySelectorList(sanitized, adapter.profile?.bodySelector.orEmpty())
                ?: sanitized
        } else {
            WebNovelScraper.extractBySelectorList(sanitized, adapter.profile?.bodySelector.orEmpty()) ?: sanitized
        }

        val clutterStripped = stripSiteClutter(targetedBody, adapter.clutterSelectors)
        val (cleanText, _) = EpubEngine.htmlToCleanParagraphs(clutterStripped)
        val wc = cleanText.split(Regex("""\s+""")).count { it.isNotBlank() }

        return AdapterChapterPayload(
            title = title,
            content = cleanText.ifBlank { "Unable to extract text from $url" },
            wordCount = wc
        )
    }

    /**
     * Strips site-specific ad boxes, author-note portlets, navigation bars, and watermarks
     * before converting chapter HTML to clean paragraphs.
     */
    private fun stripSiteClutter(html: String, clutterClasses: List<String>): String {
        var out = html
            .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<noscript[\s\S]*?</noscript>""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""<!--[\s\S]*?-->"""), "")
            .replace(Regex("""<button[\s\S]*?</button>""", RegexOption.IGNORE_CASE), "")
        for (cls in clutterClasses) {
            out = out.replace(
                Regex("""<(?:div|section|aside|p|span)[^>]+class=["'][^"']*\b${Regex.escape(cls)}\b[^"']*["'][^>]*>[\s\S]*?</(?:div|section|aside|p|span)>""", RegexOption.IGNORE_CASE),
                ""
            )
        }
        return out
    }

    private suspend fun walkPaginatedToc(
        startUrl: String,
        firstHtml: String,
        profile: SiteProfileEntity?,
        maxPages: Int,
        pageParam: String = "page",
        fetchGet: suspend (String) -> String?,
    ): List<Pair<String, String>> {
        val collected = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        var page = 1
        var html: String? = firstHtml
        val cleanBase = startUrl.substringBefore('?')

        while (!html.isNullOrBlank() && page <= maxPages) {
            val scan = ChapterDetector.scanFromHtml(cleanBase, html, profile = profile)
            var addedThisPage = 0
            scan.chapterLinks.forEach { link ->
                if (seen.add(link.url.substringBefore('#').trimEnd('/').lowercase())) {
                    collected.add(link.title to link.url)
                    addedThisPage++
                }
            }
            if (addedThisPage == 0 && page > 1) break
            // Check if next page link exists
            val nextNum = page + 1
            val hasNextPage = html.contains("$pageParam=$nextNum") ||
                html.contains("rel=\"next\"", ignoreCase = true) ||
                html.contains("rel='next'", ignoreCase = true)
            if (!hasNextPage) break
            page++
            html = fetchGet("$cleanBase?$pageParam=$page")
        }
        return collected
    }

    private fun extractNovelId(html: String, url: String): String? {
        return Regex("""data-novel-id=["'](\d+)["']|novelId\s*[:=]\s*["']?(\d+)|id=["']rating["'][^>]*data-novel-id=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            .find(html)
            ?.let { m -> listOf(m.groupValues[1], m.groupValues[2], m.groupValues[3]).firstOrNull { it.isNotBlank() } }
            ?: Regex("""[?&]novelId=(\d+)""").find(url)?.groupValues?.get(1)
    }

    private fun extractSelectOptions(
        baseUrl: String,
        html: String,
        selectId: String?,
        valueToUrl: ((String) -> String?)? = null,
    ): List<Pair<String, String>> {
        val selectHtml = if (!selectId.isNullOrBlank()) {
            Regex("""<select[^>]*\bid=["']$selectId["'][^>]*>([\s\S]*?)</select>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1) ?: return emptyList()
        } else {
            Regex("""<select[^>]*>([\s\S]*?)</select>""", RegexOption.IGNORE_CASE)
                .find(html)?.groupValues?.get(1) ?: html
        }
        val optRegex = Regex("""<option[^>]+value=["']([^"']+)["'][^>]*>([\s\S]*?)</option>""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        optRegex.findAll(selectHtml).forEach { m ->
            val value = m.groupValues[1].trim()
            val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY).toString().trim()
            if (value.isBlank() || label.isBlank()) return@forEach
            val resolved = valueToUrl?.invoke(value) ?: ChapterDetector.resolveUrl(baseUrl, value)
            if (resolved != null && seen.add(resolved)) {
                out.add(label to resolved)
            }
        }
        return out
    }

    private fun extractAnchorLinksSimple(baseUrl: String, html: String): List<Pair<String, String>> {
        val regex = Regex("""<a[^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        regex.findAll(html).forEach { m ->
            val abs = ChapterDetector.resolveUrl(baseUrl, m.groupValues[1].trim()) ?: return@forEach
            val label = Html.fromHtml(m.groupValues[2], Html.FROM_HTML_MODE_LEGACY)
                .toString()
                .replace(Regex("""\s+"""), " ")
                .trim()
            if (label.length in 2..120 && seen.add(abs.substringBefore('#').trimEnd('/').lowercase())) {
                out.add(label to abs)
            }
        }
        return out
    }

    private fun extractOrigin(url: String): String {
        return runCatching {
            val u = URI(url)
            "${u.scheme}://${u.host}"
        }.getOrDefault(url.substringBefore('/', url))
    }

    private fun unescapeJson(s: String): String {
        return s.replace("\\\"", "\"")
            .replace("\\/", "/")
            .replace("\\n", " ")
            .replace("\\t", " ")
            .trim()
    }
}
