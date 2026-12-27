package com.example.ui.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.CollectionEntity
import com.example.data.ReaderSettings
import com.example.engine.BookMetaStore
import com.example.engine.BookReadingStatus
import com.example.engine.DeviceLibraryScanner
import com.example.ui.LuminaViewModel
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs
import kotlin.math.min

private enum class SearchScope(val label: String) {
    ALL("All"),
    TITLES("Titles"),
    AUTHORS("Authors"),
    TAGS("Tags"),
    CHAPTERS("Inside Text"),
}

private enum class SuggestionKind(val label: String, val icon: ImageVector) {
    HISTORY("Recent", Icons.Rounded.History),
    TITLE("Story", Icons.Rounded.Book),
    AUTHOR("Author", Icons.Rounded.Person),
    SERIES("Series", Icons.Rounded.CollectionsBookmark),
    TAG("Tag", Icons.Rounded.Tag),
    COLLECTION("Shelf", Icons.Rounded.Folder),
}

private val EXACT_PHRASE_REGEX = Regex("\"([^\"]+)\"")
private val SEARCH_WS_REGEX = Regex("\\s+")
private val WORD_SPLIT_REGEX = Regex("""[\s\-_:,/]+""")

private data class IndexedSearchBook(
    val book: BookEntity,
    val titleLower: String,
    val authorLower: String,
    val seriesLower: String,
    val tagsLower: String,
    val colLower: String,
    val statusLower: String,
    val progressPct: Int,
    val haystack: String,
)

private data class AutofillSuggestion(
    val display: String,
    val fillQuery: String,
    val subtitle: String,
    val kind: SuggestionKind,
    val score: Int,
    val bookId: Long? = null,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    books: List<BookEntity>,
    collections: List<CollectionEntity>,
    settings: ReaderSettings,
    unlockedHiddenShelf: Boolean,
    viewModel: LuminaViewModel,
    onOpenBook: (Long) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var scopeFilter by remember { mutableStateOf(SearchScope.ALL) }
    var visibleTagLimit by remember { mutableIntStateOf(24) }
    var visibleAuthorLimit by remember { mutableIntStateOf(12) }
    var suggestionLimit by remember(query) { mutableIntStateOf(8) }
    val chapterHits by viewModel.crossBookResults.collectAsStateWithLifecycle()

    val visibleBooks = remember(books, unlockedHiddenShelf) {
        books.filter { !it.isHidden || unlockedHiddenShelf }
    }
    val visibleBookIds = remember(visibleBooks) {
        visibleBooks.mapTo(HashSet(visibleBooks.size * 2)) { it.id }
    }
    val userMetaMap = remember(settings.bookMetaJson) { BookMetaStore.parse(settings.bookMetaJson) }

    val indexedBooks = remember(visibleBooks, userMetaMap) {
        visibleBooks.map { book ->
            val titleLower = book.title.lowercase()
            val authorLower = book.author.lowercase()
            val seriesLower = book.seriesName.lowercase()
            val tagsLower = book.tags.lowercase()
            val colLower = book.collectionName.lowercase()
            val meta = userMetaMap[book.id]
            val statusLower = BookReadingStatus.fromName(meta?.status)?.label?.lowercase() ?: "reading"
            val progressPct = if (book.totalChapters > 0) {
                (((book.lastChapterIndex + 0.1f) / book.totalChapters) * 100f).toInt().coerceIn(0, 100)
            } else 0
            val noteLower = meta?.note?.lowercase().orEmpty()
            IndexedSearchBook(
                book = book,
                titleLower = titleLower,
                authorLower = authorLower,
                seriesLower = seriesLower,
                tagsLower = tagsLower,
                colLower = colLower,
                statusLower = statusLower,
                progressPct = progressPct,
                haystack = "$titleLower $authorLower $seriesLower $tagsLower $colLower $noteLower"
            )
        }
    }

    val recentQueries = remember(settings.recentSearches) {
        settings.recentSearches.lines().map { it.trim() }.filter { it.isNotBlank() }.take(8)
    }

    // Aggregate tag, author & series lists in O(n) across the user's library
    val tagCounts = remember(visibleBooks) {
        val map = LinkedHashMap<String, Pair<String, Int>>(visibleBooks.size * 2)
        visibleBooks.forEach { b ->
            if (b.tags.isNotBlank()) {
                b.tags.split(',').forEach { raw ->
                    val t = raw.trim()
                    if (t.length in 2..40) {
                        val key = t.lowercase()
                        val existing = map[key]
                        map[key] = if (existing == null) t to 1 else existing.first to (existing.second + 1)
                    }
                }
            }
        }
        map.values.sortedByDescending { it.second }
    }

    val uniqueAuthors = remember(visibleBooks) {
        visibleBooks.asSequence().map { it.author.trim() }.filter { it.isNotBlank() }.distinct().toList()
    }

    val uniqueSeries = remember(visibleBooks) {
        visibleBooks.asSequence().map { it.seriesName.trim() }.filter { it.isNotBlank() }.distinct().toList()
    }

    val authorCounts = remember(visibleBooks) {
        visibleBooks
            .asSequence()
            .map { it.author.trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown", true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    // Smart predictive autofill guesses strictly from library & stories
    val allSuggestions = remember(query, visibleBooks, uniqueAuthors, uniqueSeries, collections, tagCounts, recentQueries) {
        computeAutofillSuggestions(
            rawQuery = query,
            books = visibleBooks,
            uniqueAuthors = uniqueAuthors,
            uniqueSeries = uniqueSeries,
            collections = collections,
            tagCounts = tagCounts,
            recentQueries = recentQueries
        )
    }
    val suggestions = remember(allSuggestions, suggestionLimit) {
        allSuggestions.take(suggestionLimit)
    }

    // Inline ghost completion text when top guess starts with what the user is typing
    val ghostSuffix = remember(query, suggestions) {
        val q = query.trimStart()
        if (q.isEmpty()) return@remember ""
        val activeToken = q.substringAfterLast(' ')
        if (activeToken.length < 2) return@remember ""
        val cleanToken = activeToken.removePrefix("#").removePrefix("tag:").removePrefix("author:").removePrefix("series:")
        if (cleanToken.length < 2) return@remember ""
        val top = suggestions.firstOrNull { s ->
            s.display.startsWith(cleanToken, ignoreCase = true) &&
                s.display.length > cleanToken.length
        } ?: return@remember ""
        top.display.substring(cleanToken.length)
    }

    // Debounced full-text search across chapter contents
    LaunchedEffect(query, scopeFilter) {
        val trimmed = query.trim()
            .removePrefix("#")
            .removePrefix("tag:")
            .removePrefix("author:")
            .removePrefix("series:")
            .trim()
        if (trimmed.length >= 2 && (scopeFilter == SearchScope.ALL || scopeFilter == SearchScope.CHAPTERS)) {
            delay(280L)
            viewModel.runCrossBookSearch(trimmed)
        } else {
            viewModel.runCrossBookSearch("")
        }
    }

    // Live story results matching the current query + structured/boolean operators + scope
    val matchingBooks = remember(query, scopeFilter, indexedBooks) {
        val raw = query.trim()
        if (raw.isEmpty()) return@remember emptyList()

        // Extract quoted exact phrases first using precompiled regexes
        val exactPhrases = if (raw.contains('"')) {
            EXACT_PHRASE_REGEX.findAll(raw).map { it.groupValues[1].lowercase().trim() }.filter { it.isNotEmpty() }.toList()
        } else emptyList()
        val remaining = if (exactPhrases.isNotEmpty()) EXACT_PHRASE_REGEX.replace(raw, " ").trim() else raw
        val tokens = remaining.split(SEARCH_WS_REGEX).filter { it.isNotBlank() }

        val excludedTags = mutableListOf<String>()
        val requiredTags = mutableListOf<String>()
        val freeTerms = mutableListOf<String>()
        var minWords: Int? = null
        var maxWords: Int? = null
        var progressExact: Int? = null
        var progressMin: Int? = null
        var statusFilter: String? = null
        var authorFilter: String? = null
        var seriesFilter: String? = null

        for (tok in tokens) {
            val l = tok.lowercase()
            when {
                l.startsWith("-tag:") || l.startsWith("-#") -> {
                    val v = l.removePrefix("-tag:").removePrefix("-#").trim()
                    if (v.isNotEmpty()) excludedTags.add(v)
                }
                l.startsWith("tag:") || l.startsWith("#") -> {
                    val v = l.removePrefix("tag:").removePrefix("#").trim()
                    if (v.isNotEmpty()) requiredTags.add(v)
                }
                l.startsWith("author:") -> authorFilter = l.removePrefix("author:").trim()
                l.startsWith("series:") -> seriesFilter = l.removePrefix("series:").trim()
                l.startsWith("status:") -> statusFilter = l.removePrefix("status:").trim()
                l.startsWith("words>") -> minWords = parseWordNumber(l.removePrefix("words>"))
                l.startsWith("words<") -> maxWords = parseWordNumber(l.removePrefix("words<"))
                l.startsWith("progress:") -> progressExact = l.removePrefix("progress:").removeSuffix("%").toIntOrNull()
                l.startsWith("progress>") -> progressMin = l.removePrefix("progress>").removeSuffix("%").toIntOrNull()
                l.startsWith("progress=") -> progressExact = l.removePrefix("progress=").removeSuffix("%").toIntOrNull()
                else -> freeTerms.add(l)
            }
        }
        val combinedFree = freeTerms.joinToString(" ")

        indexedBooks.mapNotNull { idx ->
            val book = idx.book
            if (excludedTags.any { idx.tagsLower.contains(it) }) return@mapNotNull null
            if (requiredTags.any { !idx.tagsLower.contains(it) }) return@mapNotNull null
            if (!authorFilter.isNullOrEmpty() && !idx.authorLower.contains(authorFilter)) return@mapNotNull null
            if (!seriesFilter.isNullOrEmpty() && !idx.seriesLower.contains(seriesFilter)) return@mapNotNull null
            if (!statusFilter.isNullOrEmpty() && !idx.statusLower.contains(statusFilter)) return@mapNotNull null
            if (minWords != null && book.wordCount <= minWords) return@mapNotNull null
            if (maxWords != null && book.wordCount >= maxWords) return@mapNotNull null
            if (progressExact != null) {
                val isUnread = progressExact == 0 && book.lastChapterIndex == 0
                val isDone = progressExact == 100 && idx.progressPct >= 95
                if (!isUnread && !isDone && abs(idx.progressPct - progressExact) > 5) return@mapNotNull null
            }
            if (progressMin != null && idx.progressPct <= progressMin) return@mapNotNull null
            if (exactPhrases.any { !idx.haystack.contains(it) }) return@mapNotNull null

            val score = if (combinedFree.isEmpty()) {
                80
            } else {
                when (scopeFilter) {
                    SearchScope.TITLES -> scoreFieldLower(combinedFree, idx.titleLower)
                    SearchScope.AUTHORS -> scoreFieldLower(combinedFree, idx.authorLower)
                    SearchScope.TAGS -> scoreFieldLower(combinedFree, idx.tagsLower)
                    SearchScope.CHAPTERS -> 0
                    SearchScope.ALL -> {
                        val direct = maxOf(
                            scoreFieldLower(combinedFree, idx.titleLower).let { if (it > 0) it + 20 else 0 },
                            scoreFieldLower(combinedFree, idx.authorLower).let { if (it > 0) it + 10 else 0 },
                            scoreFieldLower(combinedFree, idx.seriesLower),
                            scoreFieldLower(combinedFree, idx.tagsLower),
                            if (idx.colLower.contains(combinedFree)) 40 else 0
                        )
                        if (direct > 0) direct
                        else if (idx.haystack.contains(combinedFree)) 15
                        else 0
                    }
                }
            }
            if (score > 0) book to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    val filteredChapterHits = remember(chapterHits, visibleBookIds, scopeFilter) {
        if (scopeFilter != SearchScope.ALL && scopeFilter != SearchScope.CHAPTERS) emptyList()
        else chapterHits.filter { it.first.id in visibleBookIds }.take(20)
    }

    fun commitQuery(text: String) {
        val clean = text.trim()
        query = clean
        if (clean.length >= 2) viewModel.addRecentSearch(clean)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .statusBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Search Library",
                    style = MaterialTheme.typography.headlineLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${visibleBooks.size} stor${if (visibleBooks.size == 1) "y" else "ies"} · ${tagCounts.size} tags indexed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        // Smart Autofill Search Bar with live ghost completion
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (query.isNotBlank()) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
            ),
            tonalElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Row(
                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (ghostSuffix.isNotEmpty() && suggestions.isNotEmpty()) {
                                    commitQuery(suggestions.first().fillQuery)
                                } else {
                                    commitQuery(query)
                                }
                            }
                        ),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.padding(vertical = 10.dp)) {
                                if (query.isEmpty()) {
                                    Text(
                                        "Titles, authors, #tags, or chapter text…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (ghostSuffix.isNotEmpty()) {
                                    Row {
                                        Text(
                                            query,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0f),
                                            maxLines = 1
                                        )
                                        Text(
                                            ghostSuffix,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Clip
                                        )
                                    }
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_page_input")
                    )
                }
                if (query.isNotEmpty()) {
                    IconButton(
                        onClick = { query = "" },
                        modifier = Modifier.testTag("search_page_clear_button")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // One-tap Top Autofill Prediction Pill when typing
        AnimatedVisibility(visible = query.isNotBlank() && suggestions.isNotEmpty() && !suggestions.first().fillQuery.equals(query.trim(), true)) {
            val top = suggestions.first()
            Surface(
                onClick = { commitQuery(top.fillQuery) },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .testTag("search_top_autofill_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        "Autofill: ${top.display}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Scope Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchScope.entries.forEach { sc ->
                FilterChip(
                    selected = scopeFilter == sc,
                    onClick = { scopeFilter = sc },
                    label = { Text(sc.label, maxLines = 1) },
                    modifier = Modifier.testTag("search_scope_${sc.name.lowercase()}")
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (query.isBlank()) {
                // Discovery State: Recent Searches + Top Tags + Top Authors
                if (recentQueries.isNotEmpty()) {
                    item(key = "sec_recent") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Search History (${recentQueries.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = { viewModel.clearRecentSearches() },
                                        modifier = Modifier.testTag("search_history_clear_all")
                                    ) {
                                        Text("Clear All")
                                    }
                                }
                                recentQueries.forEachIndexed { idx, rq ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { commitQuery(rq) }
                                            .padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Text(
                                            rq,
                                            style = MaterialTheme.typography.bodyMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { viewModel.removeRecentSearch(rq) },
                                            modifier = Modifier.testTag("search_history_remove_$idx")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remove $rq from search history",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (idx < recentQueries.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (tagCounts.isNotEmpty()) {
                    item(key = "sec_top_tags") {
                        val shownTags = remember(tagCounts, visibleTagLimit) { tagCounts.take(visibleTagLimit) }
                        val remainingTags = (tagCounts.size - shownTags.size).coerceAtLeast(0)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Popular Tags & Fandoms (${shownTags.size}/${tagCounts.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (visibleTagLimit > 24) {
                                    TextButton(onClick = { visibleTagLimit = 24 }) {
                                        Text("Show less", maxLines = 1)
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                shownTags.forEach { (tag, count) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { commitQuery("#$tag") },
                                        label = { Text("#$tag ($count)", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                                    )
                                }
                            }
                            if (remainingTags > 0) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = { visibleTagLimit = (visibleTagLimit + 36).coerceAtMost(tagCounts.size) },
                                        modifier = Modifier.testTag("search_load_more_tags_button")
                                    ) {
                                        Text("Load more (+${remainingTags.coerceAtMost(36)})", maxLines = 1)
                                    }
                                    if (remainingTags > 36) {
                                        TextButton(
                                            onClick = { visibleTagLimit = tagCounts.size },
                                            modifier = Modifier.testTag("search_show_all_tags_button")
                                        ) {
                                            Text("Show all (${tagCounts.size})", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (authorCounts.isNotEmpty()) {
                    item(key = "sec_top_authors") {
                        val shownAuthors = remember(authorCounts, visibleAuthorLimit) { authorCounts.take(visibleAuthorLimit) }
                        val remainingAuthors = (authorCounts.size - shownAuthors.size).coerceAtLeast(0)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Authors in Your Library (${shownAuthors.size}/${authorCounts.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (visibleAuthorLimit > 12) {
                                    TextButton(onClick = { visibleAuthorLimit = 12 }) {
                                        Text("Show less", maxLines = 1)
                                    }
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                shownAuthors.forEach { (author, count) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { commitQuery("author:$author") },
                                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = { Text("$author ($count)", maxLines = 1) }
                                    )
                                }
                            }
                            if (remainingAuthors > 0) {
                                TextButton(
                                    onClick = { visibleAuthorLimit = (visibleAuthorLimit + 20).coerceAtMost(authorCounts.size) },
                                    modifier = Modifier.testTag("search_load_more_authors_button")
                                ) {
                                    Text("Load more (+${remainingAuthors.coerceAtMost(20)})", maxLines = 1)
                                }
                            }
                        }
                    }
                }

                item(key = "sec_tips") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Smart Search Tips", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "• Type part of a title, author, or typo — Lumina guesses what you mean.\n• Use #tag, tag:fandom, or -tag:harem to include/exclude tags.\n• Use \"exact phrase\", author:, series:, or status:completed.\n• Filter length & progress with words>100k or progress:0.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                // Live Autofill Predictions Card
                if (suggestions.isNotEmpty()) {
                    item(key = "sec_suggestions") {
                        val remainingSuggestions = (allSuggestions.size - suggestions.size).coerceAtLeast(0)
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "Suggested Guesses (${suggestions.size}/${allSuggestions.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(vertical = 4.dp)
                                    )
                                    if (suggestionLimit > 8) {
                                        TextButton(onClick = { suggestionLimit = 8 }) {
                                            Text("Show fewer")
                                        }
                                    }
                                }
                                suggestions.forEachIndexed { idx, suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                if (suggestion.bookId != null) {
                                                    viewModel.addRecentSearch(suggestion.display)
                                                    onOpenBook(suggestion.bookId)
                                                } else {
                                                    commitQuery(suggestion.fillQuery)
                                                }
                                            }
                                            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            suggestion.kind.icon,
                                            contentDescription = suggestion.kind.label,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                suggestion.display,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                suggestion.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { query = suggestion.fillQuery }) {
                                            Icon(
                                                Icons.Rounded.NorthWest,
                                                contentDescription = "Autofill ${suggestion.display}",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (idx < suggestions.lastIndex) {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                    }
                                }
                                if (remainingSuggestions > 0) {
                                    TextButton(
                                        onClick = { suggestionLimit = (suggestionLimit + 24).coerceAtMost(allSuggestions.size) },
                                        modifier = Modifier
                                            .padding(horizontal = 10.dp)
                                            .testTag("search_load_more_suggestions_button")
                                    ) {
                                        Text("Load more (+${remainingSuggestions.coerceAtMost(24)} more)")
                                    }
                                }
                            }
                        }
                    }
                }

                // Matching Stories
                if (matchingBooks.isNotEmpty()) {
                    item(key = "hdr_books") {
                        Text(
                            "Matching Stories (${matchingBooks.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(matchingBooks, key = { "book_${it.id}" }) { book ->
                        SearchBookResultRow(
                            book = book,
                            onClick = {
                                viewModel.addRecentSearch(query)
                                onOpenBook(book.id)
                            }
                        )
                    }
                }

                // Matching Inside Chapter Text
                if (filteredChapterHits.isNotEmpty()) {
                    item(key = "hdr_chapters") {
                        Text(
                            "Found Inside Chapters (${filteredChapterHits.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(filteredChapterHits, key = { "ch_${it.second.id}" }) { (book, chapter) ->
                        ChapterHitRow(
                            book = book,
                            chapter = chapter,
                            query = query,
                            onClick = {
                                viewModel.addRecentSearch(query)
                                viewModel.queueSearchJump(book.id, chapter.chapterIndex, query.trim())
                                onOpenBook(book.id)
                            }
                        )
                    }
                }

                if (matchingBooks.isEmpty() && filteredChapterHits.isEmpty() && suggestions.isEmpty()) {
                    item(key = "empty_results") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Text("No matches found", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            Text(
                                "Try a shorter word, a #tag, or switch the filter to All.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SearchBookResultRow(
    book: BookEntity,
    onClick: () -> Unit,
) {
    val coverModel: Any? = when {
        book.builtInCoverKey == "lighthouse" -> R.drawable.img_cover_lighthouse
        book.builtInCoverKey == "eclipse" -> R.drawable.img_cover_eclipse
        book.coverPath.isNotBlank() && File(book.coverPath).exists() -> File(book.coverPath)
        else -> null
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search_result_book_${book.id}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (coverModel != null) {
                    AsyncImage(
                        model = coverModel,
                        contentDescription = "${book.title} cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildList {
                    if (book.author.isNotBlank()) add(book.author)
                    if (book.wordCount > 0) add(DeviceLibraryScanner.formatWordCount(book.wordCount))
                    if (book.totalChapters > 0) add("${book.totalChapters} ch")
                }.joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val topTag = remember(book.tags) {
                    book.tags.split(',').map { it.trim() }.firstOrNull { it.isNotBlank() }
                }
                if (!topTag.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            "#$topTag",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterHitRow(
    book: BookEntity,
    chapter: ChapterEntity,
    query: String,
    onClick: () -> Unit,
) {
    val cleanQuery = query.trim().removePrefix("#").removePrefix("tag:").trim()
    val excerpt = remember(chapter.content, cleanQuery) {
        val idx = chapter.content.indexOf(cleanQuery, ignoreCase = true)
        if (idx >= 0) {
            val start = (idx - 48).coerceAtLeast(0)
            val end = (idx + cleanQuery.length + 88).coerceAtMost(chapter.content.length)
            val prefix = if (start > 0) "…" else ""
            val suffix = if (end < chapter.content.length) "…" else ""
            prefix + chapter.content.substring(start, end).replace('\n', ' ').trim() + suffix
        } else {
            chapter.content.take(120).replace('\n', ' ').trim()
        }
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                "${book.title} · ${chapter.title}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                excerpt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Ranks smart predictive autofill guesses strictly from the user's Library & Stories:
 * titles, authors, series, AO3 tags/fandoms, shelves, and recent searches.
 */
private fun computeAutofillSuggestions(
    rawQuery: String,
    books: List<BookEntity>,
    uniqueAuthors: List<String>,
    uniqueSeries: List<String>,
    collections: List<CollectionEntity>,
    tagCounts: List<Pair<String, Int>>,
    recentQueries: List<String>,
): List<AutofillSuggestion> {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty()) return emptyList()
    val lower = trimmed.lowercase()
    val tagMode = lower.startsWith("#") || lower.startsWith("tag:")
    val authorMode = lower.startsWith("author:")
    val seriesMode = lower.startsWith("series:")
    val token = lower
        .removePrefix("#")
        .removePrefix("tag:")
        .removePrefix("author:")
        .removePrefix("series:")
        .trim()
    if (token.isEmpty()) {
        return when {
            tagMode -> tagCounts.map { (tag, count) ->
                AutofillSuggestion("#$tag", "#$tag", "$count stor${if (count == 1) "y" else "ies"}", SuggestionKind.TAG, 100)
            }
            authorMode -> uniqueAuthors.map { a ->
                AutofillSuggestion(a, "author:$a", "Author", SuggestionKind.AUTHOR, 100)
            }
            seriesMode -> uniqueSeries.map { s ->
                AutofillSuggestion(s, "series:$s", "Series", SuggestionKind.SERIES, 100)
            }
            else -> emptyList()
        }
    }

    val candidates = mutableListOf<AutofillSuggestion>()

    if (!tagMode && !authorMode && !seriesMode) {
        recentQueries.forEach { rq ->
            val sc = scoreFieldLower(token, rq.lowercase())
            if (sc > 0) {
                candidates.add(AutofillSuggestion(rq, rq, "Recent search", SuggestionKind.HISTORY, sc + 25))
            }
        }
    }

    if (!authorMode && !seriesMode && !tagMode) {
        books.forEach { b ->
            val sc = scoreFieldLower(token, b.title.lowercase())
            if (sc > 0) {
                candidates.add(
                    AutofillSuggestion(
                        display = b.title,
                        fillQuery = b.title,
                        subtitle = "Story · ${b.author.ifBlank { "Unknown" }}",
                        kind = SuggestionKind.TITLE,
                        score = sc + 18,
                        bookId = b.id
                    )
                )
            }
        }
    }

    if (!tagMode && !seriesMode) {
        uniqueAuthors.forEach { author ->
            val sc = scoreFieldLower(token, author.lowercase())
            if (sc > 0) {
                candidates.add(
                    AutofillSuggestion(
                        display = author,
                        fillQuery = if (authorMode) "author:$author" else author,
                        subtitle = "Author",
                        kind = SuggestionKind.AUTHOR,
                        score = sc + 10
                    )
                )
            }
        }
    }

    if (!tagMode && !authorMode) {
        uniqueSeries.forEach { series ->
            val sc = scoreFieldLower(token, series.lowercase())
            if (sc > 0) {
                candidates.add(
                    AutofillSuggestion(
                        display = series,
                        fillQuery = if (seriesMode) "series:$series" else series,
                        subtitle = "Series",
                        kind = SuggestionKind.SERIES,
                        score = sc + 8
                    )
                )
            }
        }
    }

    if (!authorMode && !seriesMode) {
        tagCounts.forEach { (tag, count) ->
            val sc = scoreFieldLower(token, tag.lowercase())
            if (sc > 0) {
                candidates.add(
                    AutofillSuggestion(
                        display = tag,
                        fillQuery = "#$tag",
                        subtitle = "Tag · $count stor${if (count == 1) "y" else "ies"}",
                        kind = SuggestionKind.TAG,
                        score = sc + 6 + count.coerceAtMost(8)
                    )
                )
            }
        }
    }

    if (!tagMode && !authorMode && !seriesMode) {
        collections.forEach { col ->
            val sc = scoreFieldLower(token, col.name.lowercase())
            if (sc > 0) {
                candidates.add(
                    AutofillSuggestion(
                        display = col.name,
                        fillQuery = col.name,
                        subtitle = "Library shelf",
                        kind = SuggestionKind.COLLECTION,
                        score = sc + 4
                    )
                )
            }
        }
    }

    return candidates
        .distinctBy { "${it.kind}_${it.display.lowercase()}" }
        .sortedByDescending { it.score }
}

private fun scoreFieldLower(queryLower: String, targetRawLower: String): Int {
    val target = targetRawLower.trim()
    if (target.isEmpty() || queryLower.isEmpty()) return 0
    if (target == queryLower) return 120
    if (target.startsWith(queryLower)) return 105
    val words = target.split(WORD_SPLIT_REGEX)
    if (words.any { it.startsWith(queryLower) }) return 90
    if (target.contains(queryLower)) return 72
    if (queryLower.length >= 2 && isSubsequence(queryLower, target)) return 48
    if (queryLower.length >= 3 && fuzzyMatchesWords(queryLower, words)) return 42
    return 0
}

private fun isSubsequence(needle: String, haystack: String): Boolean {
    var i = 0
    for (c in haystack) {
        if (c == needle[i]) {
            i++
            if (i == needle.length) return true
        }
    }
    return false
}

private fun fuzzyMatchesWords(queryLower: String, words: List<String>): Boolean {
    if (queryLower.length < 3) return false
    val maxDist = if (queryLower.length <= 5) 1 else 2
    return words.any { w ->
        if (w.isEmpty() || abs(w.length - queryLower.length) > maxDist + 2) false
        else {
            val compareLen = min(w.length, queryLower.length + maxDist)
            levenshtein(queryLower, w.take(compareLen)) <= maxDist
        }
    }
}

private fun levenshtein(a: String, b: String): Int {
    val prev = IntArray(b.length + 1) { it }
    val curr = IntArray(b.length + 1)
    for (i in 1..a.length) {
        curr[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
        }
        System.arraycopy(curr, 0, prev, 0, curr.size)
    }
    return prev[b.length]
}

private fun parseWordNumber(raw: String): Int? {
    val clean = raw.trim().lowercase()
    return when {
        clean.endsWith("k") -> clean.removeSuffix("k").toDoubleOrNull()?.times(1000)?.toInt()
        clean.endsWith("m") -> clean.removeSuffix("m").toDoubleOrNull()?.times(1_000_000)?.toInt()
        else -> clean.toIntOrNull()
    }
}
