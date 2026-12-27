package com.example.ui.library

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BookEntity
import com.example.data.CollectionEntity
import com.example.data.ReaderSettings
import com.example.data.ReadingStatEntity
import com.example.engine.BookMetaStore
import com.example.engine.BookReadingStatus
import com.example.engine.BookUserMeta
import com.example.engine.DeviceLibraryScanner
import com.example.ui.LuminaViewModel
import com.example.ui.theme.AppAppearance
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import kotlin.math.abs

private val LIBRARY_WS_REGEX = Regex("""\s+""")

private class IndexedLibraryBook(
    val book: BookEntity,
    val titleLower: String,
    val authorLower: String,
    val tagsLower: String,
    val seriesLower: String,
    val tagListLower: List<String>,
    val isScraped: Boolean,
)

enum class LibrarySortMode(val label: String) {
    RECENT("Recent"),
    TITLE("Title A–Z"),
    AUTHOR("Author"),
    WORDS_DESC("Words ↓"),
    WORDS_ASC("Words ↑"),
    SIZE_DESC("Size ↓"),
    SIZE_ASC("Size ↑"),
    CHAPTERS("Chapters"),
    PROGRESS("Progress"),
    NEWEST("Newest"),
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    books: List<BookEntity>,
    collections: List<CollectionEntity>,
    stats: List<ReadingStatEntity>,
    settings: ReaderSettings,
    unlockedHiddenShelf: Boolean,
    viewModel: LuminaViewModel,
    onOpenBook: (Long) -> Unit,
    onOpenUrlInScraper: (String) -> Unit,
    onOpenGuide: () -> Unit,
    onOpenApiKeys: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val userMetaMap = remember(settings.bookMetaJson) { BookMetaStore.parse(settings.bookMetaJson) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCollection by remember { mutableStateOf("All") }
    var selectedSortMode by remember { mutableStateOf(LibrarySortMode.RECENT) }
    var selectedTags by remember { mutableStateOf(setOf<String>()) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showFilterSortSheet by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showStreakDialog by remember { mutableStateOf(false) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var showFoldersDialog by remember { mutableStateOf(false) }
    var showInternalFolderPicker by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var bookForOptions by remember { mutableStateOf<BookEntity?>(null) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }
    val isScanningStorage by viewModel.isScanningStorage.collectAsStateWithLifecycle()
    val storageScanProgress by viewModel.storageScanProgress.collectAsStateWithLifecycle()
    val autoTagStatus by viewModel.autoTagStatus.collectAsStateWithLifecycle()
    val scanFolders = remember(settings.libraryScanFolders) {
        settings.libraryScanFolders.lines().map { it.trim() }.filter { it.isNotBlank() }
    }

    // Detect novel URL in clipboard subtly on launch
    LaunchedEffect(Unit) {
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val text = cm?.primaryClip?.getItemAt(0)?.text?.toString()?.trim().orEmpty()
            if (text.startsWith("http://") || text.startsWith("https://")) {
                clipboardUrl = text
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFiles(uris, getFileName = { uri -> queryDisplayName(context, uri) })
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addScanFolderUri(uri)
        }
    }

    val streakDays = remember(stats) { viewModel.currentStreakDays(stats) }
    val todayMinutes = remember(stats) {
        val todayKey = LocalDate.now().toString()
        ((stats.firstOrNull { it.dateKey == todayKey }?.readingSeconds ?: 0L) / 60L).toInt()
    }
    val goalProgress = (todayMinutes.toFloat() / settings.dailyGoalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)

    val scrapedCount = remember(books, unlockedHiddenShelf) {
        books.count { (!it.isHidden || unlockedHiddenShelf) && (it.sourceUrl.isNotBlank() || it.collectionName.equals("Web Novels", true)) }
    }

    // Aggregate top AO3/fandom/genre tags across visible library in O(n) time
    val availableTags = remember(books, unlockedHiddenShelf) {
        val counts = HashMap<String, Pair<String, Int>>()
        books.forEach { b ->
            if (!b.isHidden || unlockedHiddenShelf) {
                b.tags.split(',').forEach { raw ->
                    val tag = raw.trim()
                    if (tag.length in 2..36) {
                        val lower = tag.lowercase()
                        val prev = counts[lower]
                        if (prev == null) counts[lower] = tag to 1
                        else counts[lower] = prev.first to (prev.second + 1)
                    }
                }
            }
        }
        counts.values.sortedByDescending { it.second }.map { it.first }.take(28)
    }

    val indexedBooks = remember(books) {
        books.map { b ->
            IndexedLibraryBook(
                book = b,
                titleLower = b.title.lowercase(),
                authorLower = b.author.lowercase(),
                tagsLower = b.tags.lowercase(),
                seriesLower = b.seriesName.lowercase(),
                tagListLower = b.tags.split(',').mapNotNull { raw ->
                    raw.trim().lowercase().takeIf { it.isNotEmpty() }
                },
                isScraped = b.sourceUrl.isNotBlank() || b.collectionName.equals("Web Novels", true)
            )
        }
    }

    val allVisibleCount = remember(books, unlockedHiddenShelf) {
        books.count { !it.isHidden || unlockedHiddenShelf }
    }

    val filteredBooks = remember(indexedBooks, searchQuery, selectedCollection, selectedTags, selectedSortMode, unlockedHiddenShelf) {
        val rawTokens = searchQuery.trim().split(LIBRARY_WS_REGEX).filter { it.isNotBlank() }
        val tagTokens = rawTokens
            .filter { it.startsWith("#") || it.startsWith("tag:", ignoreCase = true) }
            .map { it.removePrefix("#").removePrefix("tag:").removePrefix("TAG:").lowercase().trim() }
            .filter { it.isNotBlank() }
        val freeTokens = rawTokens
            .filterNot { it.startsWith("#") || it.startsWith("tag:", ignoreCase = true) }
            .joinToString(" ")
            .lowercase()
            .trim()
        val selectedTagsLower = selectedTags.map { it.lowercase() }

        val matches = indexedBooks.mapNotNull { item ->
            val book = item.book
            val hiddenAllowed = !book.isHidden || unlockedHiddenShelf
            val matchesCollection = when (selectedCollection) {
                "All" -> hiddenAllowed
                "Scraped" -> hiddenAllowed && item.isScraped
                "Private Shelf" -> book.isHidden && unlockedHiddenShelf
                else -> hiddenAllowed && book.collectionName.equals(selectedCollection, ignoreCase = true)
            }
            if (!matchesCollection) return@mapNotNull null
            val matchesSelectedTags = selectedTagsLower.isEmpty() || selectedTagsLower.all { sel ->
                item.tagListLower.any { it.contains(sel) }
            }
            if (!matchesSelectedTags) return@mapNotNull null
            val matchesTagQuery = tagTokens.isEmpty() || tagTokens.all { tt ->
                item.tagListLower.any { it.contains(tt) }
            }
            if (!matchesTagQuery) return@mapNotNull null
            val matchesQuery = freeTokens.isEmpty() ||
                item.titleLower.contains(freeTokens) ||
                item.authorLower.contains(freeTokens) ||
                item.tagsLower.contains(freeTokens) ||
                item.seriesLower.contains(freeTokens)
            if (matchesQuery) book else null
        }

        when (selectedSortMode) {
            LibrarySortMode.RECENT -> matches.sortedByDescending { it.lastReadTimestamp }
            LibrarySortMode.TITLE -> matches.sortedBy { it.title.lowercase() }
            LibrarySortMode.AUTHOR -> matches.sortedBy { it.author.lowercase() }
            LibrarySortMode.WORDS_DESC -> matches.sortedByDescending { it.wordCount }
            LibrarySortMode.WORDS_ASC -> matches.sortedBy { if (it.wordCount <= 0) Int.MAX_VALUE else it.wordCount }
            LibrarySortMode.SIZE_DESC -> matches.sortedByDescending { it.fileSizeBytes }
            LibrarySortMode.SIZE_ASC -> matches.sortedBy { if (it.fileSizeBytes <= 0L) Long.MAX_VALUE else it.fileSizeBytes }
            LibrarySortMode.CHAPTERS -> matches.sortedByDescending { it.totalChapters }
            LibrarySortMode.PROGRESS -> matches.sortedByDescending {
                if (it.totalChapters > 0) (it.lastChapterIndex + 1).toFloat() / it.totalChapters else 0f
            }
            LibrarySortMode.NEWEST -> matches.sortedByDescending { it.addedAt }
        }
    }

    val recentReads = remember(books, unlockedHiddenShelf) {
        books.asSequence()
            .filter {
                (!it.isHidden || unlockedHiddenShelf) &&
                    (it.lastReadTimestamp > 0L || it.lastChapterIndex > 0 || it.lastParagraphIndex > 0)
            }
            .sortedByDescending { it.lastReadTimestamp }
            .take(12)
            .toList()
    }

    val continueBook = remember(books, recentReads, unlockedHiddenShelf) {
        recentReads.firstOrNull() ?: books.firstOrNull { !it.isHidden || unlockedHiddenShelf }
    }

    val recentShelfBooks = remember(recentReads, continueBook) {
        if (recentReads.size > 1 && continueBook != null) {
            recentReads.filter { it.id != continueBook.id }
        } else {
            emptyList()
        }
    }

    val currentAppearance = remember(settings.appAppearance) {
        AppAppearance.fromId(settings.appAppearance)
    }
    val nextAppearance = when (currentAppearance) {
        AppAppearance.DARK -> AppAppearance.OLED
        AppAppearance.OLED -> AppAppearance.GREY
        AppAppearance.GREY -> AppAppearance.LIGHT
        AppAppearance.LIGHT -> AppAppearance.EINK
        AppAppearance.EINK -> AppAppearance.DARK
    }
    val appearanceIcon = when (currentAppearance) {
        AppAppearance.DARK -> Icons.Rounded.DarkMode
        AppAppearance.OLED -> Icons.Rounded.Contrast
        AppAppearance.GREY -> Icons.Rounded.Tonality
        AppAppearance.LIGHT -> Icons.Rounded.LightMode
        AppAppearance.EINK -> Icons.Rounded.Contrast
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .statusBarsPadding()
    ) {
        // Editorial Archival Folio Masthead (2 calm rows, crisp hairlines, zero clutter)
        val activeFilterCount = selectedTags.size + (if (selectedSortMode != LibrarySortMode.RECENT) 1 else 0)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
        ) {
            // Row 1: Serif Masthead + Search + Understated Streak + Sharp Import + Overflow Menu
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Lumina",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 26.sp,
                            letterSpacing = (-0.5).sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(
                    onClick = onOpenSearch,
                    modifier = Modifier.testTag("library_search_shortcut_button")
                ) {
                    Icon(
                        Icons.Rounded.Search,
                        contentDescription = "Search library",
                        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
                        modifier = Modifier.size(21.dp)
                    )
                }
                // Minimal underlined reading streak counter
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { showStreakDialog = true }
                        .padding(horizontal = 8.dp)
                        .testTag("library_streak_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val ringTrack = MaterialTheme.colorScheme.outlineVariant
                    val ringColor = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.size(14.dp)) {
                        drawCircle(ringTrack, style = Stroke(width = 2.dp.toPx()))
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * goalProgress,
                            useCenter = false,
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Butt)
                        )
                    }
                    Text(
                        "${streakDays}d",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(2.dp))
                // Crisp architectural Import button (no generic bubbly pill)
                Surface(
                    onClick = { showImportSheet = true },
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .testTag("library_import_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            "IMPORT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp
                            ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                // Overflow menu (Scan, Folders, API Key, Appearance, App Guide)
                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("library_overflow_menu_button")
                    ) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Library menu",
                            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isScanningStorage) "Scanning…" else "Scan Device") },
                            leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                viewModel.startDeviceStorageScan()
                            },
                            modifier = Modifier.testTag("library_scan_storage_button")
                        )
                        DropdownMenuItem(
                            text = { Text("Folders (${scanFolders.size})") },
                            leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showFoldersDialog = true
                            },
                            modifier = Modifier.testTag("library_chip_folders")
                        )
                        DropdownMenuItem(
                            text = { Text(if (settings.aiApiKey.isNotBlank()) "AI Ready" else "API Key") },
                            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenApiKeys()
                            },
                            modifier = Modifier.testTag("library_apikey_button")
                        )
                        DropdownMenuItem(
                            text = { Text("Theme: ${AppAppearance.fromId(settings.appAppearance).label}") },
                            leadingIcon = { Icon(appearanceIcon, contentDescription = null) },
                            onClick = {
                                viewModel.updateSettings { it.copy(appAppearance = nextAppearance.id) }
                            },
                            modifier = Modifier.testTag("appearance_cycle_button")
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("App Guide") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                onOpenGuide()
                            },
                            modifier = Modifier.testTag("library_guide_button")
                        )
                    }
                }
            }

            // Row 2: Typographic Underline Shelf Tabs + Hairline Rule
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clickable { showFilterSortSheet = true }
                        .padding(end = 12.dp)
                        .testTag("library_filter_sort_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = "Sort and filter",
                        tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        if (activeFilterCount > 0) "FILTER ($activeFilterCount)" else "SORT",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (activeFilterCount > 0) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.7.sp
                        ),
                        color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(16.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                        .padding(start = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorialShelfTab(
                        label = "All",
                        count = allVisibleCount,
                        selected = selectedCollection == "All",
                        onClick = { selectedCollection = "All" }
                    )
                    EditorialShelfTab(
                        label = "Scraped",
                        count = scrapedCount,
                        selected = selectedCollection == "Scraped",
                        onClick = { selectedCollection = "Scraped" },
                        modifier = Modifier.testTag("library_chip_scraped")
                    )
                    collections.forEach { col ->
                        EditorialShelfTab(
                            label = if (col.isLocked) "Locked · ${col.name}" else col.name,
                            count = null,
                            selected = selectedCollection == col.name,
                            onClick = {
                                if (col.isLocked && !unlockedHiddenShelf) {
                                    showPinDialog = true
                                } else {
                                    selectedCollection = col.name
                                }
                            }
                        )
                    }
                    Row(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clickable { showNewCollectionDialog = true }
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = "New collection",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            "New",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 1.dp)
        }

        // Smart Clipboard Import Subtle Prompt (only visible when a URL is copied)
        AnimatedVisibility(visible = clipboardUrl != null) {
            clipboardUrl?.let { url ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Link detected in clipboard", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(url, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                        TextButton(onClick = { onOpenUrlInScraper(url); clipboardUrl = null }) {
                            Text("Scrape")
                        }
                        IconButton(onClick = { clipboardUrl = null }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Active tag indicator pill only when user has filtered by tags from the sheet
        AnimatedVisibility(visible = selectedTags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = true,
                    onClick = { selectedTags = emptySet() },
                    leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(12.dp)) },
                    label = { Text("Clear tags", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                )
                selectedTags.forEach { tag ->
                    FilterChip(
                        selected = true,
                        onClick = { selectedTags = selectedTags - tag },
                        label = { Text("#$tag", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
            }
        }

        // Main Scrollable Shelf + non-shifting floating import/scan/tagging indicator
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Editorial Currently Reading Feature Spread + Recent Reads Shelf
                if (continueBook != null && searchQuery.isBlank() && selectedCollection == "All") {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "hero_continue") {
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            ContinueReadingHeroCard(
                                book = continueBook,
                                eyebrowLabel = if (recentReads.size <= 1 && continueBook.lastReadTimestamp > 0L) {
                                    "RECENT READ · CURRENTLY READING"
                                } else {
                                    "CURRENTLY READING"
                                },
                                onOpen = { onOpenBook(continueBook.id) }
                            )
                            if (recentShelfBooks.isNotEmpty()) {
                                RecentReadsStrip(
                                    books = recentShelfBooks,
                                    onOpen = onOpenBook,
                                    onMore = { bookForOptions = it }
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }

                // Minimalist archival section marker above the book grid
                if (filteredBooks.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "shelf_index_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (selectedCollection == "All") "CATALOGUE" else selectedCollection.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${filteredBooks.size} ${if (filteredBooks.size == 1) "VOLUME" else "VOLUMES"}",
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (filteredBooks.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Book, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
                            Text("No books here yet", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                            Text(
                                "Import an EPUB, PDF, TXT, MD, or HTML file—or scrape a web novel in Browser or Studio.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(filteredBooks, key = { it.id }) { book ->
                        BookGridCard(
                            book = book,
                            userMeta = userMetaMap[book.id],
                            onClick = { onOpenBook(book.id) },
                            onMore = { bookForOptions = book }
                        )
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }) {
                    Spacer(Modifier.height(68.dp))
                }
            }

            // Floating overlay pill so header, search bar, collections, sort & tags NEVER jump!
            androidx.compose.animation.AnimatedVisibility(
                visible = isScanningStorage || autoTagStatus.isNotBlank(),
                enter = androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                        )
                        Text(
                            text = if (isScanningStorage) {
                                storageScanProgress.ifBlank { "Scanning folders for EPUB & PDF files…" }
                            } else {
                                autoTagStatus
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    // Import Chooser Sheet: Import by Files OR Import Folder(s)
    if (showImportSheet) {
        ModalBottomSheet(
            onDismissRequest = { showImportSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Import Books", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Choose individual files or add entire folders. Lumina links them instantly without copying files and tags them in the background.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    onClick = {
                        showImportSheet = false
                        filePicker.launch(
                            arrayOf(
                                "application/epub+zip",
                                "application/pdf",
                                "text/plain",
                                "text/html",
                                "text/markdown",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_choice_files")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.InsertDriveFile, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Import by File", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Pick one or more EPUB, PDF, TXT, MD, or HTML files", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Surface(
                    onClick = {
                        showImportSheet = false
                        showFoldersDialog = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_choice_folder")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Import Folder(s)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (scanFolders.isEmpty()) "Add one or multiple book folders for fast scanning"
                                else "${scanFolders.size} folder${if (scanFolders.size == 1) "" else "s"} added — manage or add more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (scanFolders.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Update Library by Folder",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        scanFolders.forEachIndexed { idx, uriStr ->
                            val friendly = remember(uriStr) {
                                DeviceLibraryScanner.formatFolderDisplayName(uriStr).ifBlank { "Folder ${idx + 1}" }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        friendly,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Button(
                                        onClick = {
                                            showImportSheet = false
                                            viewModel.scanSingleFolder(uriStr)
                                        },
                                        enabled = !isScanningStorage,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier.testTag("import_update_folder_$idx")
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Update", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    // Filter & Sort Sheet (keeps the Library header calm and spacious)
    if (showFilterSortSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFilterSortSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Filter & Sort",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    if (selectedSortMode != LibrarySortMode.RECENT || selectedTags.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                selectedSortMode = LibrarySortMode.RECENT
                                selectedTags = emptySet()
                            },
                            modifier = Modifier.testTag("library_filter_reset_button")
                        ) {
                            Text("Reset")
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Sort By",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        LibrarySortMode.entries.forEach { mode ->
                            FilterChip(
                                selected = selectedSortMode == mode,
                                onClick = { selectedSortMode = mode },
                                label = { Text(mode.label, maxLines = 1) },
                                modifier = Modifier.testTag("library_sort_${mode.name.lowercase()}")
                            )
                        }
                    }
                }

                if (availableTags.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Tags & Fandoms",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (selectedTags.isNotEmpty()) {
                                TextButton(
                                    onClick = { selectedTags = emptySet() },
                                    modifier = Modifier.testTag("library_tags_clear_button")
                                ) {
                                    Text("Clear (${selectedTags.size})")
                                }
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            availableTags.forEach { tag ->
                                val isSelected = selectedTags.contains(tag)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        selectedTags = if (isSelected) selectedTags - tag else selectedTags + tag
                                    },
                                    label = { Text("#$tag", maxLines = 1) },
                                    modifier = Modifier.testTag("library_tag_${tag.lowercase().replace(' ', '_')}")
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                OutlinedButton(
                    onClick = {
                        showFilterSortSheet = false
                        showFoldersDialog = true
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("library_filter_manage_folders_button")
                ) {
                    Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Manage Folders (${scanFolders.size})")
                }

                Button(
                    onClick = { showFilterSortSheet = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("library_filter_done_button")
                ) {
                    Text("Done")
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }

    // Interactive Reading Streak & Daily Goal Dialog (explains the "10d" ring pill!)
    if (showStreakDialog) {
        val totalMins = remember(stats) { (stats.sumOf { it.readingSeconds } / 60L).toInt() }
        val totalPages = remember(stats) { stats.sumOf { it.pagesTurned } }
        val goalMins = settings.dailyGoalMinutes.coerceAtLeast(1)
        AlertDialog(
            onDismissRequest = { showStreakDialog = false },
            title = { Text("Reading Streak: $streakDays day${if (streakDays == 1) "" else "s"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "The \"${streakDays}d\" badge tracks how many days in a row you've read in Lumina. The ring fills up as you hit today's reading goal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Today's Goal", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text("$todayMinutes / $goalMins min", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        LinearProgressIndicator(
                            progress = { goalProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("${totalMins}m", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Text("Total Read Time", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("$totalPages", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            Text("Pages Turned", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 45, 60).forEach { mins ->
                            FilterChip(
                                selected = settings.dailyGoalMinutes == mins,
                                onClick = { viewModel.updateSettings { it.copy(dailyGoalMinutes = mins) } },
                                label = { Text("${mins}m goal", maxLines = 1) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showStreakDialog = false }) { Text("Done") }
            }
        )
    }

    // Fast Scan Folders Manager Dialog (supports adding as many folders as desired)
    if (showFoldersDialog) {
        AlertDialog(
            onDismissRequest = { showFoldersDialog = false },
            title = { Text("Book Scan Folders (${scanFolders.size})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add as many folders as you want. Lumina indexes EPUB and PDF references from every selected folder instantly without copying files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (scanFolders.isEmpty()) {
                        Text("No folders selected yet. Tap Add Folder to pick your first one.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            scanFolders.forEach { uriStr ->
                                val friendly = remember(uriStr) {
                                    DeviceLibraryScanner.formatFolderDisplayName(uriStr)
                                }
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(friendly, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                    IconButton(
                                        onClick = {
                                            showFoldersDialog = false
                                            viewModel.scanSingleFolder(uriStr)
                                        },
                                        enabled = !isScanningStorage
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = "Update $friendly", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { viewModel.removeScanFolderUri(uriStr) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Remove folder", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = { showInternalFolderPicker = true },
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.testTag("folders_add_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (scanFolders.isEmpty()) "Add Folder" else "Add Another", maxLines = 1)
                        }
                        if (scanFolders.isNotEmpty()) {
                            TextButton(onClick = { viewModel.clearScanFolders() }) {
                                Text("Clear All", maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    shape = RoundedCornerShape(4.dp),
                    onClick = {
                        viewModel.startDeviceStorageScan(forceFullDevice = scanFolders.isEmpty())
                        showFoldersDialog = false
                    }
                ) {
                    Text(if (scanFolders.size > 1) "Scan All (${scanFolders.size})" else if (scanFolders.size == 1) "Scan Folder" else "Full Scan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFoldersDialog = false }) { Text("Close") }
            }
        )
    }

    // Fast path-only Internal Folder Manager (avoids Android SAF freeze on huge folders)
    if (showInternalFolderPicker) {
        InternalFolderPickerDialog(
            onDismiss = { showInternalFolderPicker = false },
            onFolderSelected = { selectedPath ->
                showInternalFolderPicker = false
                viewModel.addScanFolderPath(selectedPath)
            },
            onUseSystemPickerFallback = { folderPicker.launch(null) }
        )
    }

    // New Collection Dialog
    if (showNewCollectionDialog) {
        var name by remember { mutableStateOf("") }
        var isLocked by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showNewCollectionDialog = false },
            title = { Text("New Collection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Collection name") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Lock with PIN", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = isLocked, onCheckedChange = { isLocked = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) viewModel.addCollection(name, isLocked)
                    showNewCollectionDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewCollectionDialog = false }) { Text("Cancel") }
            }
        )
    }

    // PIN Unlock Dialog for Private Shelf
    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Unlock Private Shelf") },
            text = {
                OutlinedTextField(value = pin, onValueChange = { pin = it }, label = { Text("Enter 4-digit PIN (default: 1234)") }, singleLine = true)
            },
            confirmButton = {
                Button(onClick = {
                    if (viewModel.unlockHiddenShelf(pin)) {
                        selectedCollection = "Private Shelf"
                        showPinDialog = false
                    }
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { showPinDialog = false }) { Text("Cancel") }
            }
        )
    }

    // Book Options / Metadata Editor Dialog
    bookForOptions?.let { book ->
        val existingMeta = userMetaMap[book.id] ?: BookUserMeta()
        var title by remember { mutableStateOf(book.title) }
        var author by remember { mutableStateOf(book.author) }
        var tags by remember { mutableStateOf(book.tags) }
        var collection by remember { mutableStateOf(book.collectionName) }
        var isHidden by remember { mutableStateOf(book.isHidden) }
        var statusName by remember { mutableStateOf(existingMeta.status) }
        var starRating by remember { mutableStateOf(existingMeta.rating) }
        var privateNote by remember { mutableStateOf(existingMeta.note) }

        AlertDialog(
            onDismissRequest = { bookForOptions = null },
            title = { Text("Book Details & Actions") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Reading Status", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BookReadingStatus.entries.forEach { st ->
                            FilterChip(
                                selected = statusName.equals(st.name, ignoreCase = true),
                                onClick = { statusName = st.name },
                                label = { Text(st.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rating", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                        (1..5).forEach { star ->
                            IconButton(
                                onClick = { starRating = if (starRating == star) 0 else star },
                                modifier = Modifier.testTag("book_rate_star_$star")
                            ) {
                                Icon(
                                    imageVector = if (star <= starRating) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = "Rate $star stars",
                                    tint = if (star <= starRating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = collection, onValueChange = { collection = it }, label = { Text("Collection") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(
                        value = privateNote,
                        onValueChange = { privateNote = it },
                        label = { Text("Private Notes") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Move to Private Shelf", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        TextButton(onClick = { viewModel.autoTagBook(book); bookForOptions = null }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Auto-Tag", maxLines = 1)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val md = viewModel.getHighlightsMarkdown(book.id)
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/markdown"
                                    putExtra(Intent.EXTRA_SUBJECT, "${book.title} — Highlights")
                                    putExtra(Intent.EXTRA_TEXT, md)
                                }
                                context.startActivity(Intent.createChooser(sendIntent, "Export Highlights (Markdown)"))
                            }
                            bookForOptions = null
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export MD", maxLines = 1)
                        }
                        if (book.filePath.endsWith(".epub", ignoreCase = true) && File(book.filePath).exists()) {
                            TextButton(onClick = {
                                scope.launch {
                                    val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        com.example.engine.EpubMetadataWriter.updateMetadata(
                                            epubFile = File(book.filePath),
                                            newTitle = title,
                                            newAuthor = author,
                                            newDescription = privateNote.ifBlank { book.description }
                                        )
                                    }
                                    viewModel.updateBookMetadata(book, title, author, tags, collection, isHidden)
                                    viewModel.showToast(res.getOrElse { "EPUB write failed: ${it.message}" })
                                }
                                bookForOptions = null
                            }) {
                                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Write OPF", maxLines = 1)
                            }
                        }
                        if (book.sourceUrl.isNotBlank()) {
                            TextButton(onClick = { viewModel.checkNovelUpdates(book); bookForOptions = null }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Update", maxLines = 1)
                            }
                        }
                        if (book.lastReadTimestamp > 0L) {
                            TextButton(onClick = {
                                viewModel.clearBookRecentRead(book.id)
                                bookForOptions = null
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear Recent", maxLines = 1)
                            }
                        }
                        TextButton(onClick = { viewModel.deleteBook(book); bookForOptions = null }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = MaterialTheme.colorScheme.error, maxLines = 1)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateBookMetadata(book, title, author, tags, collection, isHidden)
                    viewModel.updateBookUserMeta(
                        book.id,
                        BookUserMeta(status = statusName, rating = starRating, note = privateNote)
                    )
                    bookForOptions = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { bookForOptions = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun EditorialShelfTab(
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (count != null) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(if (selected) 28.dp else 0.dp)
                .height(2.dp)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
        )
    }
}

@Composable
private fun BookCoverFrame(
    book: BookEntity,
    modifier: Modifier = Modifier,
    showOverlayTag: Boolean = false,
    onMore: (() -> Unit)? = null,
) {
    val coverModel: Any? = when {
        book.builtInCoverKey == "lighthouse" -> R.drawable.img_cover_lighthouse
        book.builtInCoverKey == "eclipse" -> R.drawable.img_cover_eclipse
        book.coverPath.isNotBlank() && File(book.coverPath).exists() -> File(book.coverPath)
        else -> null
    }
    val coverGradient = remember(book.title) {
        val palettes = listOf(
            Color(0xFF2B2420) to Color(0xFF1A1512),
            Color(0xFF3E2622) to Color(0xFF221310),
            Color(0xFF20302A) to Color(0xFF121C18),
            Color(0xFF2E2920) to Color(0xFF1B1711),
            Color(0xFF292633) to Color(0xFF17151E),
            Color(0xFF212B30) to Color(0xFF12181C)
        )
        val idx = abs(book.title.hashCode()) % palettes.size
        Brush.linearGradient(colors = listOf(palettes[idx].first, palettes[idx].second))
    }
    Box(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(3.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    ) {
        if (coverModel != null) {
            AsyncImage(
                model = coverModel,
                contentDescription = "${book.title} cover",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(coverGradient)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        book.seriesName.ifBlank { book.tags.substringBefore(',').trim().ifBlank { "FOLIO" } }.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
                        color = Color(0xFFD89D6A),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .width(22.dp)
                                .height(1.dp)
                                .background(Color(0xFFD89D6A).copy(alpha = 0.65f))
                        )
                        Text(
                            book.title,
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = 16.sp, lineHeight = 20.sp),
                            color = Color(0xFFF3EDE2),
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        book.author.ifBlank { "Unknown" }.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                        color = Color(0xFFC4BBAF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        // Physical clothbound spine crease along left edge
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxHeight()
                .width(10.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.30f),
                            Color.White.copy(alpha = 0.14f),
                            Color.Transparent
                        )
                    )
                )
        )
        // Fine archival border around the physical book jacket
        Surface(
            color = Color.Transparent,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
            shape = RoundedCornerShape(3.dp),
            modifier = Modifier.fillMaxSize()
        ) {}
        if (showOverlayTag && book.seriesName.isNotBlank()) {
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(2.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
            ) {
                Text(
                    "VOL. ${book.seriesIndex.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF3EDE2),
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        if (onMore != null) {
            IconButton(
                onClick = onMore,
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "Book options",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: BookEntity,
    eyebrowLabel: String = "CURRENTLY READING",
    onOpen: () -> Unit,
) {
    val progress = if (book.totalChapters > 0) {
        ((book.lastChapterIndex + 0.35f) / book.totalChapters).coerceIn(0f, 1f)
    } else 0f
    val pct = (progress * 100).toInt()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(vertical = 4.dp)
            .testTag("hero_continue_card"),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookCoverFrame(
            book = book,
            modifier = Modifier.width(108.dp)
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                eyebrowLabel,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
                color = MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    book.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    book.author.ifBlank { "Unknown Author" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "CH. ${book.lastChapterIndex + 1} / ${book.totalChapters.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
            Button(
                onClick = onOpen,
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 40.dp)
            ) {
                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text(
                    "CONTINUE",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp
                    )
                )
            }
        }
    }
}

@Composable
private fun RecentReadsStrip(
    books: List<BookEntity>,
    onOpen: (Long) -> Unit,
    onMore: (BookEntity) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("recent_reads_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "RECENT READS",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "${books.size} RECENT",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(end = 4.dp)
        ) {
            rowItems(books, key = { "recent_${it.id}" }) { book ->
                val progress = if (book.totalChapters > 0) {
                    ((book.lastChapterIndex + 0.1f) / book.totalChapters).coerceIn(0f, 1f)
                } else 0f
                val whenLabel = remember(book.lastReadTimestamp) {
                    formatRelativeReadTime(book.lastReadTimestamp)
                }
                Surface(
                    onClick = { onOpen(book.id) },
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                    modifier = Modifier
                        .width(214.dp)
                        .testTag("recent_read_card_${book.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BookCoverFrame(
                            book = book,
                            modifier = Modifier.width(54.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = whenLabel.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    letterSpacing = 0.7.sp
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                            Text(
                                text = book.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (book.totalChapters > 0) {
                                    "Ch. ${book.lastChapterIndex + 1}/${book.totalChapters}"
                                } else {
                                    book.author.ifBlank { "In progress" }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            LinearProgressIndicator(
                                progress = { progress },
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                            )
                        }
                        IconButton(
                            onClick = { onMore(book) },
                            modifier = Modifier.testTag("recent_read_more_${book.id}")
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Recent book options",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatRelativeReadTime(timestampMs: Long): String {
    if (timestampMs <= 0L) return "In progress"
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diff / 60_000L
    val hours = diff / 3_600_000L
    val days = diff / 86_400_000L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "${mins}m ago"
        hours < 24L -> "${hours}h ago"
        days < 7L -> "${days}d ago"
        else -> "${days / 7L}w ago"
    }
}

@Composable
private fun BookGridCard(
    book: BookEntity,
    userMeta: BookUserMeta? = null,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val progress = if (book.totalChapters > 0) {
        ((book.lastChapterIndex + 0.1f) / book.totalChapters).coerceIn(0f, 1f)
    } else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            BookCoverFrame(
                book = book,
                showOverlayTag = true,
                onMore = onMore,
                modifier = Modifier.fillMaxWidth()
            )
            // Thin reading-progress rule tucked flush against the bottom cover edge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(2.dp)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                book.title,
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 15.sp, lineHeight = 19.sp),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                book.author.ifBlank { "Unknown" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val metaParts = buildList {
                if (book.wordCount > 0) add(DeviceLibraryScanner.formatWordCount(book.wordCount))
                if (userMeta != null && userMeta.rating > 0) add("★${userMeta.rating}")
                else if (book.fileSizeBytes > 0L) add(DeviceLibraryScanner.formatFileSize(book.fileSizeBytes))
                val statusLabel = userMeta?.let { BookReadingStatus.fromName(it.status)?.label }
                if (statusLabel != null && statusLabel != "Reading") add(statusLabel)
            }
            if (metaParts.isNotEmpty()) {
                Text(
                    metaParts.joinToString(" · ").uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: android.net.Uri): String {
    return runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "imported_book.epub"
}
