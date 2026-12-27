package com.example.engine

import com.example.data.BookEntity
import com.example.data.ChapterEntity

data class Ao3TagAnalysis(
    val rating: String,
    val lengthTag: String,
    val fandoms: List<String>,
    val categories: List<String>,
    val characters: List<String>,
    val relationships: List<String>,
    val genres: List<String>,
    val tropes: List<String>,
    val warnings: List<String>,
    val inlineMetadataTags: List<String>,
    val allTags: List<String>,
)

/**
 * Archive of Our Own (AO3)-inspired offline text analyzer that inspects a book's
 * metadata and text (opening, middle, and closing samples) and assigns structured,
 * searchable tags:
 *  - Rating (General / Teen / Mature / Explicit)
 *  - Length (Drabble / One-Shot / Short / Longfic / Epic Length)
 *  - Fandom(s)
 *  - Relationships (romantic A/B and platonic A & B, preserved without splitting on '/')
 *  - Characters (from inline AO3/FFN headers, <dc:subject>, and repeated dialogue/action names)
 *  - Genre & Tone (Angst, Fluff, Hurt/Comfort, Found Family, Action, LitRPG, Cultivation, etc.)
 *  - Additional Tropes (Time Travel, Isekai, System, SI/OC, Slow Burn, Enemies to Lovers, AU, etc.)
 *  - Archive Warnings / Content notes (Graphic Violence, Major Character Death, Dark Themes)
 *  - Inline AO3/FFN header tags if present in the opening chapters
 */
object Ao3AutoTagger {

    const val MAX_TAG_LENGTH = 72
    const val MAX_ALL_TAGS = 40

    private val nonRelationshipSlashTags = setOf(
        "f/m", "m/m", "f/f", "si/oc", "oc/si", "hurt/comfort",
        "action/adventure", "crafting/alchemy", "zombies/apocalypse",
        "n/a", "w/o", "s/o", "d/s", "b/d", "sci-fi/fantasy", "boys/girls",
    )

    private val inlineHeaderBoundary = Regex(
        """(?=\s*(?:Rating|Archive\s+Warnings?|Warnings?|Category|Categories|Fandoms?|Relationships?|Pairings?|Ships?|Main\s+Characters?|Characters?|Cast|Additional\s+Tags?|Freeform\s+Tags?|Tags|Genres?|Summary|Words|Word\s+Count|Chapters|Published|Updated|Completed|Language|Collections?|Series|Stats|Status|Author|Notes?)\s*:|$)""",
        RegexOption.IGNORE_CASE
    )
    private val RATIO_REGEX = Regex("""^\d+\s*/\s*\d+$""")
    private val META_SEP_REGEX = Regex("""[,;|]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val INLINE_PAIR_REGEX = Regex("""\b([A-Z][a-zA-Z.'-]+(?:\s+[A-Z][a-zA-Z.'-]+)?)\s*(?:/|&)\s*([A-Z][a-zA-Z.'-]+(?:\s+[A-Z][a-zA-Z.'-]+)?)\b""")
    private val HE_PRONOUN_REGEX = Regex("""\b(he|him|his)\b""")
    private val SHE_PRONOUN_REGEX = Regex("""\b(she|her|hers)\b""")
    private val REL_SPLIT_REGEX = Regex("""\s*(?:/|&)\s*""")
    private val PAREN_SUFFIX_REGEX = Regex("""\s*\([^)]*\)$""")

    private val commonNonNames = setOf(
        "The", "And", "But", "For", "Nor", "Yet", "Not", "She", "Her", "Hers",
        "Him", "His", "They", "Them", "Their", "You", "Your", "Our", "Was", "Were",
        "Are", "Had", "Has", "Have", "Will", "Would", "Could", "Should", "May", "Might",
        "Must", "Did", "Does", "Just", "Only", "Even", "Still", "Also", "Then", "Than",
        "When", "Where", "What", "Which", "Who", "Whom", "Whose", "Why", "How", "This",
        "That", "These", "Those", "Here", "There", "Now", "Yes", "No", "Well", "Oh",
        "Ah", "Hey", "Wait", "Stop", "Come", "Look", "Good", "Great", "Fine", "Okay",
        "Sure", "Yeah", "Nope", "True", "False", "One", "Two", "Three", "Four", "Five",
        "First", "Second", "Third", "Last", "Next", "Other", "Another", "Some", "Many",
        "More", "Most", "All", "Both", "Each", "Every", "Someone", "Anyone", "Everyone",
        "Nobody", "Nothing", "Something", "Anything", "Everything", "Chapter", "Prologue",
        "Epilogue", "Part", "Book", "Volume", "Story", "Title", "Author", "Summary",
        "Rating", "Fandom", "Relationship", "Relationships", "Character", "Characters",
        "Tags", "Warnings", "Warning", "Category", "Genre", "Words", "System", "Status",
        "Skill", "Level", "Quest", "Master", "Lord", "Lady", "King", "Queen", "Prince",
        "Princess", "Duke", "Sir", "Madam", "Miss", "Captain", "General", "Commander",
        "Professor", "Doctor", "Elder", "Grandpa", "Grandma", "Mother", "Father", "Brother",
        "Sister", "Uncle", "Aunt", "Mom", "Dad", "Monday", "Tuesday", "Wednesday",
        "Thursday", "Friday", "Saturday", "Sunday", "January", "February", "March",
        "April", "June", "July", "August", "September", "October", "November", "December",
        "God", "Gods", "Devil", "Demon", "Dragon", "English", "Japanese", "Korean",
        "Chinese", "American", "British", "French", "German", "Spanish", "Magic", "Mana",
        "Shadow", "Dark", "Light", "Fire", "Water", "Earth", "Wind", "Heaven", "Hell",
        "World", "City", "Town", "School", "Academy", "Guild", "House", "Castle", "Tower",
        "Forest", "Mountain", "River", "Ocean", "Sea", "North", "South", "East", "West",
        "New", "Old", "Big", "Small", "Long", "Short", "High", "Low", "Red", "Blue",
        "Green", "Black", "White", "Gold", "Silver", "Gray", "Grey", "Because", "Though",
        "Although", "While", "Before", "After", "Until", "Since", "Without", "Within",
        "Through", "During", "Against", "Between", "Among", "Maybe", "Perhaps", "Suddenly",
        "Slowly", "Quickly", "Quietly", "Softly", "Finally", "Already", "Again", "Never",
        "Always", "Sometimes", "Often", "Very", "Really", "Actually", "Literally", "Seriously",
        "Unfortunately", "Fortunately", "Meanwhile", "However", "Instead", "Otherwise",
        "Anyway", "Besides", "Instead", "Someone", "Voice", "Man", "Woman", "Boy", "Girl",
        "Child", "Guy", "Kid", "Friend", "Enemy", "Stranger", "Guard", "Soldier", "Knight",
    )

    private val characterActionVerbs =
        "said|asked|replied|whispered|muttered|shouted|yelled|sighed|smiled|grinned|frowned|nodded|laughed|chuckled|thought|stared|looked|turned|walked|ran|stood|sat|grabbed|held|told|knew|felt|saw|heard|called|watched|answered|snorted|blinked|shrugged|leaned|stepped|glanced|added|continued|exclaimed|groaned|scoffed|demanded|protested|insisted|interrupted|breathed|gasped|cried|sobbed"

    private val NAME_BEFORE_VERB_REGEX = Regex("""\b([A-Z][a-z]{2,18}(?:\s+[A-Z][a-z]{2,18})?)\s+(?:$characterActionVerbs)\b""")
    private val VERB_BEFORE_NAME_REGEX = Regex("""\b(?:said|asked|replied|whispered|muttered|shouted|called|answered)\s+([A-Z][a-z]{2,18}(?:\s+[A-Z][a-z]{2,18})?)\b""")
    private val HEADER_REGEX = Regex(
        """\b(Relationships?|Pairings?|Ships?|Main\s+Characters?|Characters?|Cast|Fandoms?|Additional\s+Tags?|Freeform\s+Tags?|Tags|Genres?|Archive\s+Warnings?|Warnings?|Rating|Category|Categories)\s*:\s*([^\n\r]{1,600})""",
        RegexOption.IGNORE_CASE
    )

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

    private class CompiledFandomMatcher(
        val fandom: String,
        val shortRegexes: List<Regex>,
        val longKeywords: List<String>,
    )

    private val compiledFandomMatchers: List<CompiledFandomMatcher> by lazy {
        fandomSignatures.map { (fandom, kws) ->
            val short = mutableListOf<Regex>()
            val long = mutableListOf<String>()
            for (kw in kws) {
                if (kw.length <= 4) {
                    short.add(Regex("""\b${Regex.escape(kw)}\b"""))
                } else {
                    long.add(kw)
                }
            }
            CompiledFandomMatcher(fandom, short, long)
        }
    }

    /**
     * Returns true if a tag represents a character relationship (romantic `A/B` or platonic `A & B`),
     * excluding broad category or trope slash labels like `F/M` or `Hurt/Comfort`.
     */
    fun isRelationshipTag(rawTag: String): Boolean {
        val tag = rawTag.trim()
        if (tag.length < 5) return false
        val lower = tag.lowercase()
        if (lower in nonRelationshipSlashTags) return false
        // Exclude simple numeric ratios like "1/2" or "12/24" or URLs
        if (lower.contains("http") || RATIO_REGEX.matches(lower)) return false

        val hasSlashShip = tag.contains("/") && tag.split("/").let { parts ->
            parts.size in 2..4 && parts.all { p ->
                val t = p.trim()
                t.length >= 2 && t.any { it.isLetter() }
            }
        }
        val hasPlatonicShip = tag.contains(" & ") && tag.split(" & ").let { parts ->
            parts.size in 2..4 && parts.all { p ->
                val t = p.trim()
                t.length >= 2 && t.any { it.isLetter() }
            }
        }
        if (hasSlashShip) {
            val parts = tag.split("/").map { it.trim() }
            // Filter out generic genre/trope slash phrases unless capitalized like names
            val bothHaveUpper = parts.all { it.firstOrNull()?.isUpperCase() == true }
            if (bothHaveUpper && parts.none { it.equals("au", true) || it.equals("oc", true) && parts.size == 2 && lower == "si/oc" }) {
                return true
            }
        }
        return hasPlatonicShip
    }

    /**
     * Splits a metadata tag value on commas/semicolons/pipes while preserving `/` inside
     * AO3 relationship tags (e.g. `Harry Potter/Hermione Granger`) and `&` inside platonic tags.
     */
    fun splitMetadataValues(raw: String, maxLen: Int = MAX_TAG_LENGTH): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(META_SEP_REGEX)
            .map { cleanMetadataTag(it, maxLen) }
            .filter { it.isNotBlank() }
    }

    fun cleanMetadataTag(raw: String, maxLen: Int = MAX_TAG_LENGTH): String {
        val cleaned = raw
            .replace(WHITESPACE_REGEX, " ")
            .trim()
            .trim('.', ':', '-', '"', '\'')
        if (cleaned.length < 2) return ""
        if (cleaned.equals("none", true) || cleaned.equals("n/a", true) || cleaned.equals("unknown", true)) return ""
        if (cleaned.contains("http", ignoreCase = true)) return ""
        return if (cleaned.length <= maxLen) cleaned else cleaned.take(maxLen).trimEnd()
    }

    fun analyzeAndTag(book: BookEntity, chapters: List<ChapterEntity>): Ao3TagAnalysis {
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
        val bodySampleBuilder = StringBuilder()
        indicesToSample.forEach { idx ->
            val ch = chapters[idx]
            sampleBuilder.append(' ').append(ch.title).append(' ')
            val slice = ch.content.take(8000)
            sampleBuilder.append(slice)
            bodySampleBuilder.append(' ').append(slice)
        }

        val combined = sampleBuilder.toString()
        val lower = combined.lowercase()
        val bodySample = bodySampleBuilder.toString()
        val totalWords = chapters.sumOf { it.wordCount }.takeIf { it > 0 } ?: book.wordCount

        // 1. Inline AO3 / FFN header tags inside metadata/description and opening chapters
        val inlineTags = linkedSetOf<String>()
        val relationships = linkedSetOf<String>()
        val characters = linkedSetOf<String>()

        // Existing saved tags may already contain relationships or characters
        splitMetadataValues(book.tags).forEach { tag ->
            if (isRelationshipTag(tag)) {
                addIfMissing(relationships, tag)
            }
        }

        val headerSources = buildList {
            if (book.description.isNotBlank()) add(book.description)
            if (chapters.isNotEmpty()) add(chapters.first().content.take(6000))
            if (chapters.size > 1) add(chapters[1].content.take(2500))
        }

        headerSources.forEach { source ->
            HEADER_REGEX.findAll(source).forEach { m ->
                val rawLabel = m.groupValues[1].lowercase().replace(WHITESPACE_REGEX, " ")
                // Trim at the next metadata label if newlines were collapsed
                val valueSlice = m.groupValues[2].split(inlineHeaderBoundary, limit = 2).firstOrNull().orEmpty()
                val items = splitMetadataValues(valueSlice).take(20)
                when {
                    rawLabel.startsWith("relationship") || rawLabel.startsWith("pairing") || rawLabel.startsWith("ship") -> {
                        items.forEach { item ->
                            addIfMissing(relationships, item)
                            addIfMissing(inlineTags, item)
                            // Also extract individual character names from A/B or A & B ships
                            extractNamesFromRelationship(item).forEach { charName ->
                                addIfMissing(characters, charName)
                            }
                        }
                    }
                    rawLabel.startsWith("character") || rawLabel.startsWith("main character") || rawLabel == "cast" -> {
                        items.forEach { item ->
                            addIfMissing(characters, item)
                            addIfMissing(inlineTags, item)
                        }
                    }
                    else -> {
                        items.forEach { item ->
                            if (isRelationshipTag(item)) addIfMissing(relationships, item)
                            addIfMissing(inlineTags, item)
                        }
                    }
                }
            }
        }

        // Also detect explicit relationship tags formatted as "Name A/Name B" or "Name A & Name B" in description
        if (book.description.isNotBlank()) {
            INLINE_PAIR_REGEX.findAll(book.description).forEach { m ->
                val left = m.groupValues[1].trim()
                val right = m.groupValues[2].trim()
                if (left.split(' ').first() !in commonNonNames && right.split(' ').first() !in commonNonNames) {
                    val sep = if (m.value.contains('&')) " & " else "/"
                    val pair = "$left$sep$right"
                    if (isRelationshipTag(pair)) {
                        addIfMissing(relationships, pair)
                        addIfMissing(characters, left)
                        addIfMissing(characters, right)
                    }
                }
            }
        }

        // Fallback/supplement: detect prominent character names from dialogue & action verbs in story text
        if (characters.size < 6 && bodySample.isNotBlank()) {
            detectProminentCharacters(bodySample, maxCount = 8 - characters.size).forEach { name ->
                addIfMissing(characters, name)
            }
        }

        // 2. Detect Fandom(s)
        val fandoms = mutableListOf<String>()
        for (matcher in compiledFandomMatchers) {
            val shortHits = matcher.shortRegexes.count { it.containsMatchIn(lower) }
            val longHits = matcher.longKeywords.count { lower.contains(it) }
            val hits = shortHits + longHits
            if (hits >= 2 || (hits == 1 && matcher.longKeywords.any { it.length > 7 && lower.contains(it) })) {
                fandoms.add(matcher.fandom)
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
        if (romanceSignal >= 2 || relationships.any { it.contains('/') }) {
            val hasHe = HE_PRONOUN_REGEX.findAll(lower).count()
            val hasShe = SHE_PRONOUN_REGEX.findAll(lower).count()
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

        // Assemble final deduplicated AO3-style tag list, preserving existing tags, relationships & characters
        val finalTags = linkedSetOf<String>()
        splitMetadataValues(book.tags).forEach { addIfMissing(finalTags, it) }
        inlineTags.forEach { addIfMissing(finalTags, it) }
        relationships.forEach { addIfMissing(finalTags, it) }
        characters.forEach { addIfMissing(finalTags, it) }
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
            characters = characters.toList(),
            relationships = relationships.toList(),
            genres = genres,
            tropes = tropes,
            warnings = warnings,
            inlineMetadataTags = inlineTags.toList(),
            allTags = finalTags.toList().take(MAX_ALL_TAGS)
        )
    }

    fun extractNamesFromRelationship(relationshipTag: String): List<String> {
        val parts = relationshipTag.split(REL_SPLIT_REGEX)
        return parts.mapNotNull { raw ->
            val clean = raw.replace(PAREN_SUFFIX_REGEX, "").trim()
            if (clean.length in 2..40 && clean.any { it.isLetter() } && !clean.equals("reader", true) && !clean.equals("oc", true)) {
                clean
            } else null
        }
    }

    private fun detectProminentCharacters(sampleText: String, maxCount: Int): List<String> {
        if (maxCount <= 0) return emptyList()
        val counts = linkedMapOf<String, Int>()

        fun record(raw: String) {
            val cleaned = raw.trim()
            val tokens = cleaned.split(' ')
            if (tokens.any { it in commonNonNames }) return
            if (cleaned.length < 3) return
            counts[cleaned] = (counts[cleaned] ?: 0) + 1
        }

        NAME_BEFORE_VERB_REGEX.findAll(sampleText).forEach { record(it.groupValues[1]) }
        VERB_BEFORE_NAME_REGEX.findAll(sampleText).forEach { record(it.groupValues[1]) }

        // Require at least 2 dialogue/action mentions to avoid one-off capitalized noise
        return counts.entries
            .filter { it.value >= 2 }
            .sortedByDescending { it.value }
            .map { it.key }
            .take(maxCount)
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
