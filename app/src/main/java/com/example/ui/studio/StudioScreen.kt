package com.example.ui.studio

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.CallSplit
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Lock
import kotlinx.coroutines.launch
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.example.data.AiProviderPreset
import com.example.ui.security.AppLockSecurity
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BookEntity
import com.example.data.PronunciationRuleEntity
import com.example.data.ReaderSettings
import com.example.data.ReadingStatEntity
import com.example.data.ScraperJobEntity
import com.example.data.SiteProfileEntity
import com.example.data.VocabEntity
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import com.example.engine.AdaptiveResourceGovernor
import com.example.engine.DeviceLibraryScanner
import com.example.engine.ResourcePolicy
import com.example.engine.ScraperPreview
import com.example.engine.SiteAdapterEngine
import com.example.engine.SiteProfileCatalog
import com.example.ui.LuminaViewModel
import com.example.ui.theme.AppAppearance
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun StudioScreen(
    books: List<BookEntity>,
    stats: List<ReadingStatEntity>,
    vocab: List<VocabEntity>,
    rules: List<PronunciationRuleEntity>,
    jobs: List<ScraperJobEntity>,
    siteProfiles: List<SiteProfileEntity>,
    scraperPreview: ScraperPreview?,
    isScraperBusy: Boolean,
    scraperProgressText: String,
    settings: ReaderSettings,
    viewModel: LuminaViewModel,
    onOpenGuide: () -> Unit,
    onOpenBook: (Long) -> Unit = {},
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Convert & Tools", "Web Scraper", "Audio & Vocab", "Settings & Stats")

    // Pick up URL sent from Library clipboard or Browser "Extract" button, or direct tab jump (e.g. API Key)
    var urlField by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        viewModel.consumePendingStudioTab()?.let { tabIdx ->
            selectedTab = tabIdx.coerceIn(0, tabs.lastIndex)
        }
        viewModel.consumePendingScraperUrl()?.let { url ->
            urlField = url
            selectedTab = 1
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Transparent)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Studio", style = MaterialTheme.typography.headlineLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    "Batch convert, scrape novels, manage API keys, tune TTS & sync.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = selectedTab == 3 || settings.aiApiKey.isNotBlank(),
                onClick = { selectedTab = 3 },
                leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (settings.aiApiKey.isNotBlank()) "AI Ready" else "API Key", maxLines = 1) },
                modifier = Modifier.testTag("studio_header_apikey_chip")
            )
        }

        // Clean Progressive Disclosure Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("studio_tab_$idx")
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (selectedTab) {
                    0 -> ConvertAndEpubToolsTab(books, viewModel)
                    1 -> WebScraperTab(
                        initialUrl = urlField,
                        onUrlChanged = { urlField = it },
                        preview = scraperPreview,
                        isBusy = isScraperBusy,
                        progressText = scraperProgressText,
                        books = books,
                        jobs = jobs,
                        profiles = siteProfiles,
                        settings = settings,
                        viewModel = viewModel,
                        onOpenBook = onOpenBook
                    )
                    2 -> AudioAndVocabTab(rules, vocab, viewModel)
                    3 -> StatsAndSyncTab(stats, settings, viewModel, onOpenGuide)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun ConvertAndEpubToolsTab(
    books: List<BookEntity>,
    viewModel: LuminaViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var customTitle by remember { mutableStateOf("") }
    var customAuthor by remember { mutableStateOf("") }
    val selectedIds = remember { mutableStateListOf<Long>() }
    var mergeTitle by remember { mutableStateOf("") }
    var splitStart by remember { mutableStateOf("1") }
    var splitEnd by remember { mutableStateOf("2") }
    var repairStatus by remember { mutableStateOf("") }
    var isRepairing by remember { mutableStateOf(false) }

    val repairPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isRepairing = true
            repairStatus = "Repairing EPUB archive…"
            scope.launch {
                val res = viewModel.repairEpubFromUri(context, uri)
                repairStatus = if (res.success && res.outputFile != null) {
                    "${res.message}\nSaved to: ${res.outputFile.name}"
                } else {
                    res.message
                }
                isRepairing = false
                viewModel.showToast(if (res.success) "EPUB repaired!" else "Repair failed")
            }
        }
    }

    val batchPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importFiles(
                uris = uris,
                getFileName = { uri ->
                    runCatching {
                        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                        }
                    }.getOrNull() ?: "converted_file.txt"
                },
                customTitle = customTitle,
                customAuthor = customAuthor
            )
        }
    }

    StudioCard(title = "Batch Convert to EPUB") {
        Text(
            "Supports EPUB, TXT, MD, HTML, XHTML, FB2 & RTF. Automatically cleans malformed HTML, generates minimalist covers, and skips duplicates.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(value = customTitle, onValueChange = { customTitle = it }, label = { Text("Override Title (single file)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = customAuthor, onValueChange = { customAuthor = it }, label = { Text("Override Author") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = { batchPicker.launch(arrayOf("*/*")) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Pick Files & Convert")
        }
    }

    StudioCard(title = "Merge or Split EPUBs") {
        books.take(8).forEach { b ->
            val checked = selectedIds.contains(b.id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (checked) selectedIds.remove(b.id) else selectedIds.add(b.id)
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(checked = checked, onCheckedChange = {
                    if (checked) selectedIds.remove(b.id) else selectedIds.add(b.id)
                })
                Column(modifier = Modifier.weight(1f)) {
                    Text(b.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${b.totalChapters} ch · ${b.author}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        OutlinedTextField(value = mergeTitle, onValueChange = { mergeTitle = it }, label = { Text("Merged Anthology Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                val chosen = books.filter { selectedIds.contains(it.id) }
                viewModel.mergeBooksToEpub(chosen, mergeTitle)
                selectedIds.clear()
                mergeTitle = ""
            },
            enabled = selectedIds.size >= 2,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.CallMerge, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Merge Selected (${selectedIds.size})")
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = splitStart, onValueChange = { splitStart = it }, label = { Text("From Ch") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = splitEnd, onValueChange = { splitEnd = it }, label = { Text("To Ch") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        OutlinedButton(
            onClick = {
                val target = books.firstOrNull { selectedIds.contains(it.id) } ?: books.firstOrNull()
                if (target != null) {
                    viewModel.splitBookToEpub(target, splitStart.toIntOrNull() ?: 1, splitEnd.toIntOrNull() ?: 1)
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.CallSplit, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Split Selected Range to EPUB")
        }
    }

    StudioCard(title = "Auto-Repair Broken EPUB") {
        Text(
            "Fixes missing or compressed mimetype headers, restores container.xml pointers, and strips illegal XML control characters.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = { repairPicker.launch(arrayOf("application/epub+zip", "application/octet-stream", "*/*")) },
            enabled = !isRepairing,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_repair_epub_button")
        ) {
            Icon(Icons.Rounded.Build, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (isRepairing) "Repairing…" else "Pick EPUB to Auto-Repair")
        }
        if (repairStatus.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    repairStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun WebScraperTab(
    initialUrl: String,
    onUrlChanged: (String) -> Unit,
    preview: ScraperPreview?,
    isBusy: Boolean,
    progressText: String,
    books: List<BookEntity>,
    jobs: List<ScraperJobEntity>,
    profiles: List<SiteProfileEntity>,
    settings: ReaderSettings,
    viewModel: LuminaViewModel,
    onOpenBook: (Long) -> Unit,
) {
    var mirrorUrl by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var startCh by remember { mutableStateOf("1") }
    var endCh by remember { mutableStateOf("10") }
    var wifiOnly by remember { mutableStateOf(true) }
    var showProfiles by remember { mutableStateOf(false) }
    var batchUrlsText by remember { mutableStateOf("") }
    var batchStartCh by remember { mutableStateOf("1") }
    var batchEndCh by remember { mutableStateOf("25") }
    val queuedNovels by viewModel.queuedScrapeNovels.collectAsStateWithLifecycle()

    val matched = remember(initialUrl, profiles) {
        if (initialUrl.isBlank()) null else SiteProfileCatalog.findBestProfile(initialUrl, profiles)
    }

    val context = LocalContext.current
    StudioCard(title = "Web Novel Downloader & Compiler") {
        Text(
            "Tailored selectors for ${SiteProfileCatalog.allProfiles.size} sites (NovelBin, WTR-Lab, NovelFull, Royal Road, AO3, Syosetu, SpaceBattles, & more). Includes backoff/jitter, cookie sharing, boilerplate scrubbing & HTML sanitization.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedButton(
            onClick = {
                val opened = runCatching {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }.isSuccess
                if (!opened) {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }.onFailure {
                        viewModel.showToast("Open Android Battery settings manually to exempt Lumina")
                    }
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_battery_exempt_button")
        ) {
            Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Allow Background Scraping (Battery Exemption)", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedTextField(
            value = initialUrl,
            onValueChange = onUrlChanged,
            label = { Text("Novel TOC or Chapter URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (matched != null) {
            val adapterInfo = remember(initialUrl, profiles) { SiteAdapterEngine.resolveAdapter(initialUrl, profiles) }
            Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        "Dedicated Adapter: ${adapterInfo.strategy.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "${matched.displayName} · ${adapterInfo.strategy.summary}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
            }
        }
        OutlinedTextField(
            value = mirrorUrl,
            onValueChange = { mirrorUrl = it },
            label = { Text("Backup Mirror URL (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = startCh, onValueChange = { startCh = it }, label = { Text("Start Ch") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = endCh, onValueChange = { endCh = it }, label = { Text("End Ch") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Wi-Fi only background updates", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
        }

        com.example.ui.browser.ScrapeSpeedControlPanel(
            settings = settings,
            onUpdateSettings = viewModel::updateSettings
        )

        if (isBusy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    progressText.ifBlank { "Scraping chapters…" },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { viewModel.cancelActiveScrape() },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("studio_scrape_stop_save_button")
                ) {
                    Text("Stop & Save")
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { viewModel.previewNovelUrl(initialUrl, mirrorUrl) },
                enabled = !isBusy && initialUrl.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text("Live Preview", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
                onClick = {
                    viewModel.startScrapeToEpub(
                        url = initialUrl,
                        mirrorUrl = mirrorUrl,
                        title = title,
                        author = author,
                        startChapter = startCh.toIntOrNull() ?: 1,
                        endChapter = endCh.toIntOrNull() ?: 10,
                        wifiOnly = wifiOnly
                    )
                },
                enabled = !isBusy && initialUrl.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Compile EPUB", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (preview != null) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(preview.title, style = MaterialTheme.typography.titleMedium)
                    Text("${preview.author} · ${preview.detectedChapterCount} chapter links · ${preview.repairedIssues} HTML fixes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(preview.sampleExcerpt.take(220), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    // Scrape Several Novels Together (Browser Queue + Multi-URL Paste)
    StudioCard(title = "Scrape Several Novels Together") {
        Text(
            "Automatically scales parallel novels (1–5) from device RAM, battery, and active reading state. Each EPUB is saved to Downloads/Lumina as \"Title (Ch. First–Last)\".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (queuedNovels.isNotEmpty()) {
            Text("Queued from Browser (${queuedNovels.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            queuedNovels.forEach { task ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(task.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${task.chapterLinks.size} detected chapters", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { viewModel.removeFromBatchQueue(task.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove from queue")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { viewModel.clearBatchQueue() }, shape = RoundedCornerShape(12.dp)) {
                    Text("Clear")
                }
                Button(
                    onClick = { viewModel.startBatchScrapeQueue() },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("studio_batch_start_queue_button")
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Scrape All (${queuedNovels.size})")
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        OutlinedTextField(
            value = batchUrlsText,
            onValueChange = { batchUrlsText = it },
            label = { Text("Or paste multiple novel URLs (one per line)") },
            minLines = 3,
            maxLines = 6,
            modifier = Modifier.fillMaxWidth().testTag("studio_batch_urls_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = batchStartCh, onValueChange = { batchStartCh = it }, label = { Text("From Ch") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = batchEndCh, onValueChange = { batchEndCh = it }, label = { Text("To Ch") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Button(
            onClick = {
                viewModel.scrapeMultipleUrlsTogether(
                    rawUrls = batchUrlsText,
                    startChapter = batchStartCh.toIntOrNull() ?: 1,
                    endChapter = batchEndCh.toIntOrNull() ?: 25
                )
            },
            enabled = !isBusy && batchUrlsText.isNotBlank(),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("studio_batch_paste_start_button")
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Scrape Pasted Novels Together")
        }
    }

    // Supported Site Profiles expandable card
    StudioCard(title = "Site Selector Profiles (${SiteProfileCatalog.allProfiles.size})") {
        TextButton(onClick = { showProfiles = !showProfiles }) {
            Text(if (showProfiles) "Hide Built-In Site List" else "Browse All Supported Sites")
        }
        if (showProfiles) {
            SiteProfileCatalog.allProfiles.forEach { p ->
                val adapter = remember(p.domain) { SiteAdapterEngine.resolveAdapter("https://${p.domain}") }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            p.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            adapter.strategy.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    Text("${p.domain} · ${p.bodySelector}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
        }
    }

    // Verified EPUB Check & Live Scraped Content Preview Card
    val scrapedPreview by viewModel.scrapedContentPreview.collectAsStateWithLifecycle()
    scrapedPreview?.let { sp ->
        var expandedChapterIdx by remember(sp.bookId) { mutableIntStateOf(0) }
        StudioCard(title = if (sp.validation.isValid) "EPUB Verified & Content Preview" else "EPUB Check Warning & Preview") {
            Surface(
                color = if (sp.validation.isValid) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        sp.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        sp.validation.summary(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (sp.validation.isValid) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onErrorContainer
                        }
                    )
                }
            }
            if (sp.chapters.isNotEmpty()) {
                sp.chapters.forEach { ch ->
                    val isOpen = expandedChapterIdx == ch.chapterIndex
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedChapterIdx = if (isOpen) -1 else ch.chapterIndex }
                            .padding(vertical = 4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                ch.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "${ch.wordCount} w",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (isOpen && ch.excerpt.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                ch.excerpt,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { viewModel.dismissScrapedPreview() },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("Dismiss") }
                Button(
                    onClick = { onOpenBook(sp.bookId) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).testTag("studio_preview_open_reader_button")
                ) { Text("Open in Reader") }
            }
        }
    }

    // Dedicated shelf showing ALL Scraped Books
    val scrapedBooks = remember(books) {
        books.filter { it.sourceUrl.isNotBlank() || it.collectionName.equals("Web Novels", true) }
    }
    StudioCard(title = "My Scraped Books (${scrapedBooks.size})") {
        if (scrapedBooks.isEmpty()) {
            Text(
                "Books you scrape from Novel Browser or the Web Scraper appear here with chapter count, word length, and file size.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            scrapedBooks.forEach { b ->
                val meta = buildList {
                    add("${b.totalChapters} ch")
                    if (b.wordCount > 0) add(DeviceLibraryScanner.formatWordCount(b.wordCount))
                    if (b.fileSizeBytes > 0L) add(DeviceLibraryScanner.formatFileSize(b.fileSizeBytes))
                }.joinToString(" · ")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBook(b.id) }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(b.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { onOpenBook(b.id) }) {
                        Text("Open")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
        }
    }

    if (jobs.isNotEmpty()) {
        StudioCard(title = "Download Queue (${jobs.size})") {
            jobs.forEach { job ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(job.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${job.status} · Ch. ${job.startChapter}–${job.endChapter}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (job.status == "FAILED") {
                        TextButton(onClick = {
                            viewModel.startScrapeToEpub(job.sourceUrl, job.mirrorUrl, job.title, job.author, job.startChapter, job.endChapter, job.wifiOnly)
                        }) { Text("Retry") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioAndVocabTab(
    rules: List<PronunciationRuleEntity>,
    vocab: List<VocabEntity>,
    viewModel: LuminaViewModel,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pattern by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }

    StudioCard(title = "Pronunciation Dictionary (Regex)") {
        Text(
            "Override character names, acronyms, or foreign words so TTS reads them smoothly.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = pattern, onValueChange = { pattern = it }, label = { Text("Word / Regex") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = replacement, onValueChange = { replacement = it }, label = { Text("Say as") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = isRegex, onCheckedChange = { isRegex = it })
            Text("Regex pattern", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Button(onClick = {
                viewModel.addPronunciationRule(pattern, replacement, isRegex)
                pattern = ""; replacement = ""
            }, shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp)); Text("Add")
            }
        }
        rules.forEach { rule ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = rule.isEnabled, onCheckedChange = { viewModel.togglePronunciationRule(rule) })
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("${rule.pattern} → ${rule.replacement}", style = MaterialTheme.typography.bodyMedium)
                    if (rule.isRegex) Text("REGEX", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { viewModel.ttsEngine.speakPreviewWord(rule.pattern.replace("\\b", "")) }) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Test pronunciation", modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { viewModel.deletePronunciationRule(rule) }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete rule", modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    StudioCard(title = "Saved Vocabulary (${vocab.size})") {
        if (vocab.isEmpty()) {
            Text("Long-press paragraphs in the Reader to save vocabulary with context sentences.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            vocab.forEach { v ->
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${v.word} (${v.targetLanguage})", style = MaterialTheme.typography.titleMedium)
                        Text(v.translation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        if (v.contextSentence.isNotBlank()) {
                            Text(v.contextSentence, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                    IconButton(onClick = { viewModel.deleteVocab(v) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete word", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    val csv = viewModel.repository.exportVocabCsv(ankiTsv = false)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/csv"; putExtra(Intent.EXTRA_TEXT, csv)
                    }, "Export CSV"))
                }
            }) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp)); Text("CSV")
            }
            OutlinedButton(onClick = {
                scope.launch {
                    val tsv = viewModel.repository.exportVocabCsv(ankiTsv = true)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "text/tab-separated-values"; putExtra(Intent.EXTRA_TEXT, tsv)
                    }, "Export Anki Deck"))
                }
            }) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp)); Text("Anki Deck")
            }
        }
    }
}

@Composable
private fun StatsAndSyncTab(
    stats: List<ReadingStatEntity>,
    settings: ReaderSettings,
    viewModel: LuminaViewModel,
    onOpenGuide: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val totalMins = remember(stats) { (stats.sumOf { it.readingSeconds } / 60L).toInt() }
    val totalPages = remember(stats) { stats.sumOf { it.pagesTurned } }
    val streak = remember(stats) { viewModel.currentStreakDays(stats) }

    var davUrl by remember(settings.webDavUrl) { mutableStateOf(settings.webDavUrl) }
    var davUser by remember(settings.webDavUser) { mutableStateOf(settings.webDavUser) }
    var davPass by remember(settings.webDavPass) { mutableStateOf(settings.webDavPass) }

    var apiKeyDraft by remember(settings.aiApiKey) { mutableStateOf(settings.aiApiKey) }
    var modelDraft by remember(settings.aiModel) { mutableStateOf(settings.aiModel) }
    var baseUrlDraft by remember(settings.aiBaseUrl) { mutableStateOf(settings.aiBaseUrl) }
    var showKey by remember { mutableStateOf(false) }
    val activePreset = AiProviderPreset.fromId(settings.aiProvider)

    // Promoted to the TOP so API Key entry is immediately visible!
    StudioCard(title = "AI Provider & API Key", badge = "Free Tiers") {
        Text(
            "Stored locally on your device. Pick a free-tier option (Gemini, Groq, OpenRouter :free, Mistral, or local Ollama) or any paid provider — switch providers, models, or keys anytime.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiProviderPreset.entries.forEach { preset ->
                val chipLabel = if (preset.isFreeTier) "${preset.label} (Free)" else preset.label
                FilterChip(
                    selected = settings.aiProvider == preset.id,
                    onClick = {
                        modelDraft = preset.defaultModel
                        baseUrlDraft = preset.defaultEndpoint
                        viewModel.updateSettings {
                            it.copy(
                                aiProvider = preset.id,
                                aiModel = preset.defaultModel,
                                aiBaseUrl = preset.defaultEndpoint
                            )
                        }
                    },
                    label = { Text(chipLabel) }
                )
            }
        }
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                activePreset.tierNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        OutlinedTextField(
            value = apiKeyDraft,
            onValueChange = { apiKeyDraft = it },
            label = { Text(if (activePreset.requiresKey) "${activePreset.label} API Key" else "API Key (optional)") },
            leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showKey) "Hide key" else "Show key"
                    )
                }
            },
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_api_key_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = modelDraft,
                onValueChange = { modelDraft = it },
                label = { Text("Model ID") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }
        OutlinedTextField(
            value = baseUrlDraft,
            onValueChange = { baseUrlDraft = it },
            label = { Text("Endpoint Base URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    viewModel.updateSettings {
                        it.copy(
                            aiApiKey = apiKeyDraft.trim(),
                            aiModel = modelDraft.trim().ifBlank { activePreset.defaultModel },
                            aiBaseUrl = baseUrlDraft.trim().ifBlank { activePreset.defaultEndpoint }
                        )
                    }
                    viewModel.showToast("Saved ${activePreset.label} settings")
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Save Key") }
            OutlinedButton(
                onClick = {
                    viewModel.updateSettings {
                        it.copy(
                            aiApiKey = apiKeyDraft.trim(),
                            aiModel = modelDraft.trim().ifBlank { activePreset.defaultModel },
                            aiBaseUrl = baseUrlDraft.trim().ifBlank { activePreset.defaultEndpoint }
                        )
                    }
                    viewModel.testAiConnection()
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Test") }
        }
        if (apiKeyDraft.isNotBlank()) {
            TextButton(onClick = {
                apiKeyDraft = ""
                viewModel.updateSettings { it.copy(aiApiKey = "") }
                viewModel.showToast("API key cleared")
            }) {
                Text("Clear Saved Key", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    // Always-accessible Help Guide & Hand Gestures Card
    StudioCard(title = "App Guide & Hand Gestures") {
        Text(
            "Re-open the walkthrough anytime to review reader gestures, the collapsible Read Aloud mini-menu, and automatic novel-to-EPUB scraping.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.updateSettings { it.copy(gesturesEnabled = !it.gesturesEnabled) }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Gesture, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Enable Hand Gestures", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Swipe page/chapter, pinch text size, edge dim & brightness, 2-finger play/pause",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.gesturesEnabled,
                onCheckedChange = { c ->
                    viewModel.updateSettings { it.copy(gesturesEnabled = c) }
                },
                modifier = Modifier.testTag("settings_gestures_switch")
            )
        }
        Button(
            onClick = onOpenGuide,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("settings_open_guide_button")
        ) {
            Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Open App Guide")
        }
    }

    // App-wide Appearance (Dark / Grey / Light)
    StudioCard(title = "App Appearance") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppAppearance.entries.forEach { mode ->
                FilterChip(
                    selected = settings.appAppearance == mode.id,
                    onClick = { viewModel.updateSettings { it.copy(appAppearance = mode.id) } },
                    label = { Text(mode.label) }
                )
            }
        }
    }

    // Optional App Lock (Fingerprint, Face Recognition & Password)
    var newPassword by remember { mutableStateOf("") }
    var showNewPass by remember { mutableStateOf(false) }
    val bioReady = remember { AppLockSecurity.isBiometricAvailable(context) }

    StudioCard(title = "App Lock & Privacy (Optional)") {
        Text(
            "Lock Lumina on launch with fingerprint, face recognition, and/or a password stored as a salted hash on your device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.updateSettings { it.copy(appLockEnabled = !it.appLockEnabled) }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text("Require Unlock on Open", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Switch(
                checked = settings.appLockEnabled,
                onCheckedChange = { c ->
                    viewModel.updateSettings { it.copy(appLockEnabled = c) }
                    viewModel.showToast(if (c) "App lock enabled" else "App lock turned off")
                },
                modifier = Modifier.testTag("studio_app_lock_switch")
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.updateSettings { it.copy(flagSecureEnabled = !it.flagSecureEnabled) }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.VisibilityOff, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Hide App Preview (FLAG_SECURE)", style = MaterialTheme.typography.bodyMedium)
                Text("Blanks screenshots & Recents switcher thumbnail", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = settings.flagSecureEnabled,
                onCheckedChange = { c ->
                    viewModel.updateSettings { it.copy(flagSecureEnabled = c) }
                },
                modifier = Modifier.testTag("studio_flag_secure_switch")
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.updateSettings { it.copy(hapticsEnabled = !it.hapticsEnabled) }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Vibration, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Subtle Haptic Ticks", style = MaterialTheme.typography.bodyMedium)
                Text("Gentle tactile cues on page turns, bookmarks & audio toggles", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = settings.hapticsEnabled,
                onCheckedChange = { c ->
                    viewModel.updateSettings { it.copy(hapticsEnabled = c) }
                },
                modifier = Modifier.testTag("studio_haptics_switch")
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    viewModel.updateSettings { it.copy(appLockBiometricsEnabled = !it.appLockBiometricsEnabled) }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Fingerprint & Face Recognition", style = MaterialTheme.typography.bodyMedium)
                Text(
                    if (bioReady) "Supported on this device" else "Set up biometrics in Android Settings",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = settings.appLockBiometricsEnabled,
                onCheckedChange = { c ->
                    viewModel.updateSettings { it.copy(appLockBiometricsEnabled = c) }
                }
            )
        }
        OutlinedTextField(
            value = newPassword,
            onValueChange = { newPassword = it },
            label = { Text(if (settings.appLockPasswordHash.isNotBlank()) "Change Password / PIN" else "Set Password / PIN") },
            visualTransformation = if (showNewPass) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showNewPass = !showNewPass }) {
                    Icon(
                        imageVector = if (showNewPass) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        contentDescription = if (showNewPass) "Hide password" else "Show password"
                    )
                }
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_app_password_input")
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val trimmed = newPassword.trim()
                    if (trimmed.length < 4) {
                        viewModel.showToast("Use at least 4 characters for your password")
                    } else {
                        val salt = AppLockSecurity.generateSalt()
                        val hash = AppLockSecurity.hashPassword(trimmed, salt)
                        viewModel.updateSettings {
                            it.copy(
                                appLockEnabled = true,
                                appLockSalt = salt,
                                appLockPasswordHash = hash
                            )
                        }
                        newPassword = ""
                        viewModel.showToast("App password saved & lock enabled")
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Save Password") }
            if (settings.appLockPasswordHash.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        viewModel.updateSettings {
                            it.copy(appLockPasswordHash = "", appLockSalt = "")
                        }
                        viewModel.showToast("App password removed")
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) { Text("Clear") }
            }
        }
    }

    // Reading Stats & Heat Map
    StudioCard(title = "Reading Statistics & Heat Map") {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatMetric("Streak", "${streak} days")
            StatMetric("Total Time", "${totalMins}m")
            StatMetric("Pages", "$totalPages")
        }
        Spacer(Modifier.height(6.dp))
        val statMap = remember(stats) { stats.associateBy { it.dateKey } }
        val baseColor = MaterialTheme.colorScheme.outlineVariant
        val accentColor = MaterialTheme.colorScheme.primary
        val today = remember { LocalDate.now() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
        ) {
            val cols = 14
            val rows = 3
            val gap = 6.dp.toPx()
            val cellW = (size.width - gap * (cols - 1)) / cols
            val cellH = (size.height - gap * (rows - 1)) / rows
            for (i in 0 until cols * rows) {
                val daysAgo = (cols * rows - 1) - i
                val dateKey = today.minusDays(daysAgo.toLong()).toString()
                val mins = ((statMap[dateKey]?.readingSeconds ?: 0L) / 60L).toFloat()
                val intensity = (mins / 45f).coerceIn(0f, 1f)
                val col = i / rows
                val row = i % rows
                val color = if (intensity <= 0f) baseColor else accentColor.copy(alpha = 0.28f + intensity * 0.72f)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(col * (cellW + gap), row * (cellH + gap)),
                    size = Size(cellW, cellH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }
        val estWpm = if (totalMins > 0 && totalPages > 0) ((totalPages * 250) / totalMins).coerceIn(80, 900) else 0
        if (estWpm > 0) {
            Text(
                "Estimated Pace: ~$estWpm WPM across $totalPages pages",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        OutlinedButton(
            onClick = {
                val summary = buildString {
                    appendLine("Lumina Reading Stats")
                    appendLine("Streak: $streak days")
                    appendLine("Total Reading Time: ${totalMins}m")
                    appendLine("Pages Turned: $totalPages")
                    if (estWpm > 0) appendLine("Estimated Pace: ~$estWpm WPM")
                }
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "My Lumina Reading Stats")
                    putExtra(Intent.EXTRA_TEXT, summary)
                }
                context.startActivity(Intent.createChooser(share, "Share Reading Stats"))
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_share_stats_button")
        ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Share Reading Stats Summary")
        }
    }

    // WebDAV Cloud Sync & Local Backup
    StudioCard(title = "Backup & WebDAV Sync") {
        OutlinedTextField(value = davUrl, onValueChange = { davUrl = it }, label = { Text("WebDAV JSON URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = davUser, onValueChange = { davUser = it }, label = { Text("User") }, singleLine = true, modifier = Modifier.weight(1f))
            OutlinedTextField(value = davPass, onValueChange = { davPass = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { viewModel.pushWebDavSync(davUrl, davUser, davPass) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp)); Text("Push Sync")
            }
            OutlinedButton(
                onClick = { viewModel.pullWebDavSync(davUrl, davUser, davPass) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Restore") }
        }
        OutlinedButton(
            onClick = {
                scope.launch {
                    val json = viewModel.repository.buildBackupJson()
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"; putExtra(Intent.EXTRA_TEXT, json)
                    }, "Export Backup JSON"))
                }
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("Export Local Backup (JSON)")
        }
    }

    // Smart Resource Governor (live RAM, battery, thermal & concurrency monitor)
    val resourceProfile by AdaptiveResourceGovernor.profileFlow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        AdaptiveResourceGovernor.evaluate(context, forceRefresh = true)
    }
    @OptIn(ExperimentalLayoutApi::class)
    StudioCard(title = "Smart Resource Engine", badge = resourceProfile.tier.label) {
        Text(
            resourceProfile.reasonSummary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
        Text(
            "Automatically gives background scraping and EPUB tagging more workers when your phone has free memory and power, and scales back while you read or battery runs low.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatMetric("Free RAM", "${resourceProfile.freeRamMb} MB")
            StatMetric("Workers", "${resourceProfile.scrapeParallelism}× / ${resourceProfile.taggingConcurrency}×")
            StatMetric("Battery", if (resourceProfile.isCharging) "Charging" else "${resourceProfile.batteryPercent}%")
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ResourcePolicy.entries.forEach { policy ->
                FilterChip(
                    selected = settings.resourceMode == policy.id,
                    onClick = {
                        viewModel.updateSettings { it.copy(resourceMode = policy.id) }
                        AdaptiveResourceGovernor.setUserPolicy(policy.id)
                        AdaptiveResourceGovernor.evaluate(context, forceRefresh = true)
                    },
                    label = { Text(policy.label, maxLines = 1) },
                    modifier = Modifier.testTag("studio_resource_policy_${policy.id}")
                )
            }
        }
    }

    // Storage & Cache Manager
    var cacheInfo by remember { mutableStateOf(com.example.engine.StorageCacheManager.inspect(context)) }
    StudioCard(title = "Storage & Cache Manager") {
        Text(
            "Inspect and clear temporary scrape files, generated quote cards, and cached cover thumbnails.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            StatMetric("Temp", com.example.engine.StorageCacheManager.formatBytes(cacheInfo.tempCacheBytes))
            StatMetric("Covers", com.example.engine.StorageCacheManager.formatBytes(cacheInfo.coverCacheBytes))
            StatMetric("Repaired", com.example.engine.StorageCacheManager.formatBytes(cacheInfo.repairedBytes))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    val freed = com.example.engine.StorageCacheManager.clearTempCache(context)
                    cacheInfo = com.example.engine.StorageCacheManager.inspect(context)
                    viewModel.showToast("Freed ${com.example.engine.StorageCacheManager.formatBytes(freed)} temp cache")
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("studio_clear_temp_cache"),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Clear Temp") }
            OutlinedButton(
                onClick = {
                    val freed = com.example.engine.StorageCacheManager.clearCoverCache(context)
                    cacheInfo = com.example.engine.StorageCacheManager.inspect(context)
                    viewModel.showToast("Freed ${com.example.engine.StorageCacheManager.formatBytes(freed)} cover cache")
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag("studio_clear_cover_cache"),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Clear Covers") }
        }
    }
}

@Composable
private fun StatMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StudioCard(
    title: String,
    badge: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (!badge.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
                content()
            }
        )
    }
}
