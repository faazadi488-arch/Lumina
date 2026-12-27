package com.example.ui.library

import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tonality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.BookEntity
import com.example.data.CollectionEntity
import com.example.data.ReaderSettings
import com.example.data.ReadingStatEntity
import com.example.ui.LuminaViewModel
import com.example.ui.theme.AppAppearance
import java.io.File
import java.time.LocalDate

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
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCollection by remember { mutableStateOf("All") }
    var showNewCollectionDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var bookForOptions by remember { mutableStateOf<BookEntity?>(null) }
    var clipboardUrl by remember { mutableStateOf<String?>(null) }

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

    val streakDays = remember(stats) { viewModel.currentStreakDays(stats) }
    val todayMinutes = remember(stats) {
        val todayKey = LocalDate.now().toString()
        ((stats.firstOrNull { it.dateKey == todayKey }?.readingSeconds ?: 0L) / 60L).toInt()
    }
    val goalProgress = (todayMinutes.toFloat() / settings.dailyGoalMinutes.coerceAtLeast(1)).coerceIn(0f, 1f)

    val filteredBooks = remember(books, searchQuery, selectedCollection, unlockedHiddenShelf) {
        books.filter { book ->
            val hiddenAllowed = !book.isHidden || unlockedHiddenShelf
            val matchesCollection = when (selectedCollection) {
                "All" -> hiddenAllowed
                "Private Shelf" -> book.isHidden && unlockedHiddenShelf
                else -> hiddenAllowed && book.collectionName.equals(selectedCollection, ignoreCase = true)
            }
            val q = searchQuery.trim().lowercase()
            val matchesQuery = q.isEmpty() ||
                book.title.lowercase().contains(q) ||
                book.author.lowercase().contains(q) ||
                book.tags.lowercase().contains(q) ||
                book.seriesName.lowercase().contains(q)
            matchesCollection && matchesQuery
        }
    }

    val continueBook = remember(books, unlockedHiddenShelf) {
        books.firstOrNull { !it.isHidden || unlockedHiddenShelf }
    }

    val nextAppearance = when (AppAppearance.fromId(settings.appAppearance)) {
        AppAppearance.DARK -> AppAppearance.GREY
        AppAppearance.GREY -> AppAppearance.LIGHT
        AppAppearance.LIGHT -> AppAppearance.DARK
    }
    val appearanceIcon = when (AppAppearance.fromId(settings.appAppearance)) {
        AppAppearance.DARK -> Icons.Rounded.DarkMode
        AppAppearance.GREY -> Icons.Rounded.Tonality
        AppAppearance.LIGHT -> Icons.Rounded.LightMode
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Serene Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Lumina",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            // Subtle daily reading streak ring
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val ringTrack = MaterialTheme.colorScheme.outlineVariant
                    val ringColor = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.size(16.dp)) {
                        drawCircle(ringTrack, style = Stroke(width = 3.dp.toPx()))
                        drawArc(
                            color = ringColor,
                            startAngle = -90f,
                            sweepAngle = 360f * goalProgress,
                            useCenter = false,
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    Text("${streakDays}d", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                }
            }
            // Always-accessible App Guide & Gestures button
            IconButton(
                onClick = onOpenGuide,
                modifier = Modifier.testTag("library_guide_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                    contentDescription = "Open app guide",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // One-tap Dark / Grey / Light appearance toggle across entire app
            IconButton(
                onClick = { viewModel.updateSettings { it.copy(appAppearance = nextAppearance.id) } },
                modifier = Modifier.testTag("appearance_cycle_button")
            ) {
                Icon(
                    imageVector = appearanceIcon,
                    contentDescription = "Cycle Dark, Grey, and Light mode",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // Primary Import button
            Surface(
                onClick = {
                    filePicker.launch(
                        arrayOf(
                            "application/epub+zip",
                            "text/plain",
                            "text/html",
                            "text/markdown",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("library_import_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Text("Import", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                }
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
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
                                Text("Search title, author, or tag…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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

        // Calm Collections Filter Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = selectedCollection == "All",
                onClick = { selectedCollection = "All" },
                label = { Text("All (${books.count { !it.isHidden || unlockedHiddenShelf }})") }
            )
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
                    label = { Text(col.name) }
                )
            }
            FilterChip(
                selected = false,
                onClick = { showNewCollectionDialog = true },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(14.dp)) },
                label = { Text("New") }
            )
        }

        // Main Scrollable Shelf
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
                            .padding(vertical = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Book, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(44.dp))
                        Text("No books here yet", style = MaterialTheme.typography.titleMedium)
                        Text("Import an EPUB, TXT, MD, or HTML file—or scrape a web novel in Browser or Studio.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(filteredBooks, key = { it.id }) { book ->
                    BookGridCard(
                        book = book,
                        onClick = { onOpenBook(book.id) },
                        onMore = { bookForOptions = book }
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(16.dp))
            }
        }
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
        var title by remember { mutableStateOf(book.title) }
        var author by remember { mutableStateOf(book.author) }
        var tags by remember { mutableStateOf(book.tags) }
        var collection by remember { mutableStateOf(book.collectionName) }
        var isHidden by remember { mutableStateOf(book.isHidden) }

        AlertDialog(
            onDismissRequest = { bookForOptions = null },
            title = { Text("Edit Metadata & Actions") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = collection, onValueChange = { collection = it }, label = { Text("Collection") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Move to Private Shelf", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = isHidden, onCheckedChange = { isHidden = it })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { viewModel.autoTagBook(book); bookForOptions = null }) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Auto-Tag")
                        }
                        if (book.sourceUrl.isNotBlank()) {
                            TextButton(onClick = { viewModel.checkNovelUpdates(book); bookForOptions = null }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Update")
                            }
                        }
                        TextButton(onClick = { viewModel.deleteBook(book); bookForOptions = null }) {
                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateBookMetadata(book, title, author, tags, collection, isHidden)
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
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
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

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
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
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(book.seriesName.ifBlank { "EPUB" }.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
                IconButton(
                    onClick = onMore,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp)
                ) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Book options", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
