package com.example.engine

import com.example.data.SiteProfileEntity

/**
 * Built-in catalog of tailored title, body, next-chapter, TOC, and author selectors
 * covering major aggregators, indie web novel platforms, Asian raw sites, forums,
 * and fanfiction archives.
 */
object SiteProfileCatalog {

    val allProfiles: List<SiteProfileEntity> = listOf(
        // Aggregators & Light Novel Mirrors
        SiteProfileEntity(domain = "novelbin.xyz", displayName = "NovelBin", titleSelector = "h2, .chr-title, .chapter-title, h1", bodySelector = "#chr-content, .chr-c, #chapter-content", nextSelector = "#next_chap, a[rel=next]", tocSelector = "#list-chapter a, .list-chapter a", authorSelector = ".info a[href*='author']"),
        SiteProfileEntity(domain = "novelbin.com", displayName = "NovelBin (.com)", titleSelector = "h2, .chr-title, h1", bodySelector = "#chr-content, #chapter-content", nextSelector = "#next_chap, a[rel=next]", tocSelector = ".list-chapter a", authorSelector = ".info a"),
        SiteProfileEntity(domain = "novelbin.me", displayName = "NovelBin (.me)", titleSelector = "h2, .chr-title, h1", bodySelector = "#chr-content, #chapter-content", nextSelector = "#next_chap, a[rel=next]", tocSelector = ".list-chapter a", authorSelector = ".info a"),
        SiteProfileEntity(domain = "freewebnovel.com", displayName = "FreeWebNovel", titleSelector = "h1.tit, span.chapter, h1", bodySelector = "#article, div.txt", nextSelector = "a[rel=next], .ul-list7 a:last-child", tocSelector = "#idData a", authorSelector = ".info .txt a"),
        SiteProfileEntity(domain = "novelfull.com", displayName = "NovelFull", titleSelector = "h2 a.chapter-title, .chapter-title, h1", bodySelector = "#chapter-content, .chapter-c", nextSelector = "#next_chap, a[rel=next]", tocSelector = "#list-chapter ul li a", authorSelector = ".info a[href*='author']"),
        SiteProfileEntity(domain = "novelfull.net", displayName = "NovelFull (.net)", titleSelector = "h2, .chapter-title, h1", bodySelector = "#chapter-content, .chapter-c", nextSelector = "#next_chap, a[rel=next]", tocSelector = "#list-chapter ul li a", authorSelector = ".info a"),
        SiteProfileEntity(domain = "novelfull.me", displayName = "NovelFull (.me)", titleSelector = "h2, .chapter-title, h1", bodySelector = "#chapter-content, .chapter-c", nextSelector = "#next_chap, a[rel=next]", tocSelector = "#list-chapter ul li a", authorSelector = ".info a"),
        SiteProfileEntity(domain = "novelfire.net", displayName = "NovelFire", titleSelector = "h1, .chapter-title, span.chapter-title", bodySelector = "#content, .chapter-c", nextSelector = "a.nextchap, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author span"),
        SiteProfileEntity(domain = "novellive.com", displayName = "NovelLive", titleSelector = "h1.tit, .chapter-title, h1", bodySelector = "#article, .txt, #chapter-content", nextSelector = "a[rel=next], .next", tocSelector = "#idData a", authorSelector = ".author a"),
        SiteProfileEntity(domain = "empirenovel.com", displayName = "EmpireNovel", titleSelector = "h1, .chapter-title", bodySelector = "#read-novel, .novel-content, #chapter-content", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "ranobes.top", displayName = "Ranobes", titleSelector = "h1.title, h1", bodySelector = "#arrticle, .text, .chapter-content", nextSelector = "a#next, a[rel=next]", tocSelector = ".chapters-scroll-list a", authorSelector = ".tag_list a"),
        SiteProfileEntity(domain = "readlightnovel.me", displayName = "ReadLightNovel", titleSelector = ".block-title h1, .chapter-title, h1", bodySelector = "#growfoodsmart, .chapter-content3, .desc", nextSelector = "a.next, a[rel=next]", tocSelector = ".chapter-chs a", authorSelector = ".novel-details a"),
        SiteProfileEntity(domain = "noveltrust.com", displayName = "NovelTrust", titleSelector = "h1, .chapter-title", bodySelector = "#chapter-content, .entry-content, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author a"),
        SiteProfileEntity(domain = "lightnovel.to", displayName = "LightNovel.to", titleSelector = "h1, .chapter-title", bodySelector = "#chapter-content, .chapter-body, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "novellunar.com", displayName = "NovelLunar", titleSelector = "h1, .entry-title", bodySelector = ".entry-content, #chapter-content, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "ltnovel.com", displayName = "LTNovel", titleSelector = "h1, .chapter-title", bodySelector = "#chapter-content, .reading-content, .entry-content", nextSelector = "a[rel=next], a.next", tocSelector = ".wp-manga-chapter a, .chapter-list a", authorSelector = ".author a"),
        SiteProfileEntity(domain = "novelhell.com", displayName = "NovelHell", titleSelector = "h1, .chapter-title", bodySelector = ".chapter-content, #content, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "fenrirrealm.com", displayName = "Fenrir Realm", titleSelector = "h1, .chapter-title", bodySelector = ".reader-area, #chapter-content, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "novelcodex.com", displayName = "NovelCodex", titleSelector = "h1, .chapter-title", bodySelector = "#chapter-content, .chapter-body, article", nextSelector = "a[rel=next], a.next", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "wtr-lab.com", displayName = "WTR-Lab", titleSelector = "h1.chapter-title, h1", bodySelector = ".chapter-body, .chapter-content, article", nextSelector = "a.btn-next, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author-name, .author"),
        SiteProfileEntity(domain = "comrademao.com", displayName = "ComradeMao", titleSelector = "h1.entry-title, h1", bodySelector = "#chapter-content, .entry-content, article", nextSelector = "a[rel=next], .nav-next a", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "novelarrow.com", displayName = "NovelArrow", titleSelector = "h1, .chapter-title", bodySelector = "#chapter-content, .reading-content", nextSelector = "a.next_page, a[rel=next]", tocSelector = ".wp-manga-chapter a", authorSelector = ".author-content a"),

        // Indie Web Fiction & Original Platforms
        SiteProfileEntity(domain = "royalroad.com", displayName = "Royal Road", titleSelector = "h1.font-white, h1", bodySelector = ".chapter-inner, .chapter-content", nextSelector = "a.btn-primary[href*='chapter']", tocSelector = "table#chapters a", authorSelector = "h4 a"),
        SiteProfileEntity(domain = "scribblehub.com", displayName = "Scribble Hub", titleSelector = ".chapter-title, h1", bodySelector = "#chp_raw, .chp_raw", nextSelector = "a.btn-next, a[rel=next]", tocSelector = ".toc_ol a", authorSelector = ".auth_name_fic"),
        SiteProfileEntity(domain = "wuxiaworld.com", displayName = "Wuxiaworld", titleSelector = "h4, .chapter-title, h1", bodySelector = "#chapter-content, .fr-view, article", nextSelector = "a[rel=next], .next a", tocSelector = ".chapter-item a", authorSelector = ".author-name"),
        SiteProfileEntity(domain = "webnovel.com", displayName = "Webnovel", titleSelector = ".cha-tit h1, h1, h3", bodySelector = ".cha-words, .cha-content", nextSelector = "a.j_next, a[rel=next]", tocSelector = ".volume-item a", authorSelector = ".ell a"),
        SiteProfileEntity(domain = "wattpad.com", displayName = "Wattpad", titleSelector = "h1.h2, h1", bodySelector = "pre, .panel-reading, article", nextSelector = "a.next-part-link, a[rel=next]", tocSelector = ".story-parts a", authorSelector = ".author-info a"),
        SiteProfileEntity(domain = "tapas.io", displayName = "Tapas", titleSelector = ".ep-title, h1", bodySelector = ".ep-epub-content, article", nextSelector = "a.js-next-ep-btn, a[rel=next]", tocSelector = ".episode-list a", authorSelector = ".creator"),
        SiteProfileEntity(domain = "j-novel.club", displayName = "J-Novel Club", titleSelector = "h1", bodySelector = ".reader-content, article", nextSelector = "a[rel=next]", tocSelector = ".part-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "goodnovel.com", displayName = "GoodNovel", titleSelector = "h1, .chapter-title", bodySelector = ".chapter-content, .content, article", nextSelector = "a.next, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "meganovel.com", displayName = "MegaNovel", titleSelector = "h1, .chapter-title", bodySelector = ".chapter-content, .content, article", nextSelector = "a.next, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "chereads.com", displayName = "Chereads", titleSelector = "h1, .cha-tit", bodySelector = ".cha-words, .chapter-content", nextSelector = "a.next, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author"),

        // Japanese, Korean & Chinese Raw Platforms
        SiteProfileEntity(domain = "syosetu.com", displayName = "Shōsetsuka ni Narō (Syosetu)", titleSelector = "p.novel_subtitle, h1.p-novel__title, h1", bodySelector = "#novel_honbun, .p-novel__body", nextSelector = "a.c-pager__item--next, a[rel=next]", tocSelector = ".p-eplist__subtitle, .subtitle a", authorSelector = ".novel_writername a"),
        SiteProfileEntity(domain = "kakuyomu.jp", displayName = "Kakuyomu", titleSelector = ".widget-episodeTitle, h1", bodySelector = ".widget-episodeBody, article", nextSelector = "#contentMain-readNextEpisode, a[rel=next]", tocSelector = ".widget-toc-episode a", authorSelector = "#workAuthor-activityName a"),
        SiteProfileEntity(domain = "munpia.com", displayName = "Munpia", titleSelector = "h2, h1, .title", bodySelector = ".tcontent, #viewer-content, article", nextSelector = "a.next, a[rel=next]", tocSelector = ".entry-list a", authorSelector = ".member-trigger"),
        SiteProfileEntity(domain = "novelpia.com", displayName = "Novelpia", titleSelector = "h1, .cut_line_one", bodySelector = "#novel_drawing, #novel_box, .viewer-content", nextSelector = "a.next, a[rel=next]", tocSelector = ".episode_list a", authorSelector = ".writer-name"),
        SiteProfileEntity(domain = "page.kakao.com", displayName = "KakaoPage", titleSelector = "h1, .title", bodySelector = ".viewer-content, article", nextSelector = "a[rel=next]", tocSelector = ".episode-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "series.naver.com", displayName = "Naver Series", titleSelector = "h2, h1", bodySelector = "#viewer, .detail_view_content, article", nextSelector = "a[rel=next]", tocSelector = ".list_episode a", authorSelector = ".info_group a"),
        SiteProfileEntity(domain = "qidian.com", displayName = "Qidian (起点读书)", titleSelector = "h1.title, h3.j_chapterName, h1", bodySelector = ".read-content, main, article", nextSelector = "a#j_chapterNext, a[rel=next]", tocSelector = ".volume-wrap a", authorSelector = ".writer"),
        SiteProfileEntity(domain = "jjwxc.net", displayName = "Jinjiang (JJWXC)", titleSelector = "h2, h1", bodySelector = ".noveltext, #oneboolt", nextSelector = "a[href*='chapterid']", tocSelector = "#oneboolt a", authorSelector = "h2 a"),
        SiteProfileEntity(domain = "ciweimao.com", displayName = "Ciweimao (刺猬猫阅读)", titleSelector = "h1.chapter, h1", bodySelector = "#J_BookImage, .chapter, article", nextSelector = "a.next, a[rel=next]", tocSelector = ".book-chapter-list a", authorSelector = ".author a"),

        // Databases & Discovery Directories
        SiteProfileEntity(domain = "novelupdates.com", displayName = "NovelUpdates", titleSelector = ".seriestitlenu, h1", bodySelector = "#editdescription, article", nextSelector = "a.next_page", tocSelector = "#myTable a.chp-release", authorSelector = "#showauthors a"),
        SiteProfileEntity(domain = "webnovelfinder.com", displayName = "WebNovelFinder", titleSelector = "h1, .novel-title", bodySelector = ".chapter-content, .description, article", nextSelector = "a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author"),
        SiteProfileEntity(domain = "atlas.novelpedia.net", displayName = "Novelpedia Atlas", titleSelector = "h1, .title", bodySelector = ".entry-content, article", nextSelector = "a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author"),

        // Forums & Questing Sites (XenForo / Fiction.live)
        SiteProfileEntity(domain = "forum.questionablequesting.com", displayName = "Questionable Questing", titleSelector = "h1.p-title-value, h1", bodySelector = ".bbWrapper, article.message-body", nextSelector = "a.pageNav-jump--next, a[rel=next]", tocSelector = ".threadmarkList a, .bbWrapper a", authorSelector = ".username"),
        SiteProfileEntity(domain = "forums.spacebattles.com", displayName = "SpaceBattles", titleSelector = "h1.p-title-value, h1", bodySelector = ".bbWrapper, article.message-body", nextSelector = "a.pageNav-jump--next, a[rel=next]", tocSelector = ".threadmarkList a", authorSelector = ".username"),
        SiteProfileEntity(domain = "forums.sufficientvelocity.com", displayName = "Sufficient Velocity", titleSelector = "h1.p-title-value, h1", bodySelector = ".bbWrapper, article.message-body", nextSelector = "a.pageNav-jump--next, a[rel=next]", tocSelector = ".threadmarkList a", authorSelector = ".username"),
        SiteProfileEntity(domain = "fiction.live", displayName = "Fiction.live", titleSelector = "h1, .story-title", bodySelector = ".chapter-body, .story-content, article", nextSelector = "a[rel=next], .next", tocSelector = ".chapters a", authorSelector = ".author"),
        SiteProfileEntity(domain = "novelupdatesforum.com", displayName = "Novel Updates Forum", titleSelector = "h1", bodySelector = ".messageText, blockquote", nextSelector = "a.text, a[rel=next]", tocSelector = ".messageText a", authorSelector = ".username"),
        SiteProfileEntity(domain = "tthfanfic.org", displayName = "Twisting the Hellmouth", titleSelector = "h2, h1", bodySelector = "#storyinnerbody, #storytext", nextSelector = "a[href*='Story']", tocSelector = "#chapterdropdown option", authorSelector = "a[href*='Author']"),
        SiteProfileEntity(domain = "bulbagarden.net", displayName = "Bulbagarden Forums", titleSelector = "h1.p-title-value, h1", bodySelector = ".bbWrapper, article.message-body", nextSelector = "a.pageNav-jump--next", tocSelector = ".threadmarkList a", authorSelector = ".username"),
        SiteProfileEntity(domain = "thefanfictionforum.net", displayName = "The Fanfiction Forum", titleSelector = "h1.p-title-value, h1", bodySelector = ".bbWrapper, article.message-body", nextSelector = "a.pageNav-jump--next", tocSelector = ".threadmarkList a", authorSelector = ".username"),
        SiteProfileEntity(domain = "fanficparadise.com", displayName = "Fanfic Paradise", titleSelector = "h1, h2", bodySelector = ".story, #content, article", nextSelector = "a[rel=next]", tocSelector = "a[href*='chapter']", authorSelector = ".author"),

        // Fanfiction Archives
        SiteProfileEntity(domain = "archiveofourown.org", displayName = "Archive of Our Own (AO3)", titleSelector = "h2.title, h3.title, h1", bodySelector = "#chapters .userstuff, div.userstuff", nextSelector = "li.next a, a[rel=next]", tocSelector = "#selected_id option, .chapter a", authorSelector = "a[rel=author]"),
        SiteProfileEntity(domain = "fanfiction.net", displayName = "FanFiction.net", titleSelector = "#profile_top b, h1", bodySelector = "#storytext, #storytextp", nextSelector = "button[onclick*='next'], a[rel=next]", tocSelector = "#chap_select option", authorSelector = "#profile_top a[href*='/u/']"),
        SiteProfileEntity(domain = "quotev.com", displayName = "Quotev", titleSelector = "#quizTitle, h1", bodySelector = "#rescontent, .chapter-content, article", nextSelector = "a.next, a[rel=next]", tocSelector = "#chapters a", authorSelector = ".byline a"),
        SiteProfileEntity(domain = "inkitt.com", displayName = "Inkitt", titleSelector = "h1.story-title, h1", bodySelector = "#story-text, .story-content, article", nextSelector = "a.next-chapter, a[rel=next]", tocSelector = ".chapter-list a", authorSelector = ".author-name"),
    )

    fun findBestProfile(url: String, customProfiles: List<SiteProfileEntity> = emptyList()): SiteProfileEntity? {
        val host = runCatching { java.net.URI(url).host?.lowercase().orEmpty() }.getOrDefault(url.lowercase())
        if (host.isBlank()) return null
        val combined = customProfiles + allProfiles
        return combined.firstOrNull { profile ->
            val dom = profile.domain.lowercase()
            host == dom || host.endsWith(".$dom") || host.contains(dom.substringBefore('.'))
        }
    }
}
