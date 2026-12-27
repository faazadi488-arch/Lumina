package com.example.ui.browser

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ReaderSettings
import com.example.engine.BrowserPageScanResult
import com.example.engine.DetectedLink

@Composable
fun AutoScrapeSheetContent(
    scan: BrowserPageScanResult,
    isBusy: Boolean,
    progressText: String,
    settings: ReaderSettings,
    onUpdateSettings: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onStartCompile: (
        title: String,
        author: String,
        selectedLinks: List<Pair<String, String>>,
        tocUrl: String?,
        firstChapterUrl: String?,
    ) -> Unit,
    onAddToQueue: (
        title: String,
        author: String,
        selectedLinks: List<Pair<String, String>>,
        tocUrl: String?,
        firstChapterUrl: String?,
    ) -> Unit,
    onCancel: () -> Unit,
    onOpenToc: (String) -> Unit,
) {
    var titleDraft by remember(scan.pageUrl) { mutableStateOf(scan.novelTitle) }
    var authorDraft by remember(scan.pageUrl) { mutableStateOf(scan.author.ifBlank { "Web Novel" }) }
    var activeTab by remember(scan.pageUrl) { mutableIntStateOf(0) } // 0 = Chapters, 1 = Filtered out

    val selectedUrls = remember(scan.pageUrl) {
        mutableStateListOf<String>().apply {
            addAll(scan.chapterLinks.map { it.url })
        }
    }

    val allCandidates = remember(scan.pageUrl) {
        (scan.chapterLinks + scan.skippedLinks)
    }

    val selectedInOrder = remember(selectedUrls.size, selectedUrls.toList(), scan.pageUrl) {
        allCandidates
            .filter { selectedUrls.contains(it.url) }
            .map { it.title to it.url }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto-Detected Chapters", style = MaterialTheme.typography.headlineMedium)
                val siteLabel = scan.matchedSiteName?.let { "$it · " }.orEmpty()
                Text(
                    "${siteLabel}${scan.totalChapters} chapters found · ${scan.totalSkipped} non-chapters skipped",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Text(
            "Downloads the full text of every selected chapter and compiles them into one offline EPUB in your Library.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (scan.dedicatedAdapterLabel.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Text(
                        "Dedicated Scraper: ${scan.dedicatedAdapterLabel}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (scan.dedicatedStrategySummary.isNotBlank()) {
                        Text(
                            scan.dedicatedStrategySummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }

        if (scan.wasReversedToAscending) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(10.dp)) {
                Text(
                    "Auto-ordered from Chapter 1 to latest (site listed newest first).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = titleDraft,
                onValueChange = { titleDraft = it },
                label = { Text("Book Title") },
                singleLine = true,
                modifier = Modifier.weight(1.2f)
            )
            OutlinedTextField(
                value = authorDraft,
                onValueChange = { authorDraft = it },
                label = { Text("Author") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
        }

        // Progress indicator while downloading chapters
        if (isBusy) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            progressText.ifBlank { "Fetching chapter content…" },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = onCancel, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop & Save")
                        }
                    }
                }
            }
        }

        ScrapeSpeedControlPanel(
            settings = settings,
            onUpdateSettings = onUpdateSettings
        )

        // Quick selection pills
        if (scan.chapterLinks.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedUrls.size == scan.chapterLinks.size && scan.chapterLinks.all { selectedUrls.contains(it.url) },
                    onClick = {
                        selectedUrls.clear()
                        selectedUrls.addAll(scan.chapterLinks.map { it.url })
                    },
                    label = { Text("All (${scan.chapterLinks.size})") }
                )
                if (scan.chapterLinks.size > 25) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            selectedUrls.clear()
                            selectedUrls.addAll(scan.chapterLinks.take(25).map { it.url })
                        },
                        label = { Text("First 25") }
                    )
                }
                if (scan.chapterLinks.size > 50) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            selectedUrls.clear()
                            selectedUrls.addAll(scan.chapterLinks.take(50).map { it.url })
                        },
                        label = { Text("First 50") }
                    )
                }
                FilterChip(
                    selected = selectedUrls.isEmpty(),
                    onClick = { selectedUrls.clear() },
                    label = { Text("None") }
                )
            }
        }

        // Chapters vs Skipped non-chapters tabs
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Chapters (${scan.totalChapters})") }
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = { Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Filtered Out (${scan.totalSkipped})") }
            )
        }

        // Scrollable link review list
        val displayedList: List<DetectedLink> = if (activeTab == 0) scan.chapterLinks else scan.skippedLinks
        if (displayedList.isEmpty()) {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (activeTab == 0) {
                            "No inline chapter list on this intro page yet — you can still scrape automatically by following the Table of Contents or Start Reading link."
                        } else {
                            "No clutter or navigation links were filtered out on this page."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (activeTab == 0 && !scan.tocUrl.isNullOrBlank()) {
                        OutlinedButton(onClick = { onOpenToc(scan.tocUrl) }) {
                            Text("Open Table of Contents Page")
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                itemsIndexed(displayedList, key = { idx, item -> "${activeTab}_${idx}_${item.url}" }) { _, item ->
                    val checked = selectedUrls.contains(item.url)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (checked) selectedUrls.remove(item.url) else selectedUrls.add(item.url)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                if (checked) selectedUrls.remove(item.url) else selectedUrls.add(item.url)
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (item.isChapter) FontWeight.Medium else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                item.reason,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (item.isChapter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                }
            }
        }

        // Primary & Batch Queue action buttons
        Text(
            "Saved to Library & Downloads/Lumina as \"${titleDraft.ifBlank { scan.novelTitle }} (Ch. 1–${selectedInOrder.size.coerceAtLeast(1)})\"",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = {
                    onAddToQueue(
                        titleDraft,
                        authorDraft,
                        selectedInOrder,
                        scan.tocUrl,
                        scan.firstChapterUrl
                    )
                },
                enabled = selectedInOrder.isNotEmpty() || !scan.tocUrl.isNullOrBlank() || !scan.firstChapterUrl.isNullOrBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("auto_scrape_queue_button")
            ) {
                Icon(Icons.Rounded.PlaylistAdd, contentDescription = "Add to batch queue", modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(4.dp))
                Text("Queue")
            }
            Button(
                onClick = {
                    onStartCompile(
                        titleDraft,
                        authorDraft,
                        selectedInOrder,
                        scan.tocUrl,
                        scan.firstChapterUrl
                    )
                },
                enabled = !isBusy && (selectedInOrder.isNotEmpty() || !scan.tocUrl.isNullOrBlank() || !scan.firstChapterUrl.isNullOrBlank()),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("auto_scrape_compile_button")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                val btnLabel = when {
                    selectedInOrder.isNotEmpty() -> "Download ${selectedInOrder.size} Ch."
                    !scan.tocUrl.isNullOrBlank() -> "Follow TOC"
                    !scan.firstChapterUrl.isNullOrBlank() -> "Auto-Chain"
                    else -> "Select Chapters"
                }
                Text(btnLabel, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
