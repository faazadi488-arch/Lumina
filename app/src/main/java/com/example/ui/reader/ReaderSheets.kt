package com.example.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AmbientSoundType
import com.example.data.ChapterEntity
import com.example.data.GlossaryEntryEntity
import com.example.data.HighlightEntity
import com.example.data.ReaderSettings
import com.example.data.ReadingMode
import com.example.data.ReadingProfile
import com.example.ui.theme.AppAppearance
import com.example.ui.theme.HighlightSwatches
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemePreset

@Composable
fun DisplaySettingsSheetContent(
    settings: ReaderSettings,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onApplyProfile: (ReadingProfile) -> Unit,
    readingRulerEnabled: Boolean = false,
    onToggleReadingRuler: (Boolean) -> Unit = {},
    onOpenRsvp: () -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Display & Reading", style = MaterialTheme.typography.headlineMedium)

        // One-tap Profiles
        Text("Reading Profiles", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ReadingProfile.DAY, ReadingProfile.COMMUTE, ReadingProfile.BEDTIME).forEach { profile ->
                FilterChip(
                    selected = settings.profile == profile,
                    onClick = { onApplyProfile(profile) },
                    label = { Text(profile.label) }
                )
            }
        }

        // App-wide Dark / Grey / Light Mode
        Text("App Appearance (All Screens)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppAppearance.entries.forEach { mode ->
                FilterChip(
                    selected = settings.appAppearance == mode.id,
                    onClick = { onUpdate { it.copy(appAppearance = mode.id) } },
                    label = { Text(mode.label) }
                )
            }
        }

        // Reader Canvas Themes (including Matte Grey & OLED Black)
        Text("Page Theme", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ReaderThemePreset.entries.forEach { preset ->
                val selected = settings.themeId == preset.id
                Surface(
                    onClick = { onUpdate { it.copy(themeId = preset.id, profile = ReadingProfile.CUSTOM) } },
                    shape = RoundedCornerShape(14.dp),
                    color = preset.background,
                    modifier = Modifier
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(14.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Aa", color = preset.ink, style = MaterialTheme.typography.titleLarge)
                        Text(preset.label, color = preset.mutedInk, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Font Family
        Text("Typeface", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReaderFontOption.entries.forEach { font ->
                FilterChip(
                    selected = settings.fontId == font.id,
                    onClick = { onUpdate { it.copy(fontId = font.id) } },
                    label = { Text(font.label, fontFamily = font.fontFamily) }
                )
            }
        }

        // Reading Mode quick toggles
        Text("Page Mode & Animation", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReadingMode.entries.forEach { mode ->
                FilterChip(
                    selected = settings.readingMode == mode,
                    onClick = { onUpdate { it.copy(readingMode = mode) } },
                    label = { Text(mode.label) }
                )
            }
        }

        // Sliders
        SettingSliderRow("Font Size", "${settings.fontSizeSp.toInt()} sp", settings.fontSizeSp, 13f..28f) { v ->
            onUpdate { it.copy(fontSizeSp = v) }
        }
        SettingSliderRow("Line Spacing", String.format("%.2fx", settings.lineHeightMultiplier), settings.lineHeightMultiplier, 1.2f..2.1f) { v ->
            onUpdate { it.copy(lineHeightMultiplier = v) }
        }
        SettingSliderRow("Blue-Light Dimmer", "${(settings.warmDimFilter * 100).toInt()}%", settings.warmDimFilter, 0f..0.65f) { v ->
            onUpdate { it.copy(warmDimFilter = v) }
        }
        SettingSliderRow("Auto-Scroll Speed", if (settings.autoScrollSpeed < 0.1f) "Off" else String.format("%.1f", settings.autoScrollSpeed), settings.autoScrollSpeed, 0f..5f) { v ->
            onUpdate { it.copy(autoScrollSpeed = v) }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Typography & ergonomics switches
        SettingToggleRow("Bionic Reading Mode", "Bold leading anchors for fast scanning", settings.bionicReading) { c ->
            onUpdate { it.copy(bionicReading = c) }
        }
        SettingToggleRow("Color-Code Dialogue", "Tint spoken text inside quotation marks", settings.colorCodeDialogue) { c ->
            onUpdate { it.copy(colorCodeDialogue = c) }
        }
        SettingToggleRow("Web Novel Spacing", "Blank lines vs classic indented paragraphs", settings.webNovelSpacing) { c ->
            onUpdate { it.copy(webNovelSpacing = c) }
        }
        SettingToggleRow("Justified Text", "Smooth even margins with balanced spacing", settings.justifyText) { c ->
            onUpdate { it.copy(justifyText = c) }
        }
        SettingToggleRow("Dual-Page Landscape", "Two side-by-side pages on wide screens", settings.dualPageLandscape) { c ->
            onUpdate { it.copy(dualPageLandscape = c) }
        }
        SettingToggleRow("Infinite Scroll Between Chapters", "Keep scrolling smoothly right into the next chapter", settings.infiniteChapterScroll) { c ->
            onUpdate { it.copy(infiniteChapterScroll = c) }
        }
        SettingToggleRow("Hand Gestures", "Swipe page/chapter, pinch font size, edge dim & brightness, 2-finger play/pause", settings.gesturesEnabled) { c ->
            onUpdate { it.copy(gesturesEnabled = c) }
        }
        SettingToggleRow("RTL Reading Direction", "Right-to-left layout for Arabic, Hebrew, or translated manga prose", settings.rtlReading) { c ->
            onUpdate { it.copy(rtlReading = c) }
        }
        SettingToggleRow("Subtle Haptic Ticks", "Gentle tactile feedback on page turns, bookmarks & audio toggles", settings.hapticsEnabled) { c ->
            onUpdate { it.copy(hapticsEnabled = c) }
        }
        SettingToggleRow("Reading Ruler / Focus Line", "Draggable horizontal band dimming surrounding lines for focus", readingRulerEnabled) { c ->
            onToggleReadingRuler(c)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text("RSVP Speed Reading", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SettingSliderRow("RSVP Speed", "${settings.rsvpWpm} WPM", settings.rsvpWpm.toFloat(), 150f..700f) { v ->
            onUpdate { it.copy(rsvpWpm = (v.toInt() / 10) * 10) }
        }
        androidx.compose.material3.Button(
            onClick = onOpenRsvp,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Open RSVP Speed Reader")
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun AudioStudioSheetContent(
    settings: ReaderSettings,
    sleepSecondsRemaining: Int,
    engineMessage: String,
    onUpdate: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onAmbientChange: (AmbientSoundType, Float) -> Unit,
    onStartSleepTimer: (Int) -> Unit,
    onEnableDimLock: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Audio & Glowing TTS", style = MaterialTheme.typography.headlineMedium)
        if (engineMessage.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                Text(
                    text = engineMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        SettingSliderRow("Speech Speed", String.format("%.2fx", settings.ttsSpeed), settings.ttsSpeed, 0.5f..3.0f) { v ->
            onUpdate { it.copy(ttsSpeed = v) }
        }
        SettingSliderRow("Voice Pitch", String.format("%.2f", settings.ttsPitch), settings.ttsPitch, 0.7f..1.4f) { v ->
            onUpdate { it.copy(ttsPitch = v) }
        }

        // Ambient soundscape
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text("Ambient Soundscape", style = MaterialTheme.typography.labelLarge)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AmbientSoundType.entries.forEach { s ->
                FilterChip(
                    selected = settings.ambientSound == s,
                    onClick = { onAmbientChange(s, settings.ambientVolume) },
                    label = { Text(s.label) }
                )
            }
        }
        if (settings.ambientSound != AmbientSoundType.NONE) {
            SettingSliderRow("Ambient Volume", "${(settings.ambientVolume * 100).toInt()}%", settings.ambientVolume, 0.05f..1.0f) { v ->
                onAmbientChange(settings.ambientSound, v)
            }
        }

        // Gradual fade-out sleep timer
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Timer, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Text(
                if (sleepSecondsRemaining > 0) "Sleep Timer · ${sleepSecondsRemaining / 60}m ${sleepSecondsRemaining % 60}s (fade-out)"
                else "Fade-Out Sleep Timer",
                style = MaterialTheme.typography.labelLarge
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "Off", 10 to "10m", 20 to "20m", 45 to "45m").forEach { (mins, label) ->
                FilterChip(
                    selected = (mins == 0 && sleepSecondsRemaining == 0) || (mins > 0 && sleepSecondsRemaining in ((mins - 9) * 60)..(mins * 60)),
                    onClick = { onStartSleepTimer(mins) },
                    label = { Text(label) }
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SettingToggleRow("Auto-Advance to Next Chapter", "When a chapter ends, start reading the next one automatically", settings.ttsAutoNextChapter) { c ->
            onUpdate { it.copy(ttsAutoNextChapter = c) }
        }
        SettingToggleRow("Glowing Word Highlight", "Luminous amber halo tracks each spoken word", settings.ttsGlowEnabled) { c ->
            onUpdate { it.copy(ttsGlowEnabled = c) }
        }
        SettingToggleRow("Dialogue Voice Shift", "Subtle pitch shift for quoted speech", settings.ttsDialogueVoiceShift) { c ->
            onUpdate { it.copy(ttsDialogueVoiceShift = c) }
        }
        val audioCtx = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.material3.OutlinedButton(
            onClick = {
                val opened = runCatching {
                    audioCtx.startActivity(
                        android.content.Intent("com.android.settings.panel.action.MEDIA_OUTPUT")
                            .putExtra("com.android.settings.panel.extra.PACKAGE_NAME", audioCtx.packageName)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.isSuccess
                if (!opened) {
                    runCatching {
                        audioCtx.startActivity(
                            android.content.Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Switch Audio Output / Bluetooth Speaker")
        }
        SettingToggleRow("Smart Clutter Auto-Skip", "Bypass author notes, ***, --- lines", settings.ttsAutoSkipClutter) { c ->
            onUpdate { it.copy(ttsAutoSkipClutter = c) }
        }
        SettingToggleRow("Density Speed Adjust", "Slow slightly on dialogue & dense prose", settings.ttsDensitySpeedAdjust) { c ->
            onUpdate { it.copy(ttsDensitySpeedAdjust = c) }
        }

        // Volume key mode
        Text("Volume Key Action", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("page" to "Flip Page", "sentence" to "Skip Sentence", "off" to "System").forEach { (id, label) ->
                FilterChip(
                    selected = settings.volumeKeysAction == id,
                    onClick = { onUpdate { it.copy(volumeKeysAction = id) } },
                    label = { Text(label) }
                )
            }
        }

        Button(
            onClick = onEnableDimLock,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Enable Dim Screen Lock While Listening")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun ChaptersSheetContent(
    chapters: List<ChapterEntity>,
    currentIndex: Int,
    onSelectChapter: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
    ) {
        Text("Chapters (${chapters.size})", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        LazyColumn(modifier = Modifier.height(360.dp)) {
            itemsIndexed(chapters) { idx, ch ->
                val showArc = ch.arcLabel.isNotBlank() && (idx == 0 || chapters.getOrNull(idx - 1)?.arcLabel != ch.arcLabel)
                if (showArc) {
                    Text(
                        text = ch.arcLabel.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                    )
                }
                val selected = idx == currentIndex
                Surface(
                    onClick = { onSelectChapter(idx) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                ch.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "${ch.wordCount} words" +
                                    (if (ch.isBroken) " · Needs retry" else "") +
                                    (if (ch.isDuplicate) " · Duplicate" else ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (ch.isBroken) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Text("Reading", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ReaderToolsSheetContent(
    bookTitle: String,
    chapterIndex: Int,
    highlights: List<HighlightEntity>,
    glossary: List<GlossaryEntryEntity>,
    summary: String,
    isSummarizing: Boolean,
    targetLanguage: String,
    aiNotice: String,
    chapters: List<ChapterEntity> = emptyList(),
    onJumpToChapter: (Int) -> Unit = {},
    onSelectLanguage: (String) -> Unit,
    onSummarize: () -> Unit,
    onDeleteHighlight: (HighlightEntity) -> Unit,
    onShareQuote: (HighlightEntity) -> Unit,
    onExportMarkdown: () -> Unit,
    onAddGlossary: (term: String, role: String, desc: String, stats: String) -> Unit,
    onUpdateNovel: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(0) }
    var newTerm by remember { mutableStateOf("") }
    var newRole by remember { mutableStateOf("Character") }
    var newStats by remember { mutableStateOf("") }
    var inBookQuery by remember { mutableStateOf("") }
    var useRegex by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Notes, X-Ray & Tools", style = MaterialTheme.typography.headlineMedium)

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Notes", "Glossary & Stats", "Recap & Translate", "Find in Book").forEachIndexed { idx, label ->
                FilterChip(selected = activeTab == idx, onClick = { activeTab = idx }, label = { Text(label) })
            }
        }

        when (activeTab) {
            3 -> {
                OutlinedTextField(
                    value = inBookQuery,
                    onValueChange = { inBookQuery = it },
                    label = { Text(if (useRegex) "Regex pattern in this book" else "Find in this book") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SettingToggleRow("Use Regex Matching", "Enable regular expressions like \\bdragon\\b", useRegex) { useRegex = it }
                val matches = remember(inBookQuery, useRegex, chapters) {
                    val q = inBookQuery.trim()
                    if (q.length < 2) emptyList()
                    else {
                        val regex = if (useRegex) runCatching { Regex(q, RegexOption.IGNORE_CASE) }.getOrNull() else null
                        if (useRegex && regex == null) emptyList()
                        else chapters.mapIndexedNotNull { idx, ch ->
                            val foundRange = if (regex != null) {
                                regex.find(ch.content)?.range
                            } else {
                                val pos = ch.content.indexOf(q, ignoreCase = true)
                                if (pos >= 0) pos until (pos + q.length) else null
                            }
                            if (foundRange != null) {
                                val start = (foundRange.first - 40).coerceAtLeast(0)
                                val end = (foundRange.last + 70).coerceAtMost(ch.content.length)
                                val excerpt = ch.content.substring(start, end).replace('\n', ' ').trim()
                                Triple(idx, ch.title, excerpt)
                            } else null
                        }.take(25)
                    }
                }
                if (inBookQuery.length >= 2 && matches.isEmpty()) {
                    Text(
                        if (useRegex && runCatching { Regex(inBookQuery.trim()) }.isFailure) "Invalid regex pattern."
                        else "No matches found in this book.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                matches.forEach { (idx, chTitle, excerpt) ->
                    Surface(
                        onClick = { onJumpToChapter(idx) },
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("Ch. ${idx + 1} · $chTitle", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            Text("…$excerpt…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                        }
                    }
                }
            }
            0 -> {
                val visible = highlights.filter { it.chapterIndex <= chapterIndex }
                val spoilerHidden = highlights.size - visible.size
                if (spoilerHidden > 0) {
                    Text(
                        "$spoilerHidden future-chapter note(s) hidden (spoiler-free guard).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (visible.isEmpty()) {
                    Text("Long-press any paragraph to save a highlight, note, or bookmark.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                visible.forEach { h ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(HighlightSwatches.getOrElse(h.colorIndex) { HighlightSwatches[0] })
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (h.isBookmark) "Bookmark · Ch. ${h.chapterIndex + 1}" else "Ch. ${h.chapterIndex + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = { onShareQuote(h) }) {
                                    Icon(Icons.Rounded.Share, contentDescription = "Share quote card", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteHighlight(h) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete note", modifier = Modifier.size(18.dp))
                                }
                            }
                            Text("\"${h.selectedText}\"", style = MaterialTheme.typography.bodyMedium)
                            if (h.note.isNotBlank()) {
                                Text(h.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = onExportMarkdown, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Markdown")
                    }
                    TextButton(onClick = onUpdateNovel) {
                        Text("Update Novel")
                    }
                }
            }
            1 -> {
                val visibleGlossary = glossary.filter { it.firstChapterIndex <= chapterIndex }
                visibleGlossary.forEach { g ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(g.term, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(g.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (g.description.isNotBlank()) {
                                Text(g.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (g.statsSummary.isNotBlank()) {
                                Text(g.statsSummary, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Add Character / Stat Entry", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = newTerm, onValueChange = { newTerm = it }, label = { Text("Name / Term") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = newRole, onValueChange = { newRole = it }, label = { Text("Role") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newStats, onValueChange = { newStats = it }, label = { Text("Stats / Level") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Button(
                    onClick = {
                        if (newTerm.isNotBlank()) {
                            onAddGlossary(newTerm, newRole, "", newStats)
                            newTerm = ""; newStats = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Entry")
                }
            }
            2 -> {
                Surface(color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), shape = RoundedCornerShape(12.dp)) {
                    Text(
                        aiNotice.ifBlank { "Add any API key (OpenAI, Groq, Gemini, Claude, OpenRouter, or custom) in Studio → Settings & Stats." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("Translation Language", style = MaterialTheme.typography.labelLarge)
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Spanish", "Japanese", "French", "German", "Korean", "Chinese").forEach { lang ->
                        FilterChip(selected = targetLanguage == lang, onClick = { onSelectLanguage(lang) }, label = { Text(lang) })
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text("Previously on…", style = MaterialTheme.typography.titleMedium)
                Text(
                    summary.ifBlank { "No chapter recap yet. Tap generate for a quick refresher." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(onClick = onSummarize, enabled = !isSummarizing, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isSummarizing) "Generating…" else "Generate Chapter Recap")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
