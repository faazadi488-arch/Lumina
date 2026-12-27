package com.example.ui.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AmbientSoundType
import com.example.data.HighlightEntity
import com.example.data.ReadingMode
import com.example.ui.LuminaViewModel
import com.example.ui.theme.HighlightSwatches
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemePreset
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class ReaderSheet { NONE, CHAPTERS, DISPLAY, AUDIO, TOOLS }

private val READER_FOOTNOTE_REGEX = Regex("""\[\d+\]""")
private val READER_WS_SPLIT_REGEX = Regex("""\s+""")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    bookId: Long,
    viewModel: LuminaViewModel,
    onBack: () -> Unit,
    readerState: com.example.ui.ReaderSessionState,
    ttsState: com.example.engine.TtsUiState,
    settings: com.example.data.ReaderSettings,
    volumeEventFlow: kotlinx.coroutines.flow.SharedFlow<Int>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(bookId) {
        viewModel.openBook(bookId)
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.closeReader() }
    }
    BackHandler {
        viewModel.closeReader()
        onBack()
    }

    val theme = remember(settings.themeId) { ReaderThemePreset.fromId(settings.themeId) }
    val fontOption = remember(settings.fontId) { ReaderFontOption.fromId(settings.fontId) }
    var liveFontSizeSp by remember(settings.fontSizeSp) { mutableFloatStateOf(settings.fontSizeSp) }
    var liveWarmDimFilter by remember(settings.warmDimFilter) { mutableFloatStateOf(settings.warmDimFilter) }

    val chapter = readerState.chapters.getOrNull(readerState.currentChapterIndex)
    val trimEpoch by com.example.engine.AdaptiveResourceGovernor.trimEpoch.collectAsStateWithLifecycle()
    val chapterCacheLimit = remember(bookId, readerState.chapters.size, trimEpoch) {
        com.example.engine.AdaptiveResourceGovernor.evaluate(context).readerChapterCacheLimit
    }
    val liveCacheLimit by rememberUpdatedState(chapterCacheLimit)
    val chapterParagraphCache = remember(readerState.chapters) {
        object : LinkedHashMap<Int, List<String>>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<String>>?): Boolean =
                size > liveCacheLimit
        }
    }
    LaunchedEffect(trimEpoch) {
        if (trimEpoch > 0) chapterParagraphCache.clear()
    }
    fun chapterParagraphs(idx: Int): List<String> {
        if (idx !in readerState.chapters.indices) return emptyList()
        return chapterParagraphCache.getOrPut(idx) {
            viewModel.splitParagraphs(readerState.chapters[idx].content)
        }
    }
    val paragraphs = remember(readerState.chapters, readerState.currentChapterIndex) {
        chapterParagraphs(readerState.currentChapterIndex)
    }

    val haptic = LocalHapticFeedback.current
    val readerFocusRequester = remember { FocusRequester() }
    var showChrome by remember { mutableStateOf(true) }
    var activeSheet by remember { mutableStateOf(ReaderSheet.NONE) }
    var dimLocked by remember { mutableStateOf(false) }
    var showRsvpOverlay by remember { mutableStateOf(false) }
    var readingRulerEnabled by remember { mutableStateOf(false) }
    var rulerCenterFraction by remember { mutableFloatStateOf(0.45f) }
    var searchBackQuery by remember { mutableStateOf<String?>(null) }
    var searchMatchedParagraph by remember { mutableIntStateOf(-1) }
    var zoomedImagePath by remember { mutableStateOf<String?>(null) }
    var footnotePreview by remember { mutableStateOf<String?>(null) }
    // Triple(chapterIndex, paragraphIndex, text)
    var selectedParagraphForAction by remember { mutableStateOf<Triple<Int, Int, String>?>(null) }
    var pageIndex by remember(chapter?.id) { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { runCatching { readerFocusRequester.requestFocus() } }

    // Collapsible floating TTS mini-menu state (auto-opens when TTS begins speaking!)
    var ttsMenuActive by remember { mutableStateOf(false) }
    var ttsMenuCollapsed by remember { mutableStateOf(false) }
    var wasTtsPlaying by remember { mutableStateOf(false) }
    LaunchedEffect(ttsState.isPlaying) {
        if (ttsState.isPlaying && !wasTtsPlaying) {
            ttsMenuActive = true
            ttsMenuCollapsed = false
        }
        wasTtsPlaying = ttsState.isPlaying
    }

    // Gesture feedback HUD pill state
    var gestureHudText by remember { mutableStateOf("") }
    var gestureHudToken by remember { mutableIntStateOf(0) }
    fun flashHud(msg: String) {
        gestureHudText = msg
        gestureHudToken++
    }
    LaunchedEffect(gestureHudToken) {
        if (gestureHudToken > 0) {
            delay(1150L)
            gestureHudText = ""
        }
    }

    // Screen brightness state for right-edge vertical swipe gesture
    val activity = remember(context) { context.findActivity() }
    var screenBrightness by remember {
        val current = activity?.window?.attributes?.screenBrightness ?: -1f
        mutableFloatStateOf(if (current in 0.05f..1f) current else 0.65f)
    }

    val density = LocalDensity.current
    val swipeChapterThresholdPx = with(density) { 100.dp.toPx() }

    val listState = rememberLazyListState()
    val isPaginated = settings.readingMode != ReadingMode.CONTINUOUS_SCROLL
    val useInfiniteScroll = !isPaginated && settings.infiniteChapterScroll
    val paragraphsPerPage = 6
    val totalPages = ((paragraphs.size + paragraphsPerPage - 1) / paragraphsPerPage).coerceAtLeast(1)

    LaunchedEffect(bookId, readerState.chapters.size) {
        if (readerState.chapters.isEmpty()) return@LaunchedEffect
        val jump = viewModel.consumeSearchJump(bookId) ?: return@LaunchedEffect
        searchBackQuery = jump.query
        val targetCh = jump.chapterIndex.coerceIn(0, readerState.chapters.lastIndex)
        if (readerState.currentChapterIndex != targetCh) {
            viewModel.selectChapter(targetCh)
        }
        val chParagraphs = chapterParagraphs(targetCh)
        val needle = jump.query.trim().removePrefix("#").removePrefix("tag:").trim()
        val matchedIdx = if (needle.length >= 2) {
            chParagraphs.indexOfFirst { it.contains(needle, ignoreCase = true) }
        } else -1
        if (matchedIdx >= 0) {
            searchMatchedParagraph = matchedIdx
            delay(120L)
            if (isPaginated) {
                pageIndex = (matchedIdx / paragraphsPerPage).coerceIn(0, (totalPages - 1).coerceAtLeast(0))
            } else {
                listState.animateScrollToItem((matchedIdx + 1).coerceAtLeast(0))
            }
            flashHud("Jumped to \"$needle\"")
            delay(3000L)
            searchMatchedParagraph = -1
        }
    }

    // Contiguous loaded chapter range for Infinite Scroll mode
    var loadedStartChapterIdx by remember(bookId) { mutableIntStateOf(readerState.currentChapterIndex) }
    var loadedEndChapterIdx by remember(bookId) { mutableIntStateOf(readerState.currentChapterIndex) }
    var hasInitializedScrollRange by remember(bookId) { mutableStateOf(false) }

    LaunchedEffect(readerState.chapters.size, readerState.currentChapterIndex) {
        if (readerState.chapters.isEmpty()) return@LaunchedEffect
        val maxIdx = readerState.chapters.lastIndex
        val safeCur = readerState.currentChapterIndex.coerceIn(0, maxIdx)
        if (!hasInitializedScrollRange) {
            hasInitializedScrollRange = true
            loadedStartChapterIdx = safeCur
            loadedEndChapterIdx = safeCur
        } else if (safeCur !in loadedStartChapterIdx..loadedEndChapterIdx) {
            // Explicit jump outside currently loaded range (e.g., chapter picker or swipe gesture)
            loadedStartChapterIdx = safeCur
            loadedEndChapterIdx = safeCur
            listState.scrollToItem(0)
        } else {
            loadedStartChapterIdx = loadedStartChapterIdx.coerceIn(0, maxIdx)
            loadedEndChapterIdx = loadedEndChapterIdx.coerceIn(loadedStartChapterIdx, maxIdx)
        }
    }

    // Helper: compute flat LazyColumn item index of any (chapterIdx, paragraphIdx) inside loaded range
    fun flatIndexForParagraph(targetChIdx: Int, targetPIdx: Int): Int? {
        if (targetChIdx !in loadedStartChapterIdx..loadedEndChapterIdx) return null
        var cursor = 0
        for (c in loadedStartChapterIdx..loadedEndChapterIdx) {
            // Header item for chapter c
            if (c == targetChIdx) {
                return cursor + 1 + targetPIdx.coerceAtLeast(0)
            }
            val pCount = chapterParagraphs(c).size
            cursor += 1 + pCount + 1 // header + paragraphs + end divider/footer
        }
        return null
    }

    fun flatIndexForChapterHeader(targetChIdx: Int): Int? {
        if (targetChIdx !in loadedStartChapterIdx..loadedEndChapterIdx) return null
        var cursor = 0
        for (c in loadedStartChapterIdx..loadedEndChapterIdx) {
            if (c == targetChIdx) return cursor
            val pCount = chapterParagraphs(c).size
            cursor += 1 + pCount + 1
        }
        return null
    }

    // Auto-append next chapter as reader approaches the bottom in Infinite Scroll mode
    LaunchedEffect(useInfiniteScroll, loadedEndChapterIdx, readerState.chapters.size) {
        if (!useInfiniteScroll || readerState.chapters.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to info.totalItemsCount
        }.collect { (lastVisible, total) ->
            if (total > 0 && lastVisible >= total - 5 && loadedEndChapterIdx + 1 < readerState.chapters.size) {
                loadedEndChapterIdx++
            }
        }
    }

    // Track visible chapter while scrolling infinitely and update header/progress silently
    LaunchedEffect(useInfiniteScroll, loadedStartChapterIdx, loadedEndChapterIdx, readerState.chapters.size) {
        if (!useInfiniteScroll || readerState.chapters.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val key = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String ?: return@snapshotFlow null
            when {
                key.startsWith("ch_hdr_") -> key.removePrefix("ch_hdr_").toIntOrNull()
                key.startsWith("ch_end_") -> key.removePrefix("ch_end_").toIntOrNull()
                key.startsWith("p_") -> key.removePrefix("p_").substringBefore("_").toIntOrNull()
                else -> null
            }
        }.collect { visibleChIdx ->
            if (visibleChIdx != null && visibleChIdx in readerState.chapters.indices) {
                viewModel.syncActiveChapterFromScroll(visibleChIdx)
            }
        }
    }

    // When TTS auto-advances to the next chapter, keep infinite scroll seamless & bring it into view
    var lastAutoScrolledTtsChapter by remember(bookId) { mutableIntStateOf(-1) }
    LaunchedEffect(ttsState.chapterIndex, ttsState.isPlaying, useInfiniteScroll) {
        if (!ttsState.isPlaying) {
            lastAutoScrolledTtsChapter = ttsState.chapterIndex
            return@LaunchedEffect
        }
        val chIdx = ttsState.chapterIndex
        if (lastAutoScrolledTtsChapter == -1) {
            lastAutoScrolledTtsChapter = chIdx
            return@LaunchedEffect
        }
        if (chIdx != lastAutoScrolledTtsChapter) {
            lastAutoScrolledTtsChapter = chIdx
            if (useInfiniteScroll && chIdx in readerState.chapters.indices) {
                if (chIdx == loadedEndChapterIdx + 1) {
                    loadedEndChapterIdx = chIdx
                } else if (chIdx !in loadedStartChapterIdx..loadedEndChapterIdx) {
                    loadedStartChapterIdx = chIdx
                    loadedEndChapterIdx = chIdx
                }
                delay(80L)
                flatIndexForChapterHeader(chIdx)?.let { idx ->
                    listState.animateScrollToItem(idx)
                }
            } else if (!isPaginated) {
                listState.scrollToItem(0)
            }
        }
    }

    fun turnPageOrChapter(forward: Boolean) {
        if (isPaginated) {
            if (forward) {
                if (pageIndex < totalPages - 1) {
                    pageIndex++
                    if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.recordPageTurn()
                } else if (readerState.currentChapterIndex + 1 < readerState.chapters.size) {
                    if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.selectChapter(readerState.currentChapterIndex + 1)
                    flashHud("Next chapter")
                }
            } else {
                if (pageIndex > 0) {
                    pageIndex--
                    if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.recordPageTurn()
                } else if (readerState.currentChapterIndex > 0) {
                    if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    viewModel.selectChapter(readerState.currentChapterIndex - 1)
                    flashHud("Previous chapter")
                }
            }
        } else {
            if (forward && readerState.currentChapterIndex + 1 < readerState.chapters.size) {
                if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.selectChapter(readerState.currentChapterIndex + 1)
                flashHud("Next chapter")
            } else if (!forward && readerState.currentChapterIndex > 0) {
                if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                viewModel.selectChapter(readerState.currentChapterIndex - 1)
                flashHud("Previous chapter")
            }
        }
    }

    // Listen to hardware volume keys inside Reader
    LaunchedEffect(volumeEventFlow, settings.volumeKeysAction, isPaginated) {
        volumeEventFlow.collect { delta ->
            when (settings.volumeKeysAction) {
                "sentence" -> if (delta > 0) viewModel.ttsEngine.skipNext() else viewModel.ttsEngine.skipPrev()
                "page" -> {
                    if (isPaginated) {
                        val next = (pageIndex + delta).coerceIn(0, totalPages - 1)
                        if (next != pageIndex) {
                            pageIndex = next
                            viewModel.recordPageTurn()
                        }
                    } else {
                        scope.launch { listState.scrollBy(delta * 520f) }
                        viewModel.recordPageTurn()
                    }
                }
            }
        }
    }

    // Auto-scroll loop for hands-free reading
    LaunchedEffect(settings.autoScrollSpeed, isPaginated, dimLocked) {
        if (!isPaginated && !dimLocked && settings.autoScrollSpeed >= 0.1f) {
            while (isActive) {
                listState.scrollBy(settings.autoScrollSpeed * 1.4f)
                delay(24L)
            }
        }
    }

    // Keep glowing spoken paragraph visible only when user hasn't scrolled far away
    val activeTtsKey = if (useInfiniteScroll) {
        "p_${ttsState.chapterIndex}_${ttsState.paragraphIndex}"
    } else {
        "p_${chapter?.id}_${ttsState.paragraphIndex}"
    }
    val audioParagraphVisible by remember(activeTtsKey) {
        derivedStateOf {
            listState.layoutInfo.visibleItemsInfo.any { it.key == activeTtsKey }
        }
    }

    // Estimated time left (personal WPM)
    val totalBookWords = readerState.book?.wordCount ?: 0
    val chapterWordsLeft = remember(chapter, ttsState.paragraphIndex, pageIndex) {
        val frac = if (isPaginated) (1f - pageIndex.toFloat() / totalPages) else 0.7f
        ((chapter?.wordCount ?: 0) * frac).toInt().coerceAtLeast(20)
    }
    val chapterMinsLeft = (chapterWordsLeft / settings.personalWpm.coerceAtLeast(80)).coerceAtLeast(1)
    val bookMinsLeft = (totalBookWords / settings.personalWpm.coerceAtLeast(80)).coerceAtLeast(1)

    val highlightsByParagraph = remember(readerState.highlights, readerState.currentChapterIndex) {
        readerState.highlights
            .filter { it.chapterIndex == readerState.currentChapterIndex }
            .associateBy { it.paragraphIndex }
    }
    val highlightsByChapterAndParagraph = remember(readerState.highlights) {
        readerState.highlights.associateBy { it.chapterIndex to it.paragraphIndex }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(theme.background)
            .focusRequester(readerFocusRequester)
            .focusable()
            .onKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (keyEvent.key) {
                    Key.PageDown, Key.DirectionRight, Key.Spacebar -> {
                        turnPageOrChapter(forward = true); true
                    }
                    Key.PageUp, Key.DirectionLeft -> {
                        turnPageOrChapter(forward = false); true
                    }
                    Key.B -> {
                        val sample = paragraphs.getOrNull(ttsState.paragraphIndex).orEmpty().take(90)
                        viewModel.addHighlight(ttsState.paragraphIndex, sample, "", 0, isBookmark = true)
                        if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        flashHud("Bookmarked")
                        true
                    }
                    Key.P, Key.MediaPlayPause -> {
                        if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.ttsEngine.togglePlayPause()
                        true
                    }
                    else -> false
                }
            }
            // Multi-touch hand gestures (pinch to resize text, 2-finger tap for Play/Pause, swipe left/right for page/chapter)
            .pointerInput(settings.gesturesEnabled, isPaginated, pageIndex, totalPages, readerState.currentChapterIndex, readerState.chapters.size) {
                if (!settings.gesturesEnabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var maxPointers = 1
                    var pinched = false
                    var movedSignificantly = false
                    var accumZoom = 1f
                    val startFont = liveFontSizeSp

                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount > maxPointers) maxPointers = pressedCount

                        if (pressedCount >= 2) {
                            val zoom = event.calculateZoom()
                            if (abs(zoom - 1f) > 0.015f) {
                                pinched = true
                                movedSignificantly = true
                                accumZoom *= zoom
                                val nextSize = (startFont * accumZoom).coerceIn(13f, 28f)
                                liveFontSizeSp = nextSize
                                flashHud("Text size ${nextSize.toInt()} sp")
                            }
                        } else if (pressedCount == 1 && !pinched) {
                            val change = event.changes.first()
                            val dx = change.position.x - change.previousPosition.x
                            val dy = change.position.y - change.previousPosition.y
                            totalDx += dx
                            totalDy += dy
                            if (abs(totalDx) > 20f || abs(totalDy) > 20f) movedSignificantly = true
                        }
                    } while (event.changes.any { it.pressed })

                    if (pinched) {
                        val committedSize = liveFontSizeSp
                        viewModel.updateSettings { it.copy(fontSizeSp = committedSize) }
                    }

                    if (maxPointers >= 2 && !pinched && !movedSignificantly) {
                        // Clean two-finger tap -> toggle Play/Pause TTS
                        val nextPlaying = !ttsState.isPlaying
                        viewModel.ttsEngine.togglePlayPause()
                        flashHud(if (nextPlaying) "Audio playing" else "Audio paused")
                    } else if (maxPointers == 1 && !pinched) {
                        val startsAwayFromEdges = down.position.x > 64f && down.position.x < size.width - 64f
                        val dominantHorizontal = abs(totalDx) > swipeChapterThresholdPx && abs(totalDx) > abs(totalDy) * 1.65f
                        if (startsAwayFromEdges && dominantHorizontal) {
                            turnPageOrChapter(forward = totalDx < 0f)
                        }
                    }
                }
            }
    ) {
        val isDualPage = settings.dualPageLandscape && maxWidth >= 680.dp && isPaginated

        // Main Distraction-Free Reading Surface (supports RTL direction for Persian/Arabic/Hebrew)
        CompositionLocalProvider(
            LocalLayoutDirection provides if (settings.rtlReading) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
        if (paragraphs.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Opening chapter…", color = theme.mutedInk, style = MaterialTheme.typography.bodyLarge)
            }
        } else if (isPaginated) {
            val pagesSlice = if (isDualPage) {
                val p1 = paragraphs.drop(pageIndex * paragraphsPerPage).take(paragraphsPerPage)
                val p2 = paragraphs.drop((pageIndex + 1) * paragraphsPerPage).take(paragraphsPerPage)
                p1 to p2
            } else {
                paragraphs.drop(pageIndex * paragraphsPerPage).take(paragraphsPerPage) to emptyList()
            }
            AnimatedContent(
                targetState = pageIndex,
                transitionSpec = {
                    when (settings.readingMode) {
                        ReadingMode.PAGINATED_SLIDE -> slideInHorizontally { if (targetState > initialState) it / 2 else -it / 2 } + fadeIn() togetherWith
                            slideOutHorizontally { if (targetState > initialState) -it / 2 else it / 2 } + fadeOut()
                        ReadingMode.PAGINATED_CURL -> slideInHorizontally { it / 3 } + fadeIn() togetherWith fadeOut()
                        ReadingMode.PAGINATED_FADE -> fadeIn() togetherWith fadeOut()
                        else -> fadeIn(initialAlpha = 1f) togetherWith fadeOut(targetAlpha = 1f)
                    }
                },
                label = "pageTurn",
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) { _ ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = settings.horizontalMarginDp.dp, vertical = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pointerInput(pageIndex, totalPages, settings.gesturesEnabled) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        val sample = paragraphs.getOrNull(pageIndex * paragraphsPerPage).orEmpty().take(90)
                                        viewModel.addHighlight(pageIndex * paragraphsPerPage, sample, "", 0, isBookmark = true)
                                        flashHud("Page bookmarked")
                                    },
                                    onTap = { offset ->
                                        val third = size.width / 3f
                                        when {
                                            offset.x < third -> turnPageOrChapter(forward = false)
                                            offset.x > third * 2 -> turnPageOrChapter(forward = true)
                                            else -> showChrome = !showChrome
                                        }
                                    }
                                )
                            },
                        verticalArrangement = Arrangement.spacedBy(if (settings.webNovelSpacing) 14.dp else 6.dp)
                    ) {
                        if (pageIndex == 0 && chapter != null) {
                            Text(
                                chapter.title,
                                color = theme.ink,
                                fontFamily = fontOption.fontFamily,
                                fontSize = (liveFontSizeSp + 6).sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (liveFontSizeSp + 12).sp,
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        val baseOffset = pageIndex * paragraphsPerPage
                        pagesSlice.first.forEachIndexed { localIdx, text ->
                            val globalIdx = baseOffset + localIdx
                            ReaderParagraphBlock(
                                text = text,
                                paragraphIndex = globalIdx,
                                theme = theme,
                                fontFamily = fontOption.fontFamily,
                                fontSizeSp = liveFontSizeSp,
                                lineHeightMult = settings.lineHeightMultiplier,
                                bionic = settings.bionicReading,
                                colorCodeDialogue = settings.colorCodeDialogue,
                                justify = settings.justifyText,
                                indentFirstLine = !settings.webNovelSpacing,
                                glowEnabled = settings.ttsGlowEnabled,
                                highlightColorIndex = highlightsByParagraph[globalIdx]?.colorIndex,
                                activeWordStart = if (ttsState.chapterIndex == readerState.currentChapterIndex && ttsState.paragraphIndex == globalIdx) ttsState.wordStartChar else -1,
                                activeWordEnd = if (ttsState.chapterIndex == readerState.currentChapterIndex && ttsState.paragraphIndex == globalIdx) ttsState.wordEndChar else -1,
                                translation = readerState.chapterTranslations[readerState.currentChapterIndex to globalIdx] ?: readerState.translationMap[globalIdx],
                                onTap = { viewModel.playChapterParagraph(readerState.currentChapterIndex, globalIdx) },
                                onLongPress = { selectedParagraphForAction = Triple(readerState.currentChapterIndex, globalIdx, text) },
                                onTapImage = { zoomedImagePath = it },
                                onTapFootnote = { footnotePreview = it },
                            )
                        }
                    }

                    if (isDualPage && pagesSlice.second.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(if (settings.webNovelSpacing) 14.dp else 6.dp)
                        ) {
                            val baseOffset = (pageIndex + 1) * paragraphsPerPage
                            pagesSlice.second.forEachIndexed { localIdx, text ->
                                val globalIdx = baseOffset + localIdx
                                ReaderParagraphBlock(
                                    text = text,
                                    paragraphIndex = globalIdx,
                                    theme = theme,
                                    fontFamily = fontOption.fontFamily,
                                    fontSizeSp = liveFontSizeSp,
                                    lineHeightMult = settings.lineHeightMultiplier,
                                    bionic = settings.bionicReading,
                                    colorCodeDialogue = settings.colorCodeDialogue,
                                    justify = settings.justifyText,
                                    indentFirstLine = !settings.webNovelSpacing,
                                    glowEnabled = settings.ttsGlowEnabled,
                                    highlightColorIndex = highlightsByParagraph[globalIdx]?.colorIndex,
                                    activeWordStart = if (ttsState.chapterIndex == readerState.currentChapterIndex && ttsState.paragraphIndex == globalIdx) ttsState.wordStartChar else -1,
                                    activeWordEnd = if (ttsState.chapterIndex == readerState.currentChapterIndex && ttsState.paragraphIndex == globalIdx) ttsState.wordEndChar else -1,
                                    translation = readerState.chapterTranslations[readerState.currentChapterIndex to globalIdx] ?: readerState.translationMap[globalIdx],
                                    onTap = { viewModel.playChapterParagraph(readerState.currentChapterIndex, globalIdx) },
                                    onLongPress = { selectedParagraphForAction = Triple(readerState.currentChapterIndex, globalIdx, text) },
                                    onTapImage = { zoomedImagePath = it },
                                    onTapFootnote = { footnotePreview = it },
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Vertical Continuous Scroll Mode (Primary ultra-fast path)
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(
                    start = settings.horizontalMarginDp.dp,
                    end = settings.horizontalMarginDp.dp,
                    top = 64.dp,
                    bottom = 128.dp
                ),
                verticalArrangement = Arrangement.spacedBy(if (settings.webNovelSpacing) 16.dp else 6.dp)
            ) {
                if (useInfiniteScroll) {
                    val endIdx = loadedEndChapterIdx.coerceIn(loadedStartChapterIdx, readerState.chapters.lastIndex)
                    for (chIdx in loadedStartChapterIdx..endIdx) {
                        val chItem = readerState.chapters.getOrNull(chIdx) ?: continue
                        val chParagraphs = chapterParagraphs(chIdx)

                        item(key = "ch_hdr_$chIdx") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        top = if (chIdx == loadedStartChapterIdx) 0.dp else 28.dp,
                                        bottom = 14.dp
                                    )
                            ) {
                                if (chIdx > loadedStartChapterIdx) {
                                    HorizontalDivider(
                                        color = theme.accent.copy(alpha = 0.28f),
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(bottom = 22.dp)
                                    )
                                }
                                Text(
                                    text = buildString {
                                        append("CHAPTER ${chIdx + 1}")
                                        if (chItem.arcLabel.isNotBlank()) append(" · ${chItem.arcLabel.uppercase()}")
                                    },
                                    color = theme.accent,
                                    style = MaterialTheme.typography.labelSmall,
                                    letterSpacing = 1.1.sp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    chItem.title,
                                    color = theme.ink,
                                    fontFamily = fontOption.fontFamily,
                                    fontSize = (liveFontSizeSp + 8).sp,
                                    fontWeight = FontWeight.Bold,
                                    lineHeight = (liveFontSizeSp + 14).sp,
                                    modifier = Modifier.combinedClickable(
                                        onClick = { showChrome = !showChrome }
                                    )
                                )
                                if (chIdx == loadedStartChapterIdx) {
                                    AnimatedVisibility(visible = readerState.showWhereWasI) {
                                        Surface(
                                            color = theme.surface,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 12.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text("Where was I?", color = theme.accent, style = MaterialTheme.typography.labelMedium)
                                                    Text(
                                                        readerState.activeSummary.ifBlank {
                                                            readerState.highlights.firstOrNull()?.selectedText
                                                                ?: "You left off in ${chItem.title}."
                                                        },
                                                        color = theme.mutedInk,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                TextButton(onClick = { viewModel.dismissWhereWasI() }) {
                                                    Text("Got it", color = theme.accent)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        itemsIndexed(chParagraphs, key = { pIdx, _ -> "p_${chIdx}_$pIdx" }) { pIdx, text ->
                            val isSpeakingThis = ttsState.chapterIndex == chIdx && ttsState.paragraphIndex == pIdx
                            ReaderParagraphBlock(
                                text = text,
                                paragraphIndex = pIdx,
                                theme = theme,
                                fontFamily = fontOption.fontFamily,
                                fontSizeSp = liveFontSizeSp,
                                lineHeightMult = settings.lineHeightMultiplier,
                                bionic = settings.bionicReading,
                                colorCodeDialogue = settings.colorCodeDialogue,
                                justify = settings.justifyText,
                                indentFirstLine = !settings.webNovelSpacing,
                                glowEnabled = settings.ttsGlowEnabled,
                                highlightColorIndex = highlightsByChapterAndParagraph[chIdx to pIdx]?.colorIndex,
                                activeWordStart = if (isSpeakingThis) ttsState.wordStartChar else -1,
                                activeWordEnd = if (isSpeakingThis) ttsState.wordEndChar else -1,
                                translation = readerState.chapterTranslations[chIdx to pIdx],
                                onTap = {
                                    if (showChrome) showChrome = false
                                    viewModel.playChapterParagraph(chIdx, pIdx)
                                },
                                onLongPress = { selectedParagraphForAction = Triple(chIdx, pIdx, text) },
                                onTapImage = { zoomedImagePath = it },
                                onTapFootnote = { footnotePreview = it },
                            )
                        }

                        item(key = "ch_end_$chIdx") {
                            if (chIdx + 1 < readerState.chapters.size) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 18.dp, bottom = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "End of Chapter ${chIdx + 1} · Keep scrolling for ${readerState.chapters[chIdx + 1].title}",
                                        color = theme.mutedInk.copy(alpha = 0.72f),
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    HorizontalDivider(color = theme.mutedInk.copy(alpha = 0.2f))
                                    Text(
                                        "You reached the latest chapter",
                                        color = theme.mutedInk,
                                        style = MaterialTheme.typography.labelMedium,
                                        modifier = Modifier.padding(top = 8.dp)
                                    )
                                    TextButton(onClick = { showChrome = !showChrome }) {
                                        Text("Open Reader Menu", color = theme.accent)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item(key = "chapter_header") {
                        Column(modifier = Modifier.padding(bottom = 14.dp)) {
                            if (chapter?.arcLabel?.isNotBlank() == true) {
                                Text(
                                    chapter.arcLabel.uppercase(),
                                    color = theme.accent,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            Text(
                                chapter?.title.orEmpty(),
                                color = theme.ink,
                                fontFamily = fontOption.fontFamily,
                                fontSize = (liveFontSizeSp + 8).sp,
                                fontWeight = FontWeight.Bold,
                                lineHeight = (liveFontSizeSp + 14).sp,
                                modifier = Modifier.combinedClickable(
                                    onClick = { showChrome = !showChrome }
                                )
                            )
                            // "Where Was I?" recap card after days away
                            AnimatedVisibility(visible = readerState.showWhereWasI) {
                                Surface(
                                    color = theme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("Where was I?", color = theme.accent, style = MaterialTheme.typography.labelMedium)
                                            Text(
                                                readerState.activeSummary.ifBlank {
                                                    readerState.highlights.firstOrNull()?.selectedText
                                                        ?: "You left off in ${chapter?.title.orEmpty()}."
                                                },
                                                color = theme.mutedInk,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(onClick = { viewModel.dismissWhereWasI() }) {
                                            Text("Got it", color = theme.accent)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(paragraphs, key = { idx, _ -> "p_${chapter?.id}_$idx" }) { idx, text ->
                        val isSpeakingThis = ttsState.chapterIndex == readerState.currentChapterIndex && ttsState.paragraphIndex == idx
                        ReaderParagraphBlock(
                            text = text,
                            paragraphIndex = idx,
                            theme = theme,
                            fontFamily = fontOption.fontFamily,
                            fontSizeSp = liveFontSizeSp,
                            lineHeightMult = settings.lineHeightMultiplier,
                            bionic = settings.bionicReading,
                            colorCodeDialogue = settings.colorCodeDialogue,
                            justify = settings.justifyText,
                            indentFirstLine = !settings.webNovelSpacing,
                            glowEnabled = settings.ttsGlowEnabled,
                            highlightColorIndex = if (searchMatchedParagraph == idx) 0 else highlightsByParagraph[idx]?.colorIndex,
                            activeWordStart = if (isSpeakingThis) ttsState.wordStartChar else -1,
                            activeWordEnd = if (isSpeakingThis) ttsState.wordEndChar else -1,
                            translation = readerState.chapterTranslations[readerState.currentChapterIndex to idx] ?: readerState.translationMap[idx],
                            onTap = {
                                if (showChrome) showChrome = false
                                viewModel.playChapterParagraph(readerState.currentChapterIndex, idx)
                            },
                            onLongPress = { selectedParagraphForAction = Triple(readerState.currentChapterIndex, idx, text) },
                            onTapImage = { zoomedImagePath = it },
                            onTapFootnote = { footnotePreview = it },
                        )
                    }

                    item(key = "chapter_footer") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 24.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(
                                onClick = { viewModel.selectChapter(readerState.currentChapterIndex - 1) },
                                enabled = readerState.currentChapterIndex > 0
                            ) {
                                Text("← Previous", color = theme.accent)
                            }
                            TextButton(
                                onClick = { showChrome = !showChrome }
                            ) {
                                Text("Menu", color = theme.mutedInk)
                            }
                            TextButton(
                                onClick = { viewModel.selectChapter(readerState.currentChapterIndex + 1) },
                                enabled = readerState.currentChapterIndex + 1 < readerState.chapters.size
                            ) {
                                Text("Next Chapter →", color = theme.accent)
                            }
                        }
                    }
                }
            }
        }
        } // end RTL CompositionLocalProvider

        // Floating "Back to Search" pill when Reader was opened from a Search chapter match
        AnimatedVisibility(
            visible = !searchBackQuery.isNullOrBlank() && !dimLocked,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 62.dp)
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = theme.accent,
                shadowElevation = 6.dp,
                modifier = Modifier.testTag("reader_back_to_search_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to Search",
                        tint = Color(0xFF1F1400),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Back to Search",
                        color = Color(0xFF1F1400),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }
        }

        // Left-edge vertical swipe dimmer gesture strip
        if (settings.gesturesEnabled) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight(0.72f)
                    .align(Alignment.CenterStart)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                val committed = liveWarmDimFilter
                                viewModel.updateSettings { it.copy(warmDimFilter = committed) }
                            },
                            onDragCancel = {
                                val committed = liveWarmDimFilter
                                viewModel.updateSettings { it.copy(warmDimFilter = committed) }
                            }
                        ) { _, dragAmount ->
                            val delta = (dragAmount / 800f)
                            val next = (liveWarmDimFilter + delta).coerceIn(0f, 0.65f)
                            liveWarmDimFilter = next
                            flashHud("Warm dimmer ${(next * 100).toInt()}%")
                        }
                    }
            )
            // Right-edge vertical swipe screen brightness gesture strip
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .fillMaxHeight(0.72f)
                    .align(Alignment.CenterEnd)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            val next = (screenBrightness - dragAmount / 700f).coerceIn(0.08f, 1.0f)
                            screenBrightness = next
                            activity?.window?.let { win ->
                                val lp = win.attributes
                                lp.screenBrightness = next
                                win.attributes = lp
                            }
                            flashHud("Brightness ${(next * 100).toInt()}%")
                        }
                    }
            )
        }

        // Subtle Gesture Feedback HUD Pill
        AnimatedVisibility(
            visible = gestureHudText.isNotBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 56.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = theme.surface.copy(alpha = 0.94f),
                shadowElevation = 6.dp
            ) {
                Text(
                    text = gestureHudText,
                    color = theme.accent,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }

        // Dynamic Sticky Chapter-Title Header (subtle, always legible)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.background.copy(alpha = if (showChrome) 0.96f else 0.78f))
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (showChrome) {
                IconButton(onClick = { viewModel.closeReader(); onBack() }, modifier = Modifier.testTag("reader_back_button")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to library", tint = theme.ink)
                }
            } else {
                Spacer(Modifier.width(10.dp))
            }
            Text(
                text = chapter?.title ?: readerState.book?.title.orEmpty(),
                color = theme.mutedInk,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .combinedClickable(onClick = { showChrome = !showChrome })
            )
            Text(
                text = "${chapterMinsLeft}m ch · ${bookMinsLeft}m left",
                color = theme.mutedInk.copy(alpha = 0.75f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 6.dp, end = 6.dp)
            )
            if (showChrome) {
                IconButton(onClick = {
                    if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val sample = paragraphs.getOrNull(ttsState.paragraphIndex).orEmpty().take(90)
                    viewModel.addHighlight(ttsState.paragraphIndex, sample, "", 0, isBookmark = true)
                }) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = "Add bookmark", tint = theme.accent)
                }
            }
        }

        // Instant "Jump to Last Audio Position" floating pill when scrolled away during TTS
        AnimatedVisibility(
            visible = ttsState.isPlaying && !isPaginated && !audioParagraphVisible,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showChrome) 96.dp else 28.dp)
        ) {
            Surface(
                onClick = {
                    scope.launch {
                        if (useInfiniteScroll) {
                            val targetIdx = flatIndexForParagraph(ttsState.chapterIndex, ttsState.paragraphIndex)
                            if (targetIdx != null) {
                                listState.animateScrollToItem(targetIdx)
                            } else if (ttsState.chapterIndex in readerState.chapters.indices) {
                                loadedStartChapterIdx = ttsState.chapterIndex
                                loadedEndChapterIdx = ttsState.chapterIndex
                                delay(60L)
                                listState.animateScrollToItem((ttsState.paragraphIndex + 1).coerceAtLeast(0))
                            }
                        } else {
                            listState.animateScrollToItem((ttsState.paragraphIndex + 1).coerceAtLeast(0))
                        }
                    }
                },
                shape = CircleShape,
                color = theme.accent,
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = Color(0xFF1F1400), modifier = Modifier.size(16.dp))
                    Text("Back to glowing word", color = Color(0xFF1F1400), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Floating Collapsible TTS Mini-Menu (auto-opens when TTS starts; hideable to pill & summonable anytime)
        FloatingTtsMiniMenu(
            visible = ttsMenuActive && !dimLocked,
            collapsed = ttsMenuCollapsed,
            ttsState = ttsState,
            totalParagraphs = if (ttsState.chapterIndex == readerState.currentChapterIndex) paragraphs.size else chapterParagraphs(ttsState.chapterIndex).size,
            settings = settings,
            theme = theme,
            onCollapse = { ttsMenuCollapsed = true },
            onExpand = { ttsMenuCollapsed = false },
            onDismissCompletely = {
                viewModel.ttsEngine.pause()
                ttsMenuActive = false
                ttsMenuCollapsed = false
            },
            onPlayPause = {
                if (settings.hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                viewModel.ttsEngine.togglePlayPause()
            },
            onPrev = { viewModel.ttsEngine.skipPrev() },
            onNext = { viewModel.ttsEngine.skipNext() },
            onSpeedChange = { spd -> viewModel.updateSettings { it.copy(ttsSpeed = spd) } },
            onSleepTimer = { mins -> viewModel.ttsEngine.startSleepTimer(mins) },
            onCycleAmbient = { next -> viewModel.setAmbientSound(next, settings.ambientVolume) },
            onToggleGlow = { viewModel.updateSettings { it.copy(ttsGlowEnabled = !it.ttsGlowEnabled) } },
            onToggleAutoNext = { viewModel.updateSettings { it.copy(ttsAutoNextChapter = !it.ttsAutoNextChapter) } },
            onOpenFullAudioStudio = { activeSheet = ReaderSheet.AUDIO },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showChrome) 80.dp else 8.dp)
        )

        // Sleek One-Handed Bottom Control Dock (TTS Play/Pause front and center!)
        AnimatedVisibility(
            visible = showChrome && !dimLocked,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = theme.surface.copy(alpha = 0.97f),
                tonalElevation = 6.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    LinearProgressIndicator(
                        progress = {
                            if (readerState.chapters.isEmpty()) 0f
                            else ((readerState.currentChapterIndex + if (isPaginated) pageIndex.toFloat() / totalPages else 0.5f) / readerState.chapters.size).coerceIn(0f, 1f)
                        },
                        color = theme.accent,
                        trackColor = theme.mutedInk.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { activeSheet = ReaderSheet.CHAPTERS }, modifier = Modifier.testTag("reader_chapters_button")) {
                            Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Chapters", tint = theme.ink)
                        }
                        IconButton(onClick = { viewModel.ttsEngine.skipPrev() }) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous sentence", tint = theme.ink)
                        }
                        FilledIconButton(
                            onClick = { viewModel.ttsEngine.togglePlayPause() },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = theme.accent,
                                contentColor = Color(0xFF201500)
                            ),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("reader_tts_play_button")
                        ) {
                            Icon(
                                imageVector = if (ttsState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (ttsState.isPlaying) "Pause audio" else "Play audio",
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        IconButton(onClick = { viewModel.ttsEngine.skipNext() }) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next sentence", tint = theme.ink)
                        }
                        IconButton(onClick = { activeSheet = ReaderSheet.AUDIO }, modifier = Modifier.testTag("reader_audio_button")) {
                            Icon(Icons.Rounded.Headphones, contentDescription = "Audio studio", tint = theme.ink)
                        }
                        IconButton(onClick = { activeSheet = ReaderSheet.DISPLAY }, modifier = Modifier.testTag("reader_display_button")) {
                            Icon(Icons.Rounded.TextFields, contentDescription = "Display & themes", tint = theme.ink)
                        }
                        IconButton(onClick = { activeSheet = ReaderSheet.TOOLS }, modifier = Modifier.testTag("reader_tools_button")) {
                            Icon(Icons.Rounded.MoreHoriz, contentDescription = "Notes & tools", tint = theme.ink)
                        }
                    }
                }
            }
        }

        // Night-time blue-light filter / warm dimming overlay
        if (liveWarmDimFilter > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFFFF7A18).copy(alpha = liveWarmDimFilter * 0.24f))
                    .background(Color.Black.copy(alpha = liveWarmDimFilter * 0.55f))
            )
        }

        // Auto-Dimming Screen Lock overlay while listening to TTS
        if (dimLocked) {
            val activeParagraph = chapterParagraphs(ttsState.chapterIndex)
                .getOrNull(ttsState.paragraphIndex)
                .orEmpty()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f))
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = theme.accent, modifier = Modifier.size(36.dp))
                    Text(
                        text = buildStyledParagraph(
                            text = activeParagraph,
                            theme = ReaderThemePreset.OLED,
                            bionic = false,
                            colorCodeDialogue = false,
                            highlightColorIndex = null,
                            activeWordStart = ttsState.wordStartChar,
                            activeWordEnd = ttsState.wordEndChar,
                            glowEnabled = true,
                            indentFirstLine = false
                        ),
                        fontFamily = fontOption.fontFamily,
                        fontSize = 20.sp,
                        lineHeight = 32.sp,
                        color = Color(0xFFD0CEC8),
                        textAlign = TextAlign.Center
                    )
                    Surface(
                        onClick = { dimLocked = false },
                        shape = CircleShape,
                        color = Color(0xFF1F2229)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.LockOpen, contentDescription = "Unlock screen", tint = theme.accent, modifier = Modifier.size(18.dp))
                            Text("Tap to Unlock", color = Color.White, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }

    // Modal Bottom Sheets (Strict Progressive Disclosure)
    if (activeSheet != ReaderSheet.NONE) {
        ModalBottomSheet(
            onDismissRequest = { activeSheet = ReaderSheet.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            when (activeSheet) {
                ReaderSheet.CHAPTERS -> ChaptersSheetContent(
                    chapters = readerState.chapters,
                    currentIndex = readerState.currentChapterIndex,
                    onSelectChapter = { idx ->
                        viewModel.selectChapter(idx)
                        activeSheet = ReaderSheet.NONE
                    }
                )
                ReaderSheet.DISPLAY -> DisplaySettingsSheetContent(
                    settings = settings,
                    onUpdate = viewModel::updateSettings,
                    onApplyProfile = viewModel::applyReadingProfile,
                    readingRulerEnabled = readingRulerEnabled,
                    onToggleReadingRuler = { readingRulerEnabled = it },
                    onOpenRsvp = {
                        activeSheet = ReaderSheet.NONE
                        showRsvpOverlay = true
                    }
                )
                ReaderSheet.AUDIO -> AudioStudioSheetContent(
                    settings = settings,
                    sleepSecondsRemaining = ttsState.sleepSecondsRemaining,
                    engineMessage = ttsState.engineMessage,
                    onUpdate = viewModel::updateSettings,
                    onAmbientChange = viewModel::setAmbientSound,
                    onStartSleepTimer = viewModel.ttsEngine::startSleepTimer,
                    onEnableDimLock = {
                        activeSheet = ReaderSheet.NONE
                        dimLocked = true
                        if (!ttsState.isPlaying) viewModel.ttsEngine.playFrom()
                    }
                )
                ReaderSheet.TOOLS -> ReaderToolsSheetContent(
                    bookTitle = readerState.book?.title.orEmpty(),
                    chapterIndex = readerState.currentChapterIndex,
                    highlights = readerState.highlights,
                    glossary = readerState.glossary,
                    summary = readerState.activeSummary,
                    isSummarizing = readerState.isSummarizing,
                    targetLanguage = settings.targetTranslationLang,
                    aiNotice = readerState.translationNotice,
                    chapters = readerState.chapters,
                    onJumpToChapter = { idx ->
                        viewModel.selectChapter(idx)
                        activeSheet = ReaderSheet.NONE
                    },
                    onSelectLanguage = { lang -> viewModel.updateSettings { it.copy(targetTranslationLang = lang) } },
                    onSummarize = { viewModel.summarizeCurrentChapter() },
                    onDeleteHighlight = viewModel::deleteHighlight,
                    onShareQuote = { h ->
                        generateAndShareQuoteCard(
                            context, h.selectedText, readerState.book?.title.orEmpty(), readerState.book?.author.orEmpty(), theme.isDark
                        )
                    },
                    onExportMarkdown = {
                        scope.launch {
                            val md = viewModel.repository.exportHighlightsMarkdown(bookId)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/markdown"
                                putExtra(Intent.EXTRA_TEXT, md)
                            }
                            context.startActivity(Intent.createChooser(intent, "Export Highlights"))
                        }
                    },
                    onAddGlossary = viewModel::addGlossaryEntry,
                    onUpdateNovel = { readerState.book?.let(viewModel::checkNovelUpdates) }
                )
                ReaderSheet.NONE -> {}
            }
        }
    }

    // Long-press paragraph action dialog (Highlight, Note, Inline Translate, Save Vocab, Quote Card)
    selectedParagraphForAction?.let { (cIdx, pIdx, pText) ->
        var noteText by remember { mutableStateOf("") }
        var colorIdx by remember { mutableIntStateOf(0) }
        AlertDialog(
            onDismissRequest = { selectedParagraphForAction = null },
            title = { Text("Paragraph Actions") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(pText.take(150), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HighlightSwatches.forEachIndexed { idx, col ->
                            Box(
                                modifier = Modifier
                                    .size(if (colorIdx == idx) 30.dp else 24.dp)
                                    .clip(CircleShape)
                                    .background(col)
                                    .combinedClickable(onClick = { colorIdx = idx })
                            )
                        }
                    }
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Personal note (optional)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            viewModel.translateParagraph(pIdx, pText, chapterIndex = cIdx)
                            selectedParagraphForAction = null
                        }) {
                            Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Inline Translate")
                        }
                        TextButton(onClick = {
                            val firstWord = pText.split(READER_WS_SPLIT_REGEX).firstOrNull { it.length > 4 } ?: pText.take(16)
                            viewModel.saveVocabWord(firstWord.trim(',', '.', '"', '“', '”'), pText.take(160), "Saved from chapter", settings.targetTranslationLang)
                            selectedParagraphForAction = null
                        }) {
                            Text("Save Word")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addHighlight(pIdx, pText.take(260), noteText, colorIdx, chapterIndex = cIdx)
                    selectedParagraphForAction = null
                }) { Text("Save Highlight") }
            },
            dismissButton = {
                TextButton(onClick = { selectedParagraphForAction = null }) { Text("Cancel") }
            }
        )
    }

    // Footnote popup bubble
    footnotePreview?.let { note ->
        AlertDialog(
            onDismissRequest = { footnotePreview = null },
            title = { Text("Footnote") },
            text = { Text(note, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = { TextButton(onClick = { footnotePreview = null }) { Text("Close") } }
        )
    }

    // Fullscreen Pinch-to-Zoom EPUB Image Viewer
    zoomedImagePath?.let { path ->
        FullscreenImageDialog(imagePath = path, onDismiss = { zoomedImagePath = null })
    }

    // Translucent draggable Reading Ruler / Focus Line band for ADHD/dyslexia focus
    if (readingRulerEnabled && !dimLocked) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val totalHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
            val bandFrac = 0.14f
            val topFrac = (rulerCenterFraction - bandFrac / 2f).coerceIn(0.05f, 1f - bandFrac - 0.05f)
            val bottomStartFrac = topFrac + bandFrac
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(topFrac)
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.42f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight((1f - bottomStartFrac).coerceAtLeast(0f))
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.42f))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = (maxHeight * topFrac))
                    .height(maxHeight * bandFrac)
                    .align(Alignment.TopCenter)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            rulerCenterFraction = (rulerCenterFraction + dragAmount / totalHeightPx).coerceIn(0.14f, 0.86f)
                        }
                    }
            )
        }
    }

    if (showRsvpOverlay) {
        RsvpSpeedReadOverlay(
            chapterTitle = chapter?.title.orEmpty(),
            text = paragraphs.joinToString(" "),
            wpm = settings.rsvpWpm,
            theme = theme,
            onWpmChange = { newWpm -> viewModel.updateSettings { it.copy(rsvpWpm = newWpm) } },
            onDismiss = { showRsvpOverlay = false }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderParagraphBlock(
    text: String,
    paragraphIndex: Int,
    theme: ReaderThemePreset,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    lineHeightMult: Float,
    bionic: Boolean,
    colorCodeDialogue: Boolean,
    justify: Boolean,
    indentFirstLine: Boolean,
    glowEnabled: Boolean,
    highlightColorIndex: Int?,
    activeWordStart: Int,
    activeWordEnd: Int,
    translation: String?,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onTapImage: (String) -> Unit,
    onTapFootnote: (String) -> Unit,
) {
    val imgPath = extractImagePath(text)
    if (imgPath != null) {
        InlineEpubImage(path = imgPath, theme = theme, onTapZoom = onTapImage)
        return
    }

    val isSystemBox = remember(text) { isSystemBoxParagraph(text) }
    val styledText = remember(
        text,
        theme,
        bionic,
        colorCodeDialogue,
        isSystemBox,
        highlightColorIndex,
        activeWordStart,
        activeWordEnd,
        glowEnabled,
        indentFirstLine
    ) {
        buildStyledParagraph(
            text = text,
            theme = theme,
            bionic = bionic,
            colorCodeDialogue = if (isSystemBox) false else colorCodeDialogue,
            highlightColorIndex = highlightColorIndex,
            activeWordStart = activeWordStart,
            activeWordEnd = activeWordEnd,
            glowEnabled = glowEnabled,
            indentFirstLine = if (isSystemBox) false else indentFirstLine
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(
                onClick = {
                    if (text.contains('[') && READER_FOOTNOTE_REGEX.containsMatchIn(text)) {
                        onTapFootnote("Linked note detected inside this paragraph. Check chapter footnotes for full citation.")
                    } else onTap()
                },
                onLongClick = onLongPress
            )
            .padding(vertical = if (isSystemBox) 6.dp else 2.dp)
    ) {
        if (isSystemBox) {
            Surface(
                color = theme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.2.dp, theme.accent.copy(alpha = 0.65f)),
                tonalElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = styledText,
                    color = theme.ink,
                    fontFamily = FontFamily.Monospace,
                    fontSize = (fontSizeSp * 0.88f).sp,
                    lineHeight = (fontSizeSp * lineHeightMult * 0.92f).sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }
        } else {
            Text(
                text = styledText,
                color = theme.ink,
                fontFamily = fontFamily,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * lineHeightMult).sp,
                textAlign = if (justify) TextAlign.Justify else TextAlign.Start,
            )
        }
        // Inline Dual-Language Translation displayed right beneath original sentence
        if (!translation.isNullOrBlank()) {
            Surface(
                color = theme.surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
            ) {
                Text(
                    text = translation,
                    color = theme.mutedInk,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun RsvpSpeedReadOverlay(
    chapterTitle: String,
    text: String,
    wpm: Int,
    theme: ReaderThemePreset,
    onWpmChange: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val words = remember(text) {
        text.split(Regex("\\s+")).map { it.trim() }.filter { it.isNotBlank() }
    }
    var wordIndex by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }

    LaunchedEffect(isPlaying, wpm, words.size) {
        if (!isPlaying || words.isEmpty()) return@LaunchedEffect
        while (isActive && wordIndex < words.lastIndex) {
            val cur = words[wordIndex]
            val baseDelay = (60_000L / wpm.coerceIn(120, 900))
            val pauseMult = if (cur.endsWith(".") || cur.endsWith("!") || cur.endsWith("?")) 1.6f else if (cur.endsWith(",")) 1.25f else 1f
            delay((baseDelay * pauseMult).toLong())
            wordIndex++
        }
        if (wordIndex >= words.lastIndex) isPlaying = false
    }

    val currentWord = words.getOrElse(wordIndex) { "Done" }
    val focalIdx = ((currentWord.length - 1) / 3).coerceIn(0, (currentWord.length - 1).coerceAtLeast(0))

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = theme.surface,
            border = BorderStroke(1.dp, theme.accent.copy(alpha = 0.5f)),
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "RSVP Speed Reader",
                    style = MaterialTheme.typography.titleMedium,
                    color = theme.accent,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    chapterTitle.ifBlank { "Chapter" },
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.mutedInk,
                    maxLines = 1
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = theme.background,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val annotated = buildAnnotatedString {
                            if (currentWord.isNotEmpty()) {
                                append(currentWord.substring(0, focalIdx))
                                withStyle(SpanStyle(color = theme.accent, fontWeight = FontWeight.Bold)) {
                                    append(currentWord[focalIdx])
                                }
                                if (focalIdx + 1 < currentWord.length) {
                                    append(currentWord.substring(focalIdx + 1))
                                }
                            }
                        }
                        Text(
                            text = annotated,
                            color = theme.ink,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { if (words.size > 1) wordIndex.toFloat() / words.lastIndex else 0f },
                    color = theme.accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
                Text(
                    "Word ${wordIndex + 1} / ${words.size.coerceAtLeast(1)} · $wpm WPM",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.mutedInk
                )
                Slider(
                    value = wpm.toFloat(),
                    onValueChange = { onWpmChange((it.toInt() / 10) * 10) },
                    valueRange = 150f..700f,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { wordIndex = 0; isPlaying = false },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Reset") }
                    Button(
                        onClick = { isPlaying = !isPlaying },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text(if (isPlaying) "Pause" else "Start") }
                }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    }
}
