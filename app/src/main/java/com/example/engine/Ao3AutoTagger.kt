package com.example.engine

import com.example.data.BookEntity
import com.example.data.ChapterEntity

data class Ao3TagAnalysis(
    val rating: String,
    val lengthTag: String,
    val fandoms: List<String>,
    val categories: List<String>,
    val genres: List<String>,
    val tropes: List<String>,
    val warnings: List<String>,
    val inlineMetadataTags: List<String>,
    val allTags: List<String>,
)

/**
 * Archive of Our Own (AO3)-inspired offline text analyzer that inspects a newly added
 * book's text (opening, middle, and closing samples) and assigns structured, searchable tags:
 *  - Rating (General / Teen / Mature / Explicit)
 *  - Length (Drabble / One-Shot / Short / Longfic / Epic Length)
 *  - Fandom(s) (reuses & expands curated fandom signatures)
 *  - Genre & Tone (Angst, Fluff, Hurt/Comfort, Found Family, Action, LitRPG, Cultivation, etc.)
 *  - Additional Tropes (Time Travel, Isekai, System, SI/OC, Slow Burn, Enemies to Lovers, AU, etc.)
 *  - Archive Warnings / Content notes (Graphic Violence, Major Character Death, Dark Themes)
 *  - Inline AO3/FFN header tags if present in the opening chapters
 */
object Ao3AutoTagger {

    private val genreRules: List<Pair<String, List<String>>> = listOf(
        "Action/Adventure" to listOf("sword", "battle", "combat", "attacked", "fought", "explosion", "warrior", "ambush", "sprint", "quest", "expedition"),
        "Fantasy" to listOf("magic", "mana", "spell", "mage", "wizard", "sorcerer", "elf", "dwarf", "kingdom", "enchanted", "rune", "grimoire"),
        "LitRPG" to listOf("level up", "status window", "stat screen", "hp:", "mp:", "skill acquired", "experience points", "exp ", "class:", "attributes", "inventory", "gained a level"),
        "Cultivation" to listOf("qi ", "dantian", "meridians", "cultivat", "dao ", "sect", "elder", "immortal", "tribulation", "spirit stone", "foundation establishment", "nascent soul"),
        "Progression Fantasy" to listOf("rank up", "tier ", "breakthrough", "core ", "mana core", "ascend", "power scaling", "advancement", "aura", "affinity"),
        "Sci-Fi" to listOf("spaceship", "starship", "galaxy", "orbit", "laser", "plasma", "android", "cybernetic", "ai ", "quantum", "warp", "starport", "colony"),
        "Mystery" to listOf("detective", "clue", "investigation", "murder", "suspect", "evidence", "alibi", "mystery", "interrogate", "crime scene"),
        "Horror" to listOf("terrified", "nightmare", "eldritch", "corpse", "creeping dread", "screaming", "bloodstained", "haunted", "grotesque", "whispering shadow"),
        "Romance" to listOf("kissed", "blushed", "heartbeat", "confession", "in love", "caressed", "affection", "embrace", "lips", "darling", "date night"),
        "Comedy" to listOf("laughed", "hilarious", "snorted", "deadpan", "sarcasm", "ridiculous", "chuckled", "grinning", "prank", "awkward silence"),
        "Angst" to listOf("grief", "sobbing", "broken", "despair", "shattered", "worthless", "guilt", "haunted by", "regret", "empty inside", "tears streamed"),
        "Hurt/Comfort" to listOf("it's okay", "held him", "held her", "bandaged", "trembling", "safe now", "you're not alone", "reassured", "whispered softly", "comforted"),
        "Fluff" to listOf("cozy", "warm smile", "snuggled", "cuddled", "giggled", "sunlight", "tea", "bake", "softly smiled", "happy laugh", "peaceful morning"),
        "Found Family" to listOf("our family", "home with them", "belonged here", "adopted", "big brother", "little sister", "crew", "my pack", "protect them all"),
        "Slice of Life" to listOf("breakfast", "grocery", "cafe", "bakery", "school day", "homework", "afternoon", "neighbors", "garden", "everyday"),
        "Political Intrigue" to listOf("council", "noble", "duchy", "throne", "treaty", "court", "faction", "diplomacy", "senate", "lord ", "succession", "heir"),
        "Drama" to listOf("argued", "shouted", "tension", "betrayal", "confrontation", "secret", "truth came out", "stormed out"),
    )

    private val tropeRules: List<Pair<String, List<String>>> = listOf(
        "Time Travel" to listOf("time travel", "back in time", "future self", "timeline", "ten years ago", "rewound", "went back to when"),
        "Time Loop" to listOf("time loop", "reset", "same day again", "died and woke up", "groundhog", "cycle repeated"),
        "Isekai" to listOf("another world", "summoned hero", "isekai", "transported to", "truck-kun", "foreign world", "world of"),
        "Reincarnation" to listOf("reincarnat", "past life", "previous life", "new body", "transmigrat", "second chance at life", "reborn as"),
        "System" to listOf("[system", "system:", "system notification", "ding!", "daily quest", "system shop", "reward:", "penalty:"),
        "Fix-It" to listOf("save them all", "canon", "change the future", "won't let them die", "prevent the", "fix it", "butterfly effect"),
        "SI/OC" to listOf("self-insert", "original character", "knew the plot", "foreknowledge", "read the book", "watched the show", "in this fic"),
        "Magic Academy" to listOf("academy", "headmaster", "dormitory", "entrance exam", "first year", "professor", "tuition", "classmates"),
        "Enemies to Lovers" to listOf("hated him", "hated her", "rival", "sworn enemy", "shouldn't want", "enemy", "truce"),
        "Slow Burn" to listOf("weeks passed", "months later", "lingering gaze", "almost kissed", "pining", "oblivious"),
        "Secret Identity" to listOf("secret identity", "mask", "disguise", "civilian", "alter ego", "no one could know"),
        "Kingdom Building" to listOf("village", "taxes", "infrastructure", "population", "territory", "settlement", "fortress", "economy", "citizens"),
        "OP Protagonist" to listOf("overpowered", "effortlessly", "instantly defeated", "single strike", "absolute power", "unstoppable", "godlike"),
        "Revenge" to listOf("revenge", "vengeance", "pay for what", "avenge", "destroyed my", "make them suffer"),
        "Redemption" to listOf("redeem", "forgive me", "make amends", "atonement", "better person", "past mistakes"),
        "Dungeons" to listOf("dungeon", "boss room", "floor boss", "loot", "raid", "gate ", "goblin", "adventurers' guild"),
        "Dragons" to listOf("dragon", "scales", "wyvern", "hoard", "draconic", "wingspan"),
        "Vampires" to listOf("vampire", "fangs", "bloodlust", "immortal", "coffin", "coven"),
        "Zombies/Apocalypse" to listOf("zombie", "undead", "infected", "apocalypse", "scaveng", "bunker", "ration", "survivor"),
        "Mecha" to listOf("mecha", "cockpit", "piloting", "exo-suit", "gundam", "reactor", "hull"),
        "Crafting/Alchemy" to listOf("forge", "anvil", "blacksmith", "potion", "alchemy", "elixir", "brew", "recipe", "enchanting"),
        "Soulmates" to listOf("soulmate", "soulmark", "bond", "red string", "fated"),
        "Alternate Universe" to listOf("alternate universe", "au ", "no powers", "modern au", "coffee shop"),
        "Crossover" to listOf("crossover", "multiverse", "wrong universe", "dimensional rift"),
        "WIP" to listOf("to be continued", "work in progress", "next chapter soon", "tbc"),
        "Complete" to listOf("the end.", "epilogue", "author's final note", "thank you for reading this story"),
    )

    private val warningKeywords: List<Pair<String, List<String>>> = listOf(
        "Graphic Violence" to listOf("decapitat", "disembowel", "gore", "mutilat", "arterial", "entrails", "torture", "bloodbath", "shattered bones"),
        "Major Character Death" to listOf("funeral", "cemetery", "buried him", "buried her", "cold body", "stopped breathing", "last breath", "flatlined", "in loving memory"),
        "Dark Themes" to listOf("trauma", "ptsd", "abuse", "captive", "slavery", "despair", "manipulation", "murdered"),
    )

    private val matureWords = listOf("blood", "killed", "corpse", "bastard", "damn", "hell", "curse", "shit", "fuck", "bitch", "murder", "torture", "wound", "drunk")
    private val explicitWords = listOf("explicit", "nsfw", "smut", "moaned", "undressed", "naked", "climax", "thrusting", "aroused")

    private val fandomSignatures: List<Pair<String, List<String>>> = listOf(
        "Harry Potter" to listOf("harry potter", "hogwarts", "dumbledore", "voldemort", "hermione granger", "draco malfoy", "slytherin", "gryffindor", "marauders", "severus snape", "azkaban"),
        "Naruto" to listOf("naruto", "konoha", "konohagakure", "sharingan", "uchiha", "uzumaki", "hokage", "akatsuki", "kyuubi", "kurama", "kakashi", "sasuke"),
        "Worm" to listOf("worm", "parahumans", "taylor hebert", "brockton bay", "skitter", "endbringer", "protectorate", "undersiders", "earth bet"),
        "Percy Jackson" to listOf("percy jackson", "camp half-blood", "olympians", "annabeth chase", "poseidon", "demigod", "camp jupiter", "nico di angelo"),
        "My Hero Academia" to listOf("my hero academia", "boku no hero", "izuku midoriya", "deku", "bakugou", "bakugo", "all might", "u.a. high", "quirk", "todoroki"),
        "One Piece" to listOf("one piece", "monkey d. luffy", "straw hat", "grand line", "devil fruit", "roronoa zoro", "marineford", "haki", "yonko"),
        "Bleach" to listOf("bleach", "ichigo kurosaki", "soul society", "zanpakuto", "shinigami", "espada", "aizen", "seireitei", "bankai"),
        "Jujutsu Kaisen" to listOf("jujutsu kaisen", "satoru gojo", "yuji itadori", "sukuna", "megumi fushiguro", "cursed energy", "domain expansion"),
        "Attack on Titan" to listOf("attack on titan", "shingeki no kyojin", "eren yeager", "levi ackerman", "survey corps", "mikasa", "paradis"),
        "Demon Slayer" to listOf("demon slayer", "kimetsu no yaiba", "tanjiro", "nezuko", "hashira", "muzan", "nichirin"),
        "Dragon Ball" to listOf("dragon ball", "goku", "vegeta", "saiyan", "super saiyan", "kamehameha", "frieza", "namek"),
        "Hunter x Hunter" to listOf("hunter x hunter", "gon freecss", "killua", "phantom troupe", "hisoka", "kurapika"),
        "Fullmetal Alchemist" to listOf("fullmetal alchemist", "edward elric", "amestris", "roy mustang", "homunculus"),
        "Fate" to listOf("fate/stay night", "fate/grand order", "fate/zero", "chaldea", "holy grail war", "shirou emiya", "rin tohsaka", "artoria", "noble phantasm"),
        "Re:Zero" to listOf("re:zero", "subaru natsuki", "emilia", "lugnica", "return by death"),
        "Overlord" to listOf("overlord", "ainz ooal gown", "nazarick", "momonga", "albedo", "demiurge"),
        "Star Wars" to listOf("star wars", "jedi", "sith", "lightsaber", "darth vader", "luke skywalker", "obi-wan", "mandalorian", "clone wars", "coruscant", "tatooine"),
        "Marvel" to listOf("marvel", "avengers", "tony stark", "iron man", "peter parker", "spider-man", "x-men", "wolverine", "loki", "hydra", "s.h.i.e.l.d."),
        "DC" to listOf("dc universe", "batman", "bruce wayne", "gotham", "superman", "clark kent", "justice league", "nightwing", "jason todd", "red hood", "wonder woman"),
        "Lord of the Rings" to listOf("lord of the rings", "middle-earth", "tolkien", "frodo", "aragorn", "gandalf", "mordor", "hobbit", "silmarillion", "rivendell"),
        "A Song of Ice and Fire" to listOf("game of thrones", "asoiaf", "song of ice and fire", "westeros", "winterfell", "jon snow", "daenerys", "targaryen", "lannister"),
        "Witcher" to listOf("the witcher", "geralt of rivia", "kaer morhen", "ciri", "yennefer", "nilfgaard", "temeria"),
        "Pokemon" to listOf("pokemon", "pokémon", "ash ketchum", "pikachu", "kanto", "johto", "hoenn", "sinnoh", "pokeball"),
        "RWBY" to listOf("rwby", "ruby rose", "weiss schnee", "beacon academy", "remnant", "semblance", "grimm", "jaune arc"),
        "Elden Ring" to listOf("elden ring", "tarnished", "lands between", "melina", "ranni", "malenia", "erdtree"),
        "Skyrim" to listOf("skyrim", "elder scrolls", "dragonborn", "dovahkiin", "whiterun", "tamriel", "daedric"),
        "Fallout" to listOf("fallout", "wasteland", "vault-tec", "pip-boy", "new vegas", "brotherhood of steel"),
        "Mass Effect" to listOf("mass effect", "commander shepard", "normandy", "citadel", "reapers", "turian", "asari", "krogan"),
        "Cyberpunk" to listOf("cyberpunk 2077", "edgerunners", "night city", "arasaka", "netrunner", "sandevistan"),
        "Genshin Impact" to listOf("genshin impact", "teyvat", "mondstadt", "liyue", "inazuma", "fontaine", "archon"),
        "Honkai: Star Rail" to listOf("honkai", "star rail", "astral express", "stellaron"),
        "Twilight" to listOf("twilight", "bella swan", "edward cullen", "volturi", "jacob black"),
        "Sherlock" to listOf("sherlock holmes", "baker street", "john watson", "moriarty"),
        "Supernatural" to listOf("supernatural", "sam winchester", "dean winchester", "castiel", "impala"),
        "Doctor Who" to listOf("doctor who", "tardis", "gallifrey", "time lord", "dalek"),
        "Lord of the Mysteries" to listOf("lord of the mysteries", "klein moretti", "beyonder", "tarot club", "the fool", "backlund", "tingen"),
        "Reverend Insanity" to listOf("reverend insanity", "fang yuan", "gu master", "spring autumn cicada", "gu world"),
        "Shadow Slave" to listOf("shadow slave", "sunless", "nephis", "nightmare spell", "forgotten shore"),
        "Solo Leveling" to listOf("solo leveling", "sung jinwoo", "jin-woo", "shadow monarch", "s-rank hunter"),
        "Cradle" to listOf("wei shi lindon", "yerin", "eithan", "sacred valley", "madra"),
        "The Wandering Inn" to listOf("wandering inn", "erin solstice", "liscor", "ryoka"),
        "Omniscient Reader" to listOf("omniscient reader", "kim dokja", "yoo joonghyuk", "star stream"),
        "Classroom of the Elite" to listOf("classroom of the elite", "ayanokouji", "ayanokoji", "horikita"),
        "Mushoku Tensei" to listOf("mushoku tensei", "rudeus greyrat"),
        "Sword Art Online" to listOf("sword art online", "kirito", "asuna", "aincrad"),
        "Teen Wolf" to listOf("teen wolf", "stiles stilinski", "beacon hills", "scott mccall", "derek hale"),
        "Buffy" to listOf("buffy the vampire slayer", "sunnydale", "scooby gang", "angelus"),
        "Stranger Things" to listOf("stranger things", "hawkins", "upside down", "demogorgon"),
    )

    fun analyzeAndTag(book: BookEntity, chapters: List<ChapterEntity>): Ao3TagAnalysis {
        // Sample opening, middle, and ending text so tagging reflects the entire work
        val sampleBuilder = StringBuilder()
        sampleBuilder.append(book.title).append(' ')
        sampleBuilder.append(book.author).append(' ')
        sampleBuilder.append(book.description).append(' ')
        sampleBuilder.append(book.tags).append(' ')

        val indicesToSample = linkedSetOf<Int>()
        if (chapters.isNotEmpty()) {
            indicesToSample.add(0)
            if (chapters.size > 1) indicesToSample.add(1)
            if (chapters.size > 2) indicesToSample.add(chapters.size / 2)
            if (chapters.size > 3) indicesToSample.add(chapters.lastIndex)
        }
        indicesToSample.forEach { idx ->
            sampleBuilder.append(' ').append(chapters[idx].title).append(' ')
            sampleBuilder.append(chapters[idx].content.take(6500))
        }

        val combined = sampleBuilder.toString()
        val lower = combined.lowercase()
        val totalWords = chapters.sumOf { it.wordCount }.takeIf { it > 0 } ?: book.wordCount

        // 1. Inline AO3 / FFN header tags inside the first chapter
        val inlineTags = linkedSetOf<String>()
        if (chapters.isNotEmpty()) {
            val head = chapters.first().content.take(4000)
            val labels = listOf("Fandom", "Fandoms", "Additional Tags", "Freeform Tags", "Tags", "Relationship", "Relationships", "Characters", "Genre", "Genres", "Warning", "Warnings", "Rating", "Category")
            labels.forEach { lbl ->
                val regex = Regex("""\b$lbl\s*:\s*([^\n\r]+)""", RegexOption.IGNORE_CASE)
                regex.findAll(head).forEach { m ->
                    m.groupValues[1].split(Regex("""[,;|/]+""")).forEach { raw ->
                        val cleaned = raw.trim().take(34)
                        if (cleaned.length in 2..34 && !cleaned.equals("none", true) && !cleaned.equals("n/a", true)) {
                            inlineTags.add(cleaned)
                        }
                    }
                }
            }
        }

        // 2. Detect Fandom(s)
        val fandoms = mutableListOf<String>()
        for ((fandom, kws) in fandomSignatures) {
            val hits = kws.count { kw ->
                if (kw.length <= 4) Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(lower)
                else lower.contains(kw)
            }
            if (hits >= 2 || (hits == 1 && kws.any { it.length > 7 && lower.contains(it) })) {
                fandoms.add(fandom)
                if (fandoms.size >= 3) break
            }
        }

        // 3. Rating (AO3 style)
        val explicitHits = explicitWords.count { lower.contains(it) }
        val matureHits = matureWords.count { lower.contains(it) }
        val rating = when {
            explicitHits >= 3 -> "Explicit"
            matureHits >= 6 || explicitHits >= 1 -> "Mature"
            matureHits >= 2 -> "Teen And Up"
            else -> "General Audiences"
        }

        // 4. Length tag
        val lengthTag = when {
            totalWords in 1..1500 -> "Drabble"
            totalWords in 1501..7500 -> "One-Shot"
            totalWords in 7501..35000 -> "Short Fic"
            totalWords in 35001..120000 -> "Longfic"
            totalWords > 120000 -> "Epic Length"
            else -> ""
        }

        // 5. Relationship Category (Gen vs Romance cues)
        val categories = mutableListOf<String>()
        val romanceSignal = listOf("kissed", "in love", "boyfriend", "girlfriend", "husband", "wife", "confessed", "blushed").count { lower.contains(it) }
        if (romanceSignal >= 2) {
            val hasHe = Regex("""\b(he|him|his)\b""").findAll(lower).count()
            val hasShe = Regex("""\b(she|her|hers)\b""").findAll(lower).count()
            if (hasHe > 8 && hasShe > 8) categories.add("F/M")
            else if (hasHe > hasShe * 3 && hasHe > 12) categories.add("M/M")
            else if (hasShe > hasHe * 3 && hasShe > 12) categories.add("F/F")
            else categories.add("Multi")
        } else {
            categories.add("Gen")
        }

        // 6. Genre & Tone
        val genres = scoreRules(lower, genreRules, minHits = 2, maxResults = 4)

        // 7. Tropes & Freeform Tags
        val tropes = scoreRules(lower, tropeRules, minHits = 2, maxResults = 5)

        // 8. Content Warnings
        val warnings = scoreRules(lower, warningKeywords, minHits = 2, maxResults = 2)

        // Assemble final deduplicated AO3-style tag list
        val finalTags = linkedSetOf<String>()
        // Keep existing user tags first
        book.tags.split(',').map { it.trim() }.filter { it.isNotBlank() }.forEach { finalTags.add(it) }
        inlineTags.take(6).forEach { addIfMissing(finalTags, it) }
        fandoms.forEach { addIfMissing(finalTags, it) }
        addIfMissing(finalTags, rating)
        if (lengthTag.isNotBlank()) addIfMissing(finalTags, lengthTag)
        categories.forEach { addIfMissing(finalTags, it) }
        genres.forEach { addIfMissing(finalTags, it) }
        tropes.forEach { addIfMissing(finalTags, it) }
        warnings.forEach { addIfMissing(finalTags, it) }

        return Ao3TagAnalysis(
            rating = rating,
            lengthTag = lengthTag,
            fandoms = fandoms,
            categories = categories,
            genres = genres,
            tropes = tropes,
            warnings = warnings,
            inlineMetadataTags = inlineTags.toList(),
            allTags = finalTags.toList().take(18)
        )
    }

    private fun scoreRules(
        lowerText: String,
        rules: List<Pair<String, List<String>>>,
        minHits: Int,
        maxResults: Int,
    ): List<String> {
        return rules.mapNotNull { (tag, kws) ->
            val score = kws.count { kw -> lowerText.contains(kw) }
            if (score >= minHits) tag to score else null
        }
            .sortedByDescending { it.second }
            .take(maxResults)
            .map { it.first }
    }

    private fun addIfMissing(set: LinkedHashSet<String>, tag: String) {
        val clean = tag.trim()
        if (clean.isBlank()) return
        if (set.none { it.equals(clean, ignoreCase = true) }) {
            set.add(clean)
        }
    }
}
