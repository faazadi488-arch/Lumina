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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.BrowserBookmarkEntity
import com.example.data.ReaderSettings
import com.example.data.SiteProfileEntity
import com.example.engine.BrowserPageScanResult
import com.example.engine.ChapterDetector
import com.example.engine.SiteProfileCatalog
import com.example.engine.WebNovelScraper
import com.example.ui.LuminaViewModel
import java.io.ByteArrayInputStream

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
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
    var showAddSiteDialog by remember { mutableStateOf(false) }
    var siteSearchQuery by remember { mutableStateOf("") }
    var selectedSiteCategory by remember { mutableStateOf("All") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var translationBanner by remember { mutableStateOf("") }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val queuedNovels by viewModel.queuedScrapeNovels.collectAsStateWithLifecycle()

    val matchedProfile = remember(currentUrl, siteProfiles) {
        if (currentUrl.isBlank()) null else SiteProfileCatalog.findBestProfile(currentUrl, siteProfiles)
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    // Pause JS timers/WebView when hidden and release native WebView resources on exit
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, webViewRef) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_PAUSE -> {
                    wv.onPause()
                    wv.pauseTimers()
                }
                androidx.lifecycle.Lifecycle.Event.ON_RESUME -> {
                    wv.onResume()
                    wv.resumeTimers()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mainHandler.removeCallbacksAndMessages(null)
            webViewRef?.let { wv ->
                runCatching {
                    wv.stopLoading()
                    wv.removeJavascriptInterface("LuminaBridge")
                    wv.onPause()
                    wv.clearHistory()
                    wv.destroy()
                }
            }
        }
    }

    fun navigateTo(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        val lower = trimmed.lowercase()
        if (lower.startsWith("javascript:") || lower.startsWith("file:") || lower.startsWith("content:") || lower.startsWith("data:")) {
            viewModel.showToast("Blocked unsupported link scheme")
            return
        }
        val full = if (lower.startsWith("http://") || lower.startsWith("https://")) trimmed else "https://$trimmed"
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
            .background(androidx.compose.ui.graphics.Color.Transparent)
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
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(start = 14.dp, end = if (currentUrl.isNotBlank()) 4.dp else 14.dp, top = 4.dp, bottom = 4.dp),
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
                            Box(modifier = Modifier.padding(vertical = 8.dp)) {
                                if (urlInput.isEmpty()) {
                                    Text(
                                        "Paste novel intro or TOC URL…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_url_input")
                    )
                    if (currentUrl.isNotBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reload page",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(20.dp)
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
            // Quick Access Start Page: Pinned Sites + Saved Bookmarks + ALL Built-In & Custom Websites
            val pinned = remember(bookmarks) { bookmarks.filter { it.isPinnedShortcut } }
            val savedReadingList = remember(bookmarks) { bookmarks.filter { !it.isPinnedShortcut } }
            val allQuickSites = remember(siteProfiles) {
                val combined = (siteProfiles + SiteProfileCatalog.allProfiles)
                    .distinctBy { it.domain.trim().lowercase() }
                    .sortedBy { it.displayName.lowercase() }
                combined
            }
            val siteCategories = remember {
                listOf("All", "Aggregators", "Indie", "Asian Raws", "Forums", "Fanfic", "Directories")
            }
            val filteredQuickSites = remember(allQuickSites, siteSearchQuery, selectedSiteCategory) {
                val q = siteSearchQuery.trim().lowercase()
                allQuickSites.filter { site ->
                    val matchesQuery = q.isEmpty() ||
                        site.displayName.lowercase().contains(q) ||
                        site.domain.lowercase().contains(q)
                    val matchesCat = selectedSiteCategory == "All" ||
                        classifySiteDomain(site.domain) == selectedSiteCategory
                    matchesQuery && matchesCat
                }
            }
            val pinnedUrlsByHost = remember(bookmarks) {
                bookmarks.associateBy { extractHost(it.url) }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 158.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "browser_start_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                "Novel Browser",
                                style = MaterialTheme.typography.headlineLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = { showAddSiteDialog = true },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("browser_add_site_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                                    Text("Add Site", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        Text(
                            "Tap any website below for quick access. Lumina auto-detects chapters, skips clutter, and compiles full chapters into an offline EPUB.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (pinned.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_pinned") {
                        Text(
                            "Pinned Quick Access (${pinned.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(pinned, key = { "pin_${it.id}" }) { bm ->
                        Surface(
                            onClick = { navigateTo(bm.url) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                            modifier = Modifier.testTag("browser_pinned_site_${bm.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(bm.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(bm.url.removePrefix("https://").removePrefix("http://"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { viewModel.deleteBookmark(bm) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove pinned site", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                if (savedReadingList.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "header_bookmarks") {
                        Text(
                            "Saved Bookmarks (${savedReadingList.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(savedReadingList, key = { "bm_${it.id}" }) { bm ->
                        Surface(
                            onClick = { navigateTo(bm.url) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(bm.url.removePrefix("https://").removePrefix("http://"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { viewModel.deleteBookmark(bm) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Delete bookmark", modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                // All Websites Quick Access Directory
                item(span = { GridItemSpan(maxLineSpan) }, key = "header_all_sites") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        Text(
                            "All Websites (${filteredQuickSites.size} of ${allQuickSites.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                BasicTextField(
                                    value = siteSearchQuery,
                                    onValueChange = { siteSearchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                                    decorationBox = { inner ->
                                        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp)) {
                                            if (siteSearchQuery.isEmpty()) {
                                                Text("Filter quick access sites…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            inner()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("browser_sites_search_input")
                                )
                                if (siteSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { siteSearchQuery = "" }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear site filter", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            siteCategories.forEach { cat ->
                                FilterChip(
                                    selected = selectedSiteCategory == cat,
                                    onClick = { selectedSiteCategory = cat },
                                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                    }
                }

                items(filteredQuickSites, key = { "site_${it.domain}" }) { site ->
                    val siteUrl = "https://${site.domain}"
                    val existingBm = pinnedUrlsByHost[extractHost(siteUrl)]
                    val isPinned = existingBm?.isPinnedShortcut == true
                    Surface(
                        onClick = { navigateTo(siteUrl) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        border = BorderStroke(
                            1.dp,
                            if (isPinned) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.testTag("browser_quick_site_${site.domain}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    site.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    site.domain,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (existingBm != null && isPinned) {
                                        viewModel.deleteBookmark(existingBm)
                                        viewModel.showToast("Unpinned ${site.displayName}")
                                    } else {
                                        viewModel.saveBookmark(site.displayName, siteUrl, pinned = true)
                                        viewModel.showToast("Pinned ${site.displayName} to Quick Access")
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = if (isPinned) "Unpin ${site.displayName}" else "Pin ${site.displayName}",
                                    tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                item(span = { GridItemSpan(maxLineSpan) }, key = "browser_start_footer") {
                    Spacer(Modifier.height(20.dp))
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
                                ws.allowFileAccess = false
                                ws.allowContentAccess = false
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    ws.safeBrowsingEnabled = true
                                }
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
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                    if (scheme != "http" && scheme != "https") {
                                        return true
                                    }
                                    return false
                                }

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
                                        Text("Stop & Save")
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
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("browser_auto_detect_banner")
                            ) {
                                Column(
                                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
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
                                                text = "${s.totalSkipped} non-chapters filtered · ready for EPUB",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        IconButton(onClick = { bannerDismissedForUrl = s.pageUrl }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss banner", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Button(
                                        onClick = { showAutoScrapeSheet = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 8.dp)
                                            .testTag("browser_open_autoscrape_button")
                                    ) {
                                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Review & Build EPUB", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }

                    // One-tap Batch Queue pill when user queues several novels from the browser
                    AnimatedVisibility(visible = queuedNovels.isNotEmpty() && !isScraperBusy) {
                        Surface(
                            onClick = { viewModel.startBatchScrapeQueue() },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shadowElevation = 6.dp,
                            modifier = Modifier.testTag("browser_batch_queue_pill")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(16.dp))
                                Text(
                                    "Scrape All (${queuedNovels.size} queued)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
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
    val activeScan = scanResult
    if (showAutoScrapeSheet && activeScan != null) {
        ModalBottomSheet(
            onDismissRequest = { showAutoScrapeSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            AutoScrapeSheetContent(
                scan = activeScan,
                isBusy = isScraperBusy,
                progressText = scraperProgressText,
                settings = settings,
                onUpdateSettings = viewModel::updateSettings,
                onStartCompile = { title, author, selectedLinks, tocUrl, firstChapterUrl ->
                    viewModel.autoScrapeFromBrowser(
                        sourceUrl = activeScan.pageUrl,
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
                onAddToQueue = { title, author, selectedLinks, tocUrl, firstChapterUrl ->
                    viewModel.addBrowserNovelToBatchQueue(
                        sourceUrl = activeScan.pageUrl,
                        title = title,
                        author = author,
                        chapterLinks = selectedLinks,
                        tocUrl = tocUrl,
                        firstChapterUrl = firstChapterUrl
                    )
                    showAutoScrapeSheet = false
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
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Browser Controls", style = MaterialTheme.typography.headlineMedium)
                if (matchedProfile != null) {
                    Text("Matched profile: ${matchedProfile.displayName} (${matchedProfile.bodySelector})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    TextButton(onClick = {
                        currentUrl = ""; urlInput = ""; scanResult = null; showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Home, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Home", maxLines = 1)
                    }
                    TextButton(onClick = {
                        if (currentUrl.isNotBlank()) viewModel.saveBookmark(pageTitle.ifBlank { currentUrl }, currentUrl, false)
                        viewModel.showToast("Saved to Reading List")
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.BookmarkBorder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Bookmark", maxLines = 1)
                    }
                    TextButton(onClick = {
                        webViewRef?.evaluateJavascript(WebNovelScraper.USERSCRIPT_VISUAL_PICKER, null)
                        viewModel.showToast("Tap any title or paragraph on the page to capture selector")
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Colorize, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Picker", maxLines = 1)
                    }
                    TextButton(onClick = {
                        translationBanner = "Auto-translate (${settings.targetTranslationLang}): powered by your configured API key in Studio → Settings & Stats."
                        showMenuSheet = false
                    }) {
                        Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp)); Text("Translate", maxLines = 1)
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
    // Add Quick Access Website Dialog
    if (showAddSiteDialog) {
        var siteName by remember { mutableStateOf("") }
        var siteUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSiteDialog = false },
            title = { Text("Add Quick Access Site") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = siteName,
                        onValueChange = { siteName = it },
                        label = { Text("Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("browser_add_site_name_input")
                    )
                    OutlinedTextField(
                        value = siteUrl,
                        onValueChange = { siteUrl = it },
                        label = { Text("Website URL (e.g. royalroad.com)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("browser_add_site_url_input")
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val trimmed = siteUrl.trim()
                    if (trimmed.isNotBlank()) {
                        val fullUrl = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
                        val host = extractHost(fullUrl).ifBlank { trimmed }
                        val title = siteName.trim().ifBlank { host }
                        viewModel.saveBookmark(title, fullUrl, pinned = true)
                        viewModel.saveCustomSiteProfile(host, title, "h1", "article, .chapter-content, #chapter-content", "a[rel=next]")
                        showAddSiteDialog = false
                    }
                }) { Text("Pin Site") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSiteDialog = false }) { Text("Cancel") }
            }
        )
    }
}

private fun extractHost(url: String): String =
    runCatching { java.net.URI(url).host?.lowercase()?.removePrefix("www.").orEmpty() }
        .getOrDefault(url.lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/'))

private fun classifySiteDomain(domain: String): String {
    val d = domain.lowercase()
    return when {
        d.contains("archiveofourown") || d.contains("fanfiction") || d.contains("quotev") || d.contains("inkitt") || d.contains("fanfic") || d.contains("tthfanfic") -> "Fanfic"
        d.contains("forum") || d.contains("spacebattles") || d.contains("sufficientvelocity") || d.contains("questionablequesting") || d.contains("fiction.live") || d.contains("bulbagarden") -> "Forums"
        d.contains("syosetu") || d.contains("kakuyomu") || d.contains("munpia") || d.contains("novelpia") || d.contains("kakao") || d.contains("naver") || d.contains("qidian") || d.contains("jjwxc") || d.contains("ciweimao") -> "Asian Raws"
        d.contains("novelupdates") || d.contains("webnovelfinder") || d.contains("novelpedia") -> "Directories"
        d.contains("royalroad") || d.contains("scribblehub") || d.contains("wuxiaworld") || d.contains("webnovel.com") || d.contains("wattpad") || d.contains("tapas") || d.contains("j-novel") || d.contains("goodnovel") || d.contains("meganovel") || d.contains("chereads") -> "Indie"
        else -> "Aggregators"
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
