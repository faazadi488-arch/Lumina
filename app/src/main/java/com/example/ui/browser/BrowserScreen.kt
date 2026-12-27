package com.example.ui.browser

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.BrowserBookmarkEntity
import com.example.data.ReaderSettings
import com.example.data.SiteProfileEntity
import com.example.engine.BrowserPageScanResult
import com.example.engine.ChapterDetector
import com.example.engine.SiteProfileCatalog
import com.example.engine.WebNovelScraper
import com.example.ui.LuminaViewModel
import java.io.ByteArrayInputStream

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    bookmarks: List<BrowserBookmarkEntity>,
    siteProfiles: List<SiteProfileEntity>,
    settings: ReaderSettings,
    isScraperBusy: Boolean,
    scraperProgressText: String,
    viewModel: LuminaViewModel,
    onExtractToScraper: (String) -> Unit,
    onOpenBook: (Long) -> Unit,
) {
    var currentUrl by remember { mutableStateOf("") }
    var urlInput by remember { mutableStateOf("") }
    var pageTitle by remember { mutableStateOf("") }
    var loadProgress by remember { mutableIntStateOf(0) }
    var showMenuSheet by remember { mutableStateOf(false) }
    var showAutoScrapeSheet by remember { mutableStateOf(false) }
    var scanResult by remember { mutableStateOf<BrowserPageScanResult?>(null) }
    var bannerDismissedForUrl by remember { mutableStateOf("") }
    var pickedSelectorInfo by remember { mutableStateOf<Pair<String, String>?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var translationBanner by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val matchedProfile = remember(currentUrl, siteProfiles) {
        if (currentUrl.isBlank()) null else SiteProfileCatalog.findBestProfile(currentUrl, siteProfiles)
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val full = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
        currentUrl = full
        urlInput = full
        scanResult = null
        webViewRef?.loadUrl(full)
    }

    fun triggerRescan() {
        webViewRef?.evaluateJavascript(ChapterDetector.USERSCRIPT_AUTO_SCAN_PAGE, null)
    }

    val hasAutoDetectMatch = scanResult != null &&
        bannerDismissedForUrl != scanResult?.pageUrl &&
        ((scanResult?.totalChapters ?: 0) >= 1 || !scanResult?.tocUrl.isNullOrBlank())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // Minimalist URL Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                val wv = webViewRef
                if (wv != null && wv.canGoBack()) wv.goBack()
                else {
                    currentUrl = ""
                    urlInput = ""
                    scanResult = null
                }
            }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BasicTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { navigateTo(urlInput) }),
                        decorationBox = { inner ->
                            if (urlInput.isEmpty()) {
                                Text("Paste novel intro or TOC URL…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            inner()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_url_input")
                    )
                    if (currentUrl.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reload",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { webViewRef?.reload() }
                        )
                    }
                }
            }
            IconButton(onClick = { showMenuSheet = true }, modifier = Modifier.testTag("browser_menu_button")) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Browser tools")
            }
        }

        if (loadProgress in 1..99 && currentUrl.isNotBlank()) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        if (translationBanner.isNotBlank()) {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(translationBanner, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 2)
                    TextButton(onClick = { translationBanner = "" }) { Text("Close") }
                }
            }
        }

        if (currentUrl.isBlank()) {
            // Clean Start Page with Pinned Novel Site Shortcuts & Separate Reading List
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("Novel Browser", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Open any novel's intro page or Table of Contents — Lumina automatically detects chapters, filters out non-chapter clutter, and compiles full chapters into an offline EPUB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val pinned = bookmarks.filter { it.isPinnedShortcut }
                Text("Pinned Sites", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(pinned, key = { it.id }) { bm ->
                        Surface(
                            onClick = { navigateTo(bm.url) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(bm.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(bm.url.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    items(bookmarks.filter { !it.isPinnedShortcut }, key = { "bm_${it.id}" }) { bm ->
                        Surface(
                            onClick = { navigateTo(bm.url) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(4.dp))
                                    Text(bm.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(bm.url.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            this.settings.let { ws ->
                                ws.javaScriptEnabled = true
                                ws.domStorageEnabled = true
                                ws.loadsImagesAutomatically = !settings.browserBlockImages
                                ws.setSupportMultipleWindows(false)
                                ws.javaScriptCanOpenWindowsAutomatically = false
                            }
                            addJavascriptInterface(object {
                                @JavascriptInterface
                                fun onElementPicked(selector: String, sample: String) {
                                    mainHandler.post {
                                        pickedSelectorInfo = selector to sample
                                    }
                                }

                                @JavascriptInterface
                                fun onPageScanned(json: String) {
                                    val result = ChapterDetector.scanFromWebViewJson(json, siteProfiles)
                                    mainHandler.post {
                                        if (result != null) {
                                            scanResult = result
                                        }
                                    }
                                }
                            }, "LuminaBridge")
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    loadProgress = newProgress
                                }

                                override fun onReceivedTitle(view: WebView?, title: String?) {
                                    pageTitle = title.orEmpty()
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): WebResourceResponse? {
                                    val url = request?.url?.toString().orEmpty()
                                    if (settings.browserAdBlock && WebNovelScraper.isBlockedAdUrl(url)) {
                                        return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                                    }
                                    return super.shouldInterceptRequest(view, request)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    if (!url.isNullOrBlank()) {
                                        currentUrl = url
                                        urlInput = url
                                        val cookies = CookieManager.getInstance().getCookie(url).orEmpty()
                                        val ua = view?.settings?.userAgentString.orEmpty()
                                        viewModel.updateSharedBrowserSession(cookies, ua)
                                    }
                                    if (settings.browserUserscripts) {
                                        view?.evaluateJavascript(WebNovelScraper.USERSCRIPT_UNLOCK_COPY, null)
                                    }
                                    // Automatic chapter scan on every loaded page (handles intro, TOC & JS-rendered lists)
                                    view?.evaluateJavascript(ChapterDetector.USERSCRIPT_AUTO_SCAN_PAGE, null)
                                    // Re-scan once more shortly after load to catch delayed AJAX chapter lists
                                    mainHandler.postDelayed({
                                        view?.evaluateJavascript(ChapterDetector.USERSCRIPT_AUTO_SCAN_PAGE, null)
                                    }, 1600L)
                                }
                            }
                            loadUrl(currentUrl)
                        }
                    },
                    update = { wv ->
                        wv.settings.loadsImagesAutomatically = !settings.browserBlockImages
                        if (settings.browserDesktopUa) {
                            wv.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36"
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Left-edge swipe-right gesture to go back smoothly inside WebView
                if (settings.gesturesEnabled) {
                    var edgeDrag by remember { mutableFloatStateOf(0f) }
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .fillMaxHeight()
                            .align(Alignment.CenterStart)
                            .pointerInput(Unit) {
                                detectHorizontalDragGestures(
                                    onDragStart = { edgeDrag = 0f },
                                    onHorizontalDrag = { _, dragAmount -> edgeDrag += dragAmount },
                                    onDragEnd = {
                                        if (edgeDrag > 100f) {
                                            val wv = webViewRef
                                            if (wv != null && wv.canGoBack()) wv.goBack()
                                            else {
                                                currentUrl = ""
                                                urlInput = ""
                                                scanResult = null
                                            }
                                        }
                                        edgeDrag = 0f
                                    }
                                )
                            }
                    )
                }

                // Bottom area: Live Auto-Detection Banner + Download Progress OR Floating Action Pills
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    // Compact live compile progress banner
                    AnimatedVisibility(visible = isScraperBusy) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shadowElevation = 6.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        scraperProgressText.ifBlank { "Downloading chapters to EPUB…" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { viewModel.cancelActiveScrape() }) {
                                        Text("Stop")
                                    }
                                }
                            }
                        }
                    }

                    // Automatic Chapter Detection Pill (appears automatically on novel intro/TOC pages!)
                    AnimatedVisibility(
                        visible = hasAutoDetectMatch && !isScraperBusy,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        val s = scanResult
                        if (s != null) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                                shadowElevation = 8.dp,
                                tonalElevation = 4.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_auto_detect_banner")
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (s.totalChapters > 0) "${s.totalChapters} chapters detected" else "Table of Contents found",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${s.totalSkipped} non-chapters filtered · tap to build EPUB",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Button(
                                        onClick = { showAutoScrapeSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag("browser_open_autoscrape_button")
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Build EPUB", maxLines = 1)
                                    }
                                    IconButton(onClick = { bannerDismissedForUrl = s.pageUrl }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss banner", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }

                    // Subtle Floating Action Pills: Instant Reader Mode & Manual/Auto Extract
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            onClick = {
                                webViewRef?.evaluateJavascript("(document.body.innerText || '').slice(0, 25000);") { raw ->
                                    val decoded = raw.orEmpty()
                                        .removeSurrounding("\"")
                                        .replace("\\n", "\n")
                                        .replace("\\\"", "\"")
                                    viewModel.savePageTextAsBook(pageTitle.ifBlank { "Web Chapter" }, currentUrl, decoded, onOpenBook)
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            shadowElevation = 6.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text("Reader", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Surface(
                            onClick = {
                                triggerRescan()
                                if (scanResult != null && ((scanResult?.totalChapters ?: 0) >= 1 || !scanResult?.tocUrl.isNullOrBlank())) {
                                    showAutoScrapeSheet = true
                                } else {
                                    onExtractToScraper(currentUrl)
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            shadowElevation = 6.dp,
                            modifier = Modifier.testTag("browser_extract_fab")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                                Text("Scrape EPUB", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }

    // Automatic Chapter Review & Compile EPUB Sheet
    if (showAutoScrapeSheet && scanResult != null) {
        ModalBottomSheet(
            onDismissRequest = { showAutoScrapeSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            AutoScrapeSheetContent(
                scan = scanResult!!,
                isBusy = isScraperBusy,
                progressText = scraperProgressText,
                onStartCompile = { title, author, selectedLinks, tocUrl, firstChapterUrl ->
                    viewModel.autoScrapeFromBrowser(
                        sourceUrl = scanResult!!.pageUrl,
                        title = title,
                        author = author,
                        chapterLinks = selectedLinks,
                        tocUrl = tocUrl,
                        firstChapterUrl = firstChapterUrl,
                        onComplete = { bookId ->
                            showAutoScrapeSheet = false
                            onOpenBook(bookId)
                        }
                    )
                },
                onCancel = { viewModel.cancelActiveScrape() },
                onOpenToc = { tocUrl ->
                    showAutoScrapeSheet = false
                    navigateTo(tocUrl)
                }
            )
        }
    }

    // Browser Tools Bottom Sheet
    if (showMenuSheet) {
        ModalBottomSheet(onDismissRequest = { showMenuSheet = false }, containerColor = MaterialTheme.colorScheme.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Browser Controls", style = MaterialTheme.typography.headlineMedium)
                if (matchedProfile != null) {
                    Text("Matched profile: ${matchedProfile.displayName} (${matchedProfile.bodySelector})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = {
                        currentUrl = ""; urlInput = ""; scanResult = null; showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Home")
                    }
                    TextButton(onClick = {
                        if (currentUrl.isNotBlank()) viewModel.saveBookmark(pageTitle.ifBlank { currentUrl }, currentUrl, false)
                        viewModel.showToast("Saved to Reading List")
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Bookmark")
                    }
                    TextButton(onClick = {
                        webViewRef?.evaluateJavascript(WebNovelScraper.USERSCRIPT_VISUAL_PICKER, null)
                        viewModel.showToast("Tap any title or paragraph on the page to capture selector")
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Picker")
                    }
                    TextButton(onClick = {
                        translationBanner = "Auto-translate (${settings.targetTranslationLang}): powered by your configured API key in Studio → Settings & Stats."
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Translate")
                    }
                }
                if (currentUrl.isNotBlank()) {
                    Button(
                        onClick = {
                            triggerRescan()
                            showMenuSheet = false
                            viewModel.showToast("Scanning page for chapters…")
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Re-Scan Page for Chapters")
                    }
                }
                BrowserToggle("Ad, Popup & Redirect Blocker", settings.browserAdBlock) { c ->
                    viewModel.updateSettings { it.copy(browserAdBlock = c) }
                }
                BrowserToggle("Block Heavy Images & Media", settings.browserBlockImages) { c ->
                    viewModel.updateSettings { it.copy(browserBlockImages = c) }
                }
                BrowserToggle("Desktop Site User-Agent", settings.browserDesktopUa) { c ->
                    viewModel.updateSettings { it.copy(browserDesktopUa = c) }
                }
                BrowserToggle("Helper Userscripts (Unlock Copy)", settings.browserUserscripts) { c ->
                    viewModel.updateSettings { it.copy(browserUserscripts = c) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Visual Element Picker Save Dialog
    pickedSelectorInfo?.let { (selector, sample) ->
        AlertDialog(
            onDismissRequest = { pickedSelectorInfo = null },
            title = { Text("Captured CSS Selector") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(selector, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(sample, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val host = runCatching { java.net.URI(currentUrl).host }.getOrNull().orEmpty()
                    if (host.isNotBlank()) {
                        viewModel.saveCustomSiteProfile(host, host, "h1", selector, "a[rel=next]")
                    }
                    pickedSelectorInfo = null
                }) { Text("Save as Body Selector") }
            },
            dismissButton = {
                TextButton(onClick = { pickedSelectorInfo = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun BrowserToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
