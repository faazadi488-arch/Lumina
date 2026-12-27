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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
    var showTagsRow by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showStreakDialog by remember { mutableStateOf(false) }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var showFoldersDialog by remember { mutableStateOf(false) }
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

    // Aggregate top AO3/fandom/genre tags across visible library
    val availableTags = remember(books, unlockedHiddenShelf) {
        val counts = linkedMapOf<String, Int>()
        books.filter { !it.isHidden || unlockedHiddenShelf }.forEach { b ->
            b.tags.split(',').map { it.trim() }.filter { it.length in 2..36 }.forEach { tag ->
                val existingKey = counts.keys.firstOrNull { it.equals(tag, ignoreCase = true) } ?: tag
                counts[existingKey] = (counts[existingKey] ?: 0) + 1
            }
        }
        counts.entries.sortedByDescending { it.value }.map { it.key }.take(28)
    }

    val filteredBooks = remember(books, searchQuery, selectedCollection, selectedTags, selectedSortMode, unlockedHiddenShelf) {
        val rawTokens = searchQuery.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        val tagTokens = rawTokens
            .filter { it.startsWith("#") || it.startsWith("tag:", ignoreCase = true) }
            .map { it.removePrefix("#").removePrefix("tag:").removePrefix("TAG:").lowercase().trim() }
            .filter { it.isNotBlank() }
        val freeTokens = rawTokens
            .filterNot { it.startsWith("#") || it.startsWith("tag:", ignoreCase = true) }
            .joinToString(" ")
            .lowercase()
            .trim()

        val matches = books.filter { book ->
            val hiddenAllowed = !book.isHidden || unlockedHiddenShelf
            val isScraped = book.sourceUrl.isNotBlank() || book.collectionName.equals("Web Novels", true)
            val matchesCollection = when (selectedCollection) {
                "All" -> hiddenAllowed
                "Scraped" -> hiddenAllowed && isScraped
                "Private Shelf" -> book.isHidden && unlockedHiddenShelf
                else -> hiddenAllowed && book.collectionName.equals(selectedCollection, ignoreCase = true)
            }
            val bookTagsLower = book.tags.split(',').map { it.trim().lowercase() }.filter { it.isNotBlank() }
            val matchesSelectedTags = selectedTags.isEmpty() || selectedTags.all { sel ->
                bookTagsLower.any { it.contains(sel.lowercase()) }
            }
            val matchesTagQuery = tagTokens.isEmpty() || tagTokens.all { tt ->
                bookTagsLower.any { it.contains(tt) }
            }
            val matchesQuery = freeTokens.isEmpty() ||
                book.title.lowercase().contains(freeTokens) ||
                book.author.lowercase().contains(freeTokens) ||
                book.tags.lowercase().contains(freeTokens) ||
                book.seriesName.lowercase().contains(freeTokens)
            matchesCollection && matchesSelectedTags && matchesTagQuery && matchesQuery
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

    val continueBook = remember(books, unlockedHiddenShelf) {
        books.firstOrNull { !it.isHidden || unlockedHiddenShelf }
    }

    val nextAppearance = when (AppAppearance.fromId(settings.appAppearance)) {
        AppAppearance.DARK -> AppAppearance.OLED
        AppAppearance.OLED -> AppAppearance.GREY
        AppAppearance.GREY -> AppAppearance.LIGHT
        AppAppearance.LIGHT -> AppAppearance.EINK
        AppAppearance.EINK -> AppAppearance.DARK
    }
    val appearanceIcon = when (AppAppearance.fromId(settings.appAppearance)) {
        AppAppearance.DARK -> Icons.Rounded.DarkMode
        AppAppearance.OLED -> Icons.Rounded.Contrast
        AppAppearance.GREY -> Icons.Rounded.Tonality
        AppAppearance.LIGHT -> Icons.Rounded.LightMode
        AppAppearance.EINK -> Icons.Rounded.Contrast
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Spacious Two-Row Editorial Top Header (never crushes title on narrow phones)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Lumina",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                // Interactive daily reading streak pill (tap to view streak, progress & daily goal)
                Surface(
                    onClick = { showStreakDialog = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier.testTag("library_streak_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val ringTrack = MaterialTheme.colorScheme.outlineVariant
                        val ringColor = MaterialTheme.colorScheme.primary
                        Canvas(modifier = Modifier.size(16.dp)) {
                            drawCircle(ringTrack, style = Stroke(width = 2.8.dp.toPx()))
                            drawArc(
                                color = ringColor,
                                startAngle = -90f,
                                sweepAngle = 360f * goalProgress,
                                useCenter = false,
                                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                            )
                        }
                        Text(
                            "${streakDays}d",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
                // Primary Import pill button — opens File vs. Folder chooser sheet
                Surface(
                    onClick = { showImportSheet = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .testTag("library_import_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "Import",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Secondary Quick Action Bar (cleanly spaced, scrolls gracefully on tiny screens)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = settings.aiApiKey.isNotBlank(),
                    onClick = onOpenApiKeys,
                    leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (settings.aiApiKey.isNotBlank()) "AI Ready" else "API Key", maxLines = 1) },
                    modifier = Modifier.testTag("library_apikey_button")
                )
                FilterChip(
                    selected = isScanningStorage,
                    onClick = { viewModel.startDeviceStorageScan() },
                    leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Scan", maxLines = 1) },
                    modifier = Modifier.testTag("library_scan_storage_button")
                )
                FilterChip(
                    selected = false,
                    onClick = onOpenGuide,
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Guide", maxLines = 1) },
                    modifier = Modifier.testTag("library_guide_button")
                )
                FilterChip(
                    selected = false,
                    onClick = { viewModel.updateSettings { it.copy(appAppearance = nextAppearance.id) } },
                    leadingIcon = { Icon(appearanceIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(AppAppearance.fromId(settings.appAppearance).label, maxLines = 1) },
                    modifier = Modifier.testTag("appearance_cycle_button")
                )
            }
        }

        // Smart Clipboard Import Subtle Prompt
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

        // Clean Search Pill
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
                            if (searchQuery.isEmpty()) {
                                Text("Search title, author, or #tag / tag:fandom…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("library_search_input")
                )
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Calm Collections Filter Row (includes Scraped, Folders & collapsible AO3 Tags toggle)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedCollection == "All",
                onClick = { selectedCollection = "All" },
                label = { Text("All (${books.count { !it.isHidden || unlockedHiddenShelf }})", maxLines = 1) }
            )
            FilterChip(
                selected = selectedCollection == "Scraped",
                onClick = { selectedCollection = "Scraped" },
                label = { Text("Scraped ($scrapedCount)", maxLines = 1) },
                modifier = Modifier.testTag("library_chip_scraped")
            )
            FilterChip(
                selected = scanFolders.isNotEmpty(),
                onClick = { showFoldersDialog = true },
                leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) },
                label = { Text("Folders (${scanFolders.size})", maxLines = 1) },
                modifier = Modifier.testTag("library_chip_folders")
            )
            if (availableTags.isNotEmpty()) {
                FilterChip(
                    selected = showTagsRow || selectedTags.isNotEmpty(),
                    onClick = { showTagsRow = !showTagsRow },
                    label = {
                        Text(
                            if (selectedTags.isNotEmpty()) "Tags (${selectedTags.size})" else "Tags",
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("library_chip_tags_toggle")
                )
            }
            collections.forEach { col ->
                FilterChip(
                    selected = selectedCollection == col.name,
                    onClick = {
                        if (col.isLocked && !unlockedHiddenShelf) {
                            showPinDialog = true
                        } else {
                            selectedCollection = col.name
                        }
                    },
                    leadingIcon = if (col.isLocked) {
                        { Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp)) }
                    } else null,
                    label = { Text(col.name, maxLines = 1) }
                )
            }
            FilterChip(
                selected = false,
                onClick = { showNewCollectionDialog = true },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("New", maxLines = 1) }
            )
        }

        // Compact Sort Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Sort,
                contentDescription = "Sort books",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            LibrarySortMode.entries.forEach { mode ->
                FilterChip(
                    selected = selectedSortMode == mode,
                    onClick = { selectedSortMode = mode },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall, maxLines = 1) },
                    modifier = Modifier.testTag("library_sort_${mode.name.lowercase()}")
                )
            }
        }

        // Collapsible AO3-style Tag & Fandom Filter Chips (saves vertical space until needed)
        AnimatedVisibility(visible = availableTags.isNotEmpty() && (showTagsRow || selectedTags.isNotEmpty())) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectedTags.isNotEmpty()) {
                    FilterChip(
                        selected = true,
                        onClick = { selectedTags = emptySet() },
                        leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(12.dp)) },
                        label = { Text("Clear (${selectedTags.size})", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
                availableTags.forEach { tag ->
                    val isSelected = selectedTags.contains(tag)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            selectedTags = if (isSelected) selectedTags - tag else selectedTags + tag
                        },
                        label = { Text("#$tag", style = MaterialTheme.typography.labelSmall, maxLines = 1) }
                    )
                }
            }
        }

        // Main Scrollable Shelf + non-shifting floating import/scan/tagging indicator
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 152.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                // Editorial Continue Reading Hero Card
                if (continueBook != null && searchQuery.isBlank() && selectedCollection == "All") {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "hero_continue") {
                        ContinueReadingHeroCard(
                            book = continueBook,
                            onOpen = { onOpenBook(continueBook.id) }
                        )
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
                Spacer(Modifier.height(8.dp))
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
                                    runCatching { Uri.parse(uriStr).lastPathSegment?.substringAfterLast(':').orEmpty() }.getOrDefault(uriStr)
                                        .ifBlank { uriStr }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(friendly, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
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
                            onClick = { folderPicker.launch(null) },
                            shape = RoundedCornerShape(12.dp),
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
                Button(onClick = {
                    viewModel.startDeviceStorageScan(forceFullDevice = scanFolders.isEmpty())
                    showFoldersDialog = false
                }) {
                    Text(if (scanFolders.size > 1) "Scan All (${scanFolders.size})" else if (scanFolders.size == 1) "Scan Folder" else "Full Scan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showFoldersDialog = false }) { Text("Close") }
            }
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
private fun ContinueReadingHeroCard(
    book: BookEntity,
    onOpen: () -> Unit,
) {
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_library_banner) else null
    val progress = if (book.totalChapters > 0) {
        ((book.lastChapterIndex + 0.35f) / book.totalChapters).coerceIn(0f, 1f)
    } else 0f

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(22.dp),
        tonalElevation = 4.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 172.dp)
            .testTag("hero_continue_card")
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = R.drawable.img_library_banner,
                contentDescription = "Reading desk banner",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xEC0D1017),
                                Color(0xC20D1017),
                                Color(0x400D1017)
                            )
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "CONTINUE READING",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFF5B041)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        book.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color(0xFFEDE6D8),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${book.author} · Ch. ${book.lastChapterIndex + 1} of ${book.totalChapters.coerceAtLeast(1)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFC2C6D4)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onOpen,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFFF5B041),
                            contentColor = Color(0xFF231600)
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Read & Listen", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    LinearProgressIndicator(
                        progress = { progress },
                        color = Color(0xFFF5B041),
                        trackColor = Color.White.copy(alpha = 0.22f),
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun BookGridCard(
    book: BookEntity,
    userMeta: BookUserMeta? = null,
    onClick: () -> Unit,
    onMore: () -> Unit,
) {
    val coverModel: Any? = when {
        book.builtInCoverKey == "lighthouse" -> R.drawable.img_cover_lighthouse
        book.builtInCoverKey == "eclipse" -> R.drawable.img_cover_eclipse
        book.coverPath.isNotBlank() && File(book.coverPath).exists() -> File(book.coverPath)
        else -> null
    }
    val progress = if (book.totalChapters > 0) {
        ((book.lastChapterIndex + 0.1f) / book.totalChapters).coerceIn(0f, 1f)
    } else 0f

    val coverGradient = remember(book.title) {
        val palettes = listOf(
            Color(0xFF1F2A44) to Color(0xFF111622),
            Color(0xFF3A2230) to Color(0xFF1A1017),
            Color(0xFF1D3532) to Color(0xFF0E1B19),
            Color(0xFF3B2B1E) to Color(0xFF1B140E),
            Color(0xFF282342) to Color(0xFF131122),
            Color(0xFF243440) to Color(0xFF10181F)
        )
        val idx = abs(book.title.hashCode()) % palettes.size
        Brush.linearGradient(colors = listOf(palettes[idx].first, palettes[idx].second))
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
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
                                .padding(start = 14.dp, end = 40.dp, top = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                book.seriesName.ifBlank { book.tags.substringBefore(',').trim().ifBlank { "EPUB" } }.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFF5B041),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                book.title,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color(0xFFF6F1E7),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                book.author.ifBlank { "Unknown" },
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFCFC7B8),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (book.seriesName.isNotBlank()) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            "Book ${book.seriesIndex.coerceAtLeast(1)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFF5B041),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
                // High-contrast options button: translucent dark badge over photos, theme tint over placeholders
                IconButton(
                    onClick = onMore,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                ) {
                    if (coverModel != null) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Book options",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Book options",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val metaParts = buildList {
                    if (book.wordCount > 0) add(DeviceLibraryScanner.formatWordCount(book.wordCount))
                    if (book.fileSizeBytes > 0L) add(DeviceLibraryScanner.formatFileSize(book.fileSizeBytes))
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                val topTag = remember(book.tags) {
                    book.tags.split(',').map { it.trim() }.firstOrNull {
                        it.isNotBlank() && !it.equals("EPUB", true) && !it.equals("PDF", true) && !it.equals("Imported", true)
                    }
                }
                val statusLabel = userMeta?.let { BookReadingStatus.fromName(it.status)?.label }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!topTag.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.weight(1f, fill = false)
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
                    if (userMeta != null && userMeta.rating > 0) {
                        Text(
                            "★${userMeta.rating}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    } else if (statusLabel != null && statusLabel != "Reading") {
                        Text(
                            statusLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(CircleShape)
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
