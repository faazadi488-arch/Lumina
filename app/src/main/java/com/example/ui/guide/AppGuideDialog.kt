package com.example.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pinch
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.AppAppearance
import kotlinx.coroutines.launch

/**
 * Fullscreen calm onboarding & reference guide.
 * Shown automatically once on first launch, and re-openable anytime from
 * Library (?) or Studio -> Settings & Stats.
 */
@Composable
fun AppGuideDialog(
    currentAppearance: String,
    isFirstRun: Boolean,
    onSelectAppearance: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val pagerState = rememberPagerState(pageCount = { 5 })
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar with Skip / Close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isFirstRun) "Welcome to Lumina" else "App Guide & Gestures",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    if (isFirstRun) {
                        TextButton(onClick = onDismiss, modifier = Modifier.testTag("guide_skip_button")) {
                            Text("Skip")
                        }
                    } else {
                        IconButton(onClick = onDismiss, modifier = Modifier.testTag("guide_close_button")) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close guide")
                        }
                    }
                }

                // Swipeable Pages
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    when (page) {
                        0 -> WelcomePage()
                        1 -> GesturesPage()
                        2 -> AudioMiniMenuPage()
                        3 -> AutoScraperPage()
                        else -> ComfortPrivacyPage(currentAppearance, onSelectAppearance)
                    }
                }

                // Page Indicator Dots
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(5) { idx ->
                        val active = pagerState.currentPage == idx
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(if (active) 24.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                }
                        )
                    }
                }

                // Bottom Navigation Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Text("Back")
                        }
                    }
                    Button(
                        onClick = {
                            if (pagerState.currentPage < 4) {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                            } else {
                                onDismiss()
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("guide_next_done_button")
                    ) {
                        Text(
                            text = if (pagerState.currentPage < 4) "Next" else if (isFirstRun) "Start Reading" else "Done",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuidePageContainer(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(36.dp))
            }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        content()
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WelcomePage() {
    GuidePageContainer(
        icon = Icons.Rounded.AutoStories,
        title = "A Calm Home for Every Story",
        subtitle = "Read EPUBs, listen with glowing word-by-word audio, and save web novels cleanly offline — all in one gentle interface."
    ) {
        GuideTipCard(Icons.Rounded.AutoStories, "Library", "Open EPUBs, organize shelves, import files from your device, or view embedded illustrations full-screen.")
        GuideTipCard(Icons.Rounded.Language, "Browser", "Visit any novel intro or Table of Contents page. Ads are blocked and chapters are detected automatically.")
        GuideTipCard(Icons.Rounded.Tune, "Studio", "Batch-convert files, merge or split EPUBs, customize voice pronunciations, check stats, and tweak settings.")
    }
}

@Composable
private fun GesturesPage() {
    GuidePageContainer(
        icon = Icons.Rounded.Gesture,
        title = "Effortless Hand Gestures",
        subtitle = "Navigate naturally with one thumb or two fingers. You can turn gestures on or off anytime in Display settings."
    ) {
        GuideTipCard(Icons.Rounded.Swipe, "Swipe Left / Right", "Turn pages in paginated mode, or jump between previous and next chapters while scrolling.")
        GuideTipCard(Icons.Rounded.TouchApp, "Tap Sides / Center", "Tap edges to turn pages, tap the center header or footer to show/hide menus, or double-tap to bookmark.")
        GuideTipCard(Icons.Rounded.Pinch, "Pinch & Two-Finger Tap", "Pinch two fingers to resize text live. Tap with two fingers anywhere to quickly play or pause audio.")
        GuideTipCard(Icons.Rounded.BrightnessMedium, "Edge Vertical Swipes", "Slide up/down on the left edge for the warm blue-light filter, or on the right edge for screen brightness.")
        GuideTipCard(Icons.Rounded.BookmarkAdd, "Long-Press Any Paragraph", "Highlight in color, add a spoiler-free note, translate inline, save vocabulary, or share a quote card.")
    }
}

@Composable
private fun AudioMiniMenuPage() {
    GuidePageContainer(
        icon = Icons.Rounded.GraphicEq,
        title = "Glowing Audio & Mini-Menu",
        subtitle = "Tap any paragraph or press Play to listen with word-level highlighting and comfortable bedtime tools."
    ) {
        GuideTipCard(Icons.Rounded.GraphicEq, "Auto-Opening Bottom Menu", "As soon as Read Aloud starts, a sleek mini-menu slides up with Play/Pause, skip, speed, sleep timer, ambient sound, and glow toggles.")
        GuideTipCard(Icons.Rounded.Swipe, "Hide or Summon Anytime", "Swipe down (or tap the arrow) to tuck the audio menu into a tiny glowing pill. Tap the pill or swipe up to summon it right back.")
        GuideTipCard(Icons.Rounded.AutoAwesome, "Voices & Ambient Audio", "Layer rain, fireplace, or café soundscapes, skip author-note clutter automatically, and set custom word pronunciations in Studio.")
    }
}

@Composable
private fun AutoScraperPage() {
    GuidePageContainer(
        icon = Icons.Rounded.Download,
        title = "Automatic Novel to EPUB",
        subtitle = "No copying chapter links one by one. Just open the novel's first page in the Browser."
    ) {
        GuideTipCard(Icons.Rounded.Language, "1. Open Intro or TOC Page", "Navigate to any novel's introduction or Table of Contents page inside the Browser tab.")
        GuideTipCard(Icons.Rounded.AutoAwesome, "2. Automatic Chapter Detection", "Lumina automatically finds all real chapters, sorts them from Chapter 1 upward, and filters out ads, menus, and notices.")
        GuideTipCard(Icons.Rounded.Download, "3. Full Chapters Compiled to EPUB", "Tap Build EPUB to download the full text of every chapter — never just links — and save a clean offline EPUB straight into your Library.")
    }
}

@Composable
private fun ComfortPrivacyPage(
    currentAppearance: String,
    onSelectAppearance: (String) -> Unit,
) {
    GuidePageContainer(
        icon = Icons.Rounded.Lock,
        title = "Your Comfort & Privacy",
        subtitle = "Choose your preferred look right now. Everything stays on your device unless you choose to sync."
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("App Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppAppearance.entries.forEach { mode ->
                        FilterChip(
                            selected = currentAppearance == mode.id,
                            onClick = { onSelectAppearance(mode.id) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }
        GuideTipCard(Icons.Rounded.Lock, "Optional App Lock", "Protect Lumina with fingerprint, face recognition, or a password in Studio → Settings & Stats.")
        GuideTipCard(Icons.Rounded.Key, "Optional BYOK AI Keys", "Plug in your own API key (OpenAI, Groq, Gemini, Claude, OpenRouter, or custom URL) anytime for recaps and inline translations.")
        GuideTipCard(Icons.Rounded.AutoStories, "Find This Guide Again", "Tap the ? icon on your Library screen or visit Studio → Settings & Stats whenever you want a quick refresher.")
    }
}

@Composable
private fun GuideTipCard(
    icon: ImageVector,
    title: String,
    body: String,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
