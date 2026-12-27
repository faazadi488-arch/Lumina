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
    val chapterHits by viewModel.crossBookResults.collectAsStateWithLifecycle()

    val visibleBooks = remember(books, unlockedHiddenShelf) {
        books.filter { !it.isHidden || unlockedHiddenShelf }
    }
    val userMetaMap = remember(settings.bookMetaJson) { BookMetaStore.parse(settings.bookMetaJson) }

    val recentQueries = remember(settings.recentSearches) {
        settings.recentSearches.lines().map { it.trim() }.filter { it.isNotBlank() }.take(8)
    }

    // Aggregate tag & author frequencies across the user's library
    val tagCounts = remember(visibleBooks) {
        val map = linkedMapOf<String, Int>()
        visibleBooks.forEach { b ->
            b.tags.split(',').map { it.trim() }.filter { it.length in 2..40 }.forEach { t ->
                val key = map.keys.firstOrNull { it.equals(t, ignoreCase = true) } ?: t
                map[key] = (map[key] ?: 0) + 1
            }
        }
        map.entries.sortedByDescending { it.value }.map { it.key to it.value }
    }

    val authorCounts = remember(visibleBooks) {
        visibleBooks
            .map { it.author.trim() }
            .filter { it.isNotBlank() && !it.equals("Unknown", true) }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .map { it.key to it.value }
    }

    // Smart predictive autofill guesses strictly from library & stories
    val suggestions = remember(query, visibleBooks, collections, tagCounts, recentQueries) {
        computeAutofillSuggestions(
            rawQuery = query,
            books = visibleBooks,
            collections = collections,
            tagCounts = tagCounts,
            recentQueries = recentQueries
        )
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
    val matchingBooks = remember(query, scopeFilter, visibleBooks, userMetaMap) {
        val raw = query.trim()
        if (raw.isEmpty()) return@remember emptyList()

        // Extract quoted exact phrases first
        val exactPhrases = Regex("\"([^\"]+)\"").findAll(raw).map { it.groupValues[1].lowercase().trim() }.filter { it.isNotEmpty() }.toList()
        val remaining = Regex("\"([^\"]+)\"").replace(raw, " ").trim()
        val tokens = remaining.split(Regex("\\s+")).filter { it.isNotBlank() }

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

        visibleBooks.mapNotNull { book ->
            val tagsLower = book.tags.lowercase()
            val authorLower = book.author.lowercase()
            val seriesLower = book.seriesName.lowercase()
            val titleLower = book.title.lowercase()
            val colLower = book.collectionName.lowercase()
            val meta = userMetaMap[book.id]
            val bookStatusLabel = BookReadingStatus.fromName(meta?.status)?.label?.lowercase() ?: "reading"
            val progressPct = if (book.totalChapters > 0) {
                (((book.lastChapterIndex + 0.1f) / book.totalChapters) * 100f).toInt().coerceIn(0, 100)
            } else 0

            if (excludedTags.any { tagsLower.contains(it) }) return@mapNotNull null
            if (requiredTags.any { !tagsLower.contains(it) }) return@mapNotNull null
            if (!authorFilter.isNullOrEmpty() && !authorLower.contains(authorFilter)) return@mapNotNull null
            if (!seriesFilter.isNullOrEmpty() && !seriesLower.contains(seriesFilter)) return@mapNotNull null
            if (!statusFilter.isNullOrEmpty() && !bookStatusLabel.contains(statusFilter)) return@mapNotNull null
            if (minWords != null && book.wordCount <= minWords) return@mapNotNull null
            if (maxWords != null && book.wordCount >= maxWords) return@mapNotNull null
            if (progressExact != null) {
                val isUnread = progressExact == 0 && book.lastChapterIndex == 0
                val isDone = progressExact == 100 && progressPct >= 95
                if (!isUnread && !isDone && abs(progressPct - progressExact) > 5) return@mapNotNull null
            }
            if (progressMin != null && progressPct <= progressMin) return@mapNotNull null

            val haystack = "$titleLower $authorLower $seriesLower $tagsLower $colLower ${meta?.note?.lowercase().orEmpty()}"
            if (exactPhrases.any { !haystack.contains(it) }) return@mapNotNull null

            val score = if (combinedFree.isEmpty()) {
                // Pure operator query matched all filters
                80
            } else {
                when (scopeFilter) {
                    SearchScope.TITLES -> scoreField(combinedFree, book.title)
                    SearchScope.AUTHORS -> scoreField(combinedFree, book.author)
                    SearchScope.TAGS -> scoreField(combinedFree, book.tags)
                    SearchScope.CHAPTERS -> 0
                    SearchScope.ALL -> maxOf(
                        scoreField(combinedFree, book.title) + 20,
                        scoreField(combinedFree, book.author) + 10,
                        scoreField(combinedFree, book.seriesName),
                        scoreField(combinedFree, book.tags),
                        if (colLower.contains(combinedFree)) 40 else 0
                    ).let { s ->
                        if (
                            haystack.contains(combinedFree) ||
                            fuzzyMatches(combinedFree, book.title) ||
                            fuzzyMatches(combinedFree, book.author) ||
                            fuzzyMatches(combinedFree, book.tags)
                        ) s.coerceAtLeast(15) else 0
                    }
                }
            }
            if (score > 0) book to score else null
        }.sortedByDescending { it.second }.map { it.first }
    }

    val filteredChapterHits = remember(chapterHits, visibleBooks, scopeFilter) {
        if (scopeFilter != SearchScope.ALL && scopeFilter != SearchScope.CHAPTERS) emptyList()
        else {
            val allowedIds = visibleBooks.map { it.id }.toSet()
            chapterHits.filter { it.first.id in allowedIds }.take(20)
        }
    }

    fun commitQuery(text: String) {
        val clean = text.trim()
        query = clean
        if (clean.length >= 2) viewModel.addRecentSearch(clean)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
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
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Recent Searches",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.clearRecentSearches() }) {
                                    Text("Clear")
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                recentQueries.forEach { rq ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { commitQuery(rq) },
                                        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = { Text(rq, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (tagCounts.isNotEmpty()) {
                    item(key = "sec_top_tags") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Popular Tags & Fandoms",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                tagCounts.take(18).forEach { (tag, count) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { commitQuery("#$tag") },
                                        label = { Text("#$tag ($count)", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (authorCounts.isNotEmpty()) {
                    item(key = "sec_top_authors") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Authors in Your Library",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                authorCounts.take(12).forEach { (author, count) ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { commitQuery("author:$author") },
                                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                        label = { Text("$author ($count)", maxLines = 1) }
                                    )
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
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                Text(
                                    "Suggested Guesses",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                                suggestions.take(6).forEachIndexed { idx, suggestion ->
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
                                    if (idx < min(5, suggestions.lastIndex)) {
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
            tagMode -> tagCounts.take(6).map { (tag, count) ->
                AutofillSuggestion("#$tag", "#$tag", "$count stor${if (count == 1) "y" else "ies"}", SuggestionKind.TAG, 100)
            }
            authorMode -> books.map { it.author.trim() }.filter { it.isNotBlank() }.distinct().take(6).map { a ->
                AutofillSuggestion(a, "author:$a", "Author", SuggestionKind.AUTHOR, 100)
            }
            seriesMode -> books.map { it.seriesName.trim() }.filter { it.isNotBlank() }.distinct().take(6).map { s ->
                AutofillSuggestion(s, "series:$s", "Series", SuggestionKind.SERIES, 100)
            }
            else -> emptyList()
        }
    }

    val candidates = mutableListOf<AutofillSuggestion>()

    if (!tagMode && !authorMode && !seriesMode) {
        recentQueries.forEach { rq ->
            val sc = scoreField(token, rq)
            if (sc > 0) {
                candidates.add(AutofillSuggestion(rq, rq, "Recent search", SuggestionKind.HISTORY, sc + 25))
            }
        }
    }

    if (!authorMode && !seriesMode && !tagMode) {
        books.forEach { b ->
            val sc = scoreField(token, b.title)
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
        books.map { it.author.trim() }.filter { it.isNotBlank() }.distinct().forEach { author ->
            val sc = scoreField(token, author)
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
        books.map { it.seriesName.trim() }.filter { it.isNotBlank() }.distinct().forEach { series ->
            val sc = scoreField(token, series)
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
            val sc = scoreField(token, tag)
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
            val sc = scoreField(token, col.name)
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
        .take(8)
}

private fun scoreField(queryLower: String, targetRaw: String): Int {
    val target = targetRaw.lowercase().trim()
    if (target.isEmpty() || queryLower.isEmpty()) return 0
    return when {
        target == queryLower -> 120
        target.startsWith(queryLower) -> 105
        target.split(Regex("""[\s\-_:,/]+""")).any { it.startsWith(queryLower) } -> 90
        target.contains(queryLower) -> 72
        queryLower.length >= 2 && isSubsequence(queryLower, target) -> 48
        queryLower.length >= 3 && fuzzyMatches(queryLower, target) -> 42
        else -> 0
    }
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

private fun fuzzyMatches(queryLower: String, targetRaw: String): Boolean {
    if (queryLower.length < 3) return false
    val maxDist = if (queryLower.length <= 5) 1 else 2
    val words = targetRaw.lowercase().split(Regex("""[\s\-_:,/]+""")).filter { it.isNotBlank() }
    return words.any { w ->
        if (abs(w.length - queryLower.length) > maxDist + 2) false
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
