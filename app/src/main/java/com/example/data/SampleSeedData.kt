package com.example.data

import java.time.LocalDate

object SampleSeedData {
    suspend fun seedIfNeeded(dao: LuminaDao) {
        if (dao.getAllBooksOnce().isNotEmpty()) return

        // Default Collections
        listOf(
            CollectionEntity(name = "Reading Now", sortOrder = 0),
            CollectionEntity(name = "Favorites", sortOrder = 1),
            CollectionEntity(name = "Web Novels", sortOrder = 2),
            CollectionEntity(name = "Classics", sortOrder = 3),
            CollectionEntity(name = "Private Shelf", isLocked = true, sortOrder = 4),
        ).forEach { dao.insertCollection(it) }

        // Book 1 — Literary atmospheric novel with dialogue, footnotes, and rich words for glowing TTS
        val ch1 = """
The brass lantern at Cape Veridian burned with a steady amber pulse, carving a pale corridor through the midnight fog. Elena leaned over the iron rail, counting the quiet intervals between the bell buoy's chimes.

"You missed the tide chart again, keeper," called Marcus from the stone stairwell below. His boots clicked sharply against the wet slate. "Two freighters rounded the reef before dusk."

"Then they listened to the bell," Elena replied, adjusting the Fresnel lens a fraction of a degree. "Not every vessel needs a voice shouting from the cliff."

***

Author's Note: Thank you for reading this preview chapter! Join the newsletter for updates.

---

Inside the watch-room, her leather logbook lay open beside a tin of cold tea. Across the margin, she had penciled a strange coordinate [1] discovered in her grandfather's maritime almanac. A low hum vibrated through the tower's floorboards—not the wind, nor the surf, but something rhythmic and almost melodic.

"Did you hear that?" she whispered, freezing with her hand above the wick.

Marcus stepped beside her and tilted his head toward the horizon. Far past the breakwaters, where no lighthouse stood, a second beam of warm gold answered them through the mist.

[1] Footnote: Coordinate 47°N 62°W refers to the sunken meridian shoals charted in 1894.
        """.trimIndent()

        val ch2 = """
By dawn, the fog had retreated to a silver ribbon along the waterline. Elena carried the sextant down to the boathouse, where the sea smelled of salt, tar, and pinewood.

"I checked the Admiralty register," Marcus said, tossing a folded folio onto the workbench. "There has never been a beacon on the outer shoal. Not in a hundred years."

Elena traced the faded ink line with her thumb. "Perhaps it wasn't built for ships."

She set the brass prism against the morning light. Dust motes swirled inside the shaft, illuminating a sequence of tiny engraved numerals along the rim. Every third digit matched the cadence of the lantern's pulse from the night before.
        """.trimIndent()

        val book1Id = dao.insertBook(
            BookEntity(
                title = "The Brass Meridian",
                author = "Clara Voss",
                description = "A lighthouse keeper uncovers a luminous second beacon answering her lantern across the midnight reef.",
                tags = "Mystery, Maritime, Atmospheric",
                collectionName = "Reading Now",
                seriesName = "Meridian Cycle",
                seriesIndex = 1,
                lastDownloadedChapter = 2,
                totalChapters = 2,
                lastChapterIndex = 0,
                lastParagraphIndex = 0,
                lastReadTimestamp = System.currentTimeMillis() - 1000L * 60 * 45,
                builtInCoverKey = "lighthouse",
                wordCount = (ch1 + ch2).split(Regex("\\s+")).size,
                contentHash = "sample-meridian-001",
                fileSizeBytes = 148_200L,
            )
        )

        dao.insertChapters(
            listOf(
                ChapterEntity(
                    bookId = book1Id,
                    chapterIndex = 0,
                    title = "Chapter 1: The Second Beam",
                    arcLabel = "Arc I · The Outer Reef",
                    content = ch1,
                    wordCount = ch1.split(Regex("\\s+")).size,
                    summary = "Elena and Marcus spot an uncharted golden light answering Cape Veridian's lantern through midnight fog."
                ),
                ChapterEntity(
                    bookId = book1Id,
                    chapterIndex = 1,
                    title = "Chapter 2: The Admiralty Register",
                    arcLabel = "Arc I · The Outer Reef",
                    content = ch2,
                    wordCount = ch2.split(Regex("\\s+")).size,
                    summary = "Morning reveals no recorded beacon on the outer shoal, but the brass prism hides matching engraved numerals."
                )
            )
        )

        dao.insertHighlight(
            HighlightEntity(
                bookId = book1Id,
                chapterIndex = 0,
                paragraphIndex = 2,
                selectedText = "Not every vessel needs a voice shouting from the cliff.",
                note = "Love this quiet characterization of Elena.",
                colorIndex = 0,
            )
        )

        dao.insertGlossaryEntry(
            GlossaryEntryEntity(
                bookId = book1Id,
                term = "Cape Veridian",
                role = "Location",
                description = "Coastal watchtower equipped with an antique brass Fresnel lens.",
                firstChapterIndex = 0,
                statsSummary = "Latitude 47°N · Lantern Range 18 nm",
            )
        )
        dao.insertGlossaryEntry(
            GlossaryEntryEntity(
                bookId = book1Id,
                term = "Elena",
                role = "Protagonist",
                description = "Head keeper of Cape Veridian following her grandfather's maritime journals.",
                firstChapterIndex = 0,
                statsSummary = "Perception Lv. 4 · Cartography Lv. 5",
            )
        )

        // Book 2 — Progression / Observatory Fantasy demonstrating Series + Stat Tracker + Dialogue Shift
        val b2c1 = """
The iron dome of the Aether Observatory groaned awake as the amber eclipse kissed the peak. Kael gripped the chalk astrolabe, feeling the cool resonance crawl along his knuckles.

"Threshold reached," whispered the archival chime inside his mind. "Observation Affinity has advanced from Novice to Initiate."

"About time," Kael muttered, wiping frost from his spectacles. "Three winters staring at a dead sky."

Below him, clouds spilled across the valley like poured milk. The obsidian slate of his journal glowed faintly, rewriting a star chart that hadn't aligned in four centuries.

"Are you certain you want to open the aperture?" asked Lyra from the doorway, holding a copper brazier whose embers crackled softly.

"If we leave it shut," Kael said softly, "we'll spend another century reading footnotes about someone else's sky."
        """.trimIndent()

        val book2Id = dao.insertBook(
            BookEntity(
                title = "Eclipse of the High Dome",
                author = "Henrik Lind",
                description = "On a misty peak, an apprentice astronomer wakes a dormant star-forge during a rare golden eclipse.",
                tags = "Fantasy, LitRPG, Progression",
                collectionName = "Web Novels",
                seriesName = "Star-Forge Chronicles",
                seriesIndex = 1,
                sourceUrl = "https://wtr-lab.com/example/eclipse-high-dome",
                lastDownloadedChapter = 1,
                totalChapters = 1,
                lastReadTimestamp = System.currentTimeMillis() - 1000L * 60 * 60 * 24 * 4, // Triggers "Where Was I?" card
                builtInCoverKey = "eclipse",
                wordCount = b2c1.split(Regex("\\s+")).size,
                contentHash = "sample-eclipse-002",
                fileSizeBytes = 214_900L,
            )
        )
        dao.insertChapter(
            ChapterEntity(
                bookId = book2Id,
                chapterIndex = 0,
                title = "Chapter 1: Amber Aperture",
                arcLabel = "Arc I · Winter Watch",
                content = b2c1,
                wordCount = b2c1.split(Regex("\\s+")).size,
                summary = "During a rare golden eclipse, Kael advances to Initiate affinity and prepares to open the dormant observatory dome."
            )
        )
        dao.insertGlossaryEntry(
            GlossaryEntryEntity(
                bookId = book2Id,
                term = "Kael",
                role = "Protagonist · Astronomer",
                description = "Apprentice keeper of the High Dome studying forgotten meridian charts.",
                firstChapterIndex = 0,
                statsSummary = "Level 12 · Observation: Initiate · Mana: 340/340",
            )
        )
        dao.insertGlossaryEntry(
            GlossaryEntryEntity(
                bookId = book2Id,
                term = "Lyra",
                role = "Ally · Pyromancer",
                description = "Tends the observatory braziers and protects the upper archive.",
                firstChapterIndex = 0,
                statsSummary = "Level 14 · Ember Craft: Adept",
            )
        )

        // Default Pronunciation Rules
        dao.insertPronunciationRule(
            PronunciationRuleEntity(
                pattern = "Kael",
                replacement = "Kay-el",
                isRegex = false,
                isEnabled = true,
                note = "Character name phonetic override"
            )
        )
        dao.insertPronunciationRule(
            PronunciationRuleEntity(
                pattern = "\\bFresnel\\b",
                replacement = "Fruh-nell",
                isRegex = true,
                isEnabled = true,
                note = "Optical lens pronunciation"
            )
        )

        // Default Vocab
        dao.insertVocab(
            VocabEntity(
                bookId = book1Id,
                word = "Fresnel",
                contextSentence = "Elena replied, adjusting the Fresnel lens a fraction of a degree.",
                translation = "Stepped glass lens used in lighthouses",
                targetLanguage = "English"
            )
        )

        // Built-in Site Profiles (50+ novel, raw, forum, and fanfiction sites)
        com.example.engine.SiteProfileCatalog.allProfiles.forEach { dao.insertSiteProfile(it) }

        // Default Browser Shortcuts
        listOf(
            BrowserBookmarkEntity(title = "WTR-Lab", url = "https://wtr-lab.com", isPinnedShortcut = true),
            BrowserBookmarkEntity(title = "NovelArrow", url = "https://novelarrow.com", isPinnedShortcut = true),
            BrowserBookmarkEntity(title = "Standard Ebooks", url = "https://standardebooks.org/ebooks", isPinnedShortcut = true),
            BrowserBookmarkEntity(title = "Project Gutenberg", url = "https://www.gutenberg.org", isPinnedShortcut = true),
        ).forEach { dao.insertBrowserBookmark(it) }

        // Seed 14 days of realistic reading heatmap stats so the Stats tab feels alive immediately
        val today = LocalDate.now()
        val minutesPattern = listOf(38, 22, 45, 0, 31, 52, 28, 19, 40, 35, 12, 48, 25, 34)
        minutesPattern.forEachIndexed { idx, mins ->
            if (mins > 0) {
                val dateKey = today.minusDays((minutesPattern.size - 1 - idx).toLong()).toString()
                dao.upsertStat(
                    ReadingStatEntity(
                        dateKey = dateKey,
                        readingSeconds = mins * 60L,
                        pagesTurned = mins * 2,
                        wordsRead = mins * 220
                    )
                )
            }
        }
    }
}
