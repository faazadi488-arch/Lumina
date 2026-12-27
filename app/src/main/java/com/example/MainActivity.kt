package com.example

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import com.example.engine.AppErrorDiagnostics
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.example.engine.DeviceLibraryScanner
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.security.AppLockScreen
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.ui.LuminaViewModel
import com.example.ui.browser.BrowserScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.guide.AppGuideDialog
import com.example.ui.library.InternalFolderPickerDialog
import com.example.ui.library.LibraryScreen
import com.example.ui.reader.ReaderScreen
import com.example.ui.search.SearchScreen
import com.example.ui.studio.StudioScreen
import com.example.ui.theme.AppAppearance
import com.example.ui.theme.LuminaTheme
import kotlinx.coroutines.flow.MutableSharedFlow

private data class TopDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val topDestinations = listOf(
    TopDestination("library", "Library", Icons.Rounded.AutoStories, Icons.Outlined.AutoStories),
    TopDestination("search", "Search", Icons.Rounded.Search, Icons.Outlined.Search),
    TopDestination("browser", "Browser", Icons.Rounded.Language, Icons.Outlined.Language),
    TopDestination("studio", "Studio", Icons.Rounded.Tune, Icons.Outlined.Tune),
)

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_SHORTCUT_ACTION = "lumina_shortcut_action"
        const val SHORTCUT_CONTINUE = "continue"
        const val SHORTCUT_SEARCH = "search"
        const val SHORTCUT_STUDIO = "studio"
    }

    private val viewModel: LuminaViewModel by viewModels()
    private val volumeEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    private val pendingShortcutRoute = MutableSharedFlow<String>(extraBufferCapacity = 4)
    @Volatile
    private var isInReader = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            var isUnlocked by remember { mutableStateOf(false) }
            var hadLockEnabled by remember { mutableStateOf<Boolean?>(null) }
            val lifecycleOwner = LocalLifecycleOwner.current

            LaunchedEffect(settings.resourceMode) {
                com.example.engine.AdaptiveResourceGovernor.setUserPolicy(settings.resourceMode)
                com.example.engine.AdaptiveResourceGovernor.evaluate(this@MainActivity, forceRefresh = true)
            }

            LaunchedEffect(settings.flagSecureEnabled) {
                if (settings.flagSecureEnabled) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(settings.appLockEnabled) {
                if (hadLockEnabled == false && settings.appLockEnabled) {
                    // Keep the user unlocked while they finish configuring their password
                    isUnlocked = true
                }
                hadLockEnabled = settings.appLockEnabled
            }

            // Re-lock cleanly whenever the app leaves the foreground (if App Lock is enabled)
            DisposableEffect(lifecycleOwner, settings.appLockEnabled) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP && settings.appLockEnabled) {
                        isUnlocked = false
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            LuminaTheme(appearance = AppAppearance.fromId(settings.appAppearance)) {
                if (settings.appLockEnabled && !isUnlocked) {
                    AppLockScreen(
                        biometricsEnabled = settings.appLockBiometricsEnabled,
                        passwordSalt = settings.appLockSalt,
                        passwordHash = settings.appLockPasswordHash,
                        onUnlocked = { isUnlocked = true }
                    )
                } else {
                    LuminaApp(
                        viewModel = viewModel,
                        volumeEvents = volumeEvents,
                        shortcutEvents = pendingShortcutRoute,
                        onReaderVisibilityChanged = { inReader ->
                            isInReader = inReader
                            com.example.engine.AdaptiveResourceGovernor.setReaderActive(inReader)
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val shortcut = intent.getStringExtra(EXTRA_SHORTCUT_ACTION)
        if (!shortcut.isNullOrBlank()) {
            pendingShortcutRoute.tryEmit(shortcut)
            return
        }
        when (intent.action) {
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return
                val name = runCatching {
                    contentResolver.query(uri, null, null, null, null)?.use { c ->
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                    }
                }.getOrNull() ?: "opened_book.epub"
                viewModel.importFiles(listOf(uri), getFileName = { name })
            }
            Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
                if (sharedText.isNotBlank()) {
                    val urlMatch = Regex("""https?://\S+""").find(sharedText)?.value
                    if (urlMatch != null) {
                        viewModel.queueUrlForScraper(urlMatch)
                        pendingShortcutRoute.tryEmit(SHORTCUT_STUDIO)
                        viewModel.showToast("Sent link to Lumina Web Scraper")
                    } else {
                        viewModel.showToast("Received text (${sharedText.take(40)}…)")
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isInReader && viewModel.settings.value.volumeKeysAction != "off") {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    volumeEvents.tryEmit(1)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    volumeEvents.tryEmit(-1)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        com.example.engine.AdaptiveResourceGovernor.reportMemoryTrim(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            runCatching {
                coil.Coil.imageLoader(this).memoryCache?.clear()
            }
        }
    }
}

@Composable
private fun LuminaApp(
    viewModel: LuminaViewModel,
    volumeEvents: MutableSharedFlow<Int>,
    shortcutEvents: MutableSharedFlow<String>,
    onReaderVisibilityChanged: (Boolean) -> Unit,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: "library"
    val showNavigation = !currentRoute.startsWith("reader")

    LaunchedEffect(showNavigation) {
        onReaderVisibilityChanged(!showNavigation)
    }

    val books by viewModel.books.collectAsStateWithLifecycle()

    LaunchedEffect(shortcutEvents, books.size) {
        shortcutEvents.collect { action ->
            when (action) {
                MainActivity.SHORTCUT_SEARCH -> navController.navigate("search") { launchSingleTop = true }
                MainActivity.SHORTCUT_STUDIO -> navController.navigate("studio") { launchSingleTop = true }
                MainActivity.SHORTCUT_CONTINUE -> {
                    val lastBook = books.maxByOrNull { it.lastReadTimestamp } ?: books.firstOrNull()
                    if (lastBook != null) {
                        navController.navigate("reader/${lastBook.id}") { launchSingleTop = true }
                    }
                }
            }
        }
    }
    val collections by viewModel.collections.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val vocab by viewModel.vocab.collectAsStateWithLifecycle()
    val rules by viewModel.pronunciationRules.collectAsStateWithLifecycle()
    val jobs by viewModel.scraperJobs.collectAsStateWithLifecycle()
    val siteProfiles by viewModel.siteProfiles.collectAsStateWithLifecycle()
    val bookmarks by viewModel.browserBookmarks.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val readerState by viewModel.readerState.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsState.collectAsStateWithLifecycle()
    val scraperPreview by viewModel.scraperPreview.collectAsStateWithLifecycle()
    val isScraperBusy by viewModel.isScraperBusy.collectAsStateWithLifecycle()
    val scraperProgress by viewModel.scraperProgressText.collectAsStateWithLifecycle()
    val unlockedHidden by viewModel.unlockedHiddenShelf.collectAsStateWithLifecycle()
    val toastMessage by viewModel.toastMessage.collectAsStateWithLifecycle()
    val errorReport by viewModel.errorDialog.collectAsStateWithLifecycle()
    val loadedSettings by viewModel.settingsStore.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showGuideDialog by remember { mutableStateOf(false) }
    var showStoragePermissionDialog by remember { mutableStateOf(false) }
    var showAddMoreFoldersDialog by remember { mutableStateOf(false) }
    var showStartupInternalFolderPicker by remember { mutableStateOf(false) }
    var checkedFirstRun by remember { mutableStateOf(false) }
    var waitingForAllFilesGrant by remember { mutableStateOf(false) }

    val legacyStoragePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startDeviceStorageScan(forceFullDevice = true)
        }
    }

    val startupFolderPicker = rememberLauncherForActivityResult(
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
            showAddMoreFoldersDialog = true
        }
    }

    LaunchedEffect(loadedSettings) {
        val s = loadedSettings ?: return@LaunchedEffect
        if (!checkedFirstRun) {
            checkedFirstRun = true
            if (!s.hasSeenOnboarding) {
                showGuideDialog = true
            }
            // Do NOT auto-index on every launch — users update folders individually from Import
            val hasPerm = DeviceLibraryScanner.hasStoragePermission(context)
            val hasFolders = s.libraryScanFolders.isNotBlank()
            if (!s.hasSeenOnboarding && !hasPerm && !hasFolders) {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    legacyStoragePermLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
                } else {
                    showStoragePermissionDialog = true
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner, waitingForAllFilesGrant) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && waitingForAllFilesGrant) {
                waitingForAllFilesGrant = false
                if (DeviceLibraryScanner.hasStoragePermission(context)) {
                    viewModel.startDeviceStorageScan(forceFullDevice = true)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val undoDeleteSnapshot by viewModel.undoDeleteSnapshot.collectAsStateWithLifecycle()
    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }
    LaunchedEffect(undoDeleteSnapshot) {
        val snap = undoDeleteSnapshot ?: return@LaunchedEffect
        val res = snackbarHostState.showSnackbar(
            message = "Removed \"${snap.book.title}\"",
            actionLabel = "Undo",
            duration = androidx.compose.material3.SnackbarDuration.Long
        )
        if (res == androidx.compose.material3.SnackbarResult.ActionPerformed) {
            viewModel.undoDeleteBook()
        } else {
            viewModel.dismissUndoDelete()
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 720.dp

        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showNavigation && !useRail) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 1.dp
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .heightIn(min = 58.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            topDestinations.forEach { dest ->
                                val selected = currentRoute == dest.route
                                val activeColor = MaterialTheme.colorScheme.primary
                                val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 58.dp)
                                        .clickable {
                                            navController.navigate(dest.route) {
                                                popUpTo("library") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                        .testTag("nav_${dest.route}"),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(32.dp)
                                            .height(2.dp)
                                            .background(if (selected) activeColor else Color.Transparent)
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                        tint = if (selected) activeColor else inactiveColor,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = dest.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            letterSpacing = 0.8.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else inactiveColor,
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(8.dp))
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showNavigation && useRail) {
                    NavigationRail(containerColor = MaterialTheme.colorScheme.background) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(dest.route) {
                                        popUpTo("library") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label
                                    )
                                },
                                label = {
                                    Text(
                                        dest.label.uppercase(),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground
                                ),
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).background(MaterialTheme.colorScheme.background)) {
                    // Subtle mode-matched cat-face line drawing watermark (hidden in Reader & E-Ink)
                    val appearance = AppAppearance.fromId(settings.appAppearance)
                    val catBgRes = when (appearance) {
                        AppAppearance.DARK, AppAppearance.OLED -> R.drawable.img_bg_cat_dark_1798403242742
                        AppAppearance.GREY -> R.drawable.img_bg_cat_grey_1798403256081
                        AppAppearance.LIGHT -> R.drawable.img_bg_cat_light_1798403243985
                        AppAppearance.EINK -> null
                    }
                    val catBgAlpha = when (appearance) {
                        AppAppearance.DARK -> 0.30f
                        AppAppearance.OLED -> 0.16f
                        AppAppearance.GREY -> 0.32f
                        AppAppearance.LIGHT -> 0.38f
                        AppAppearance.EINK -> 0f
                    }
                    if (showNavigation && catBgRes != null) {
                        val previewPainter = if (LocalInspectionMode.current) painterResource(catBgRes) else null
                        AsyncImage(
                            model = catBgRes,
                            contentDescription = null,
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(catBgAlpha)
                        )
                        // Gentle vertical veil keeps top mastheads & bottom labels crisp
                        val bg = MaterialTheme.colorScheme.background
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to bg.copy(alpha = 0.65f),
                                            0.32f to bg.copy(alpha = 0.12f),
                                            0.78f to bg.copy(alpha = 0.08f),
                                            1.0f to bg.copy(alpha = 0.45f)
                                        )
                                    )
                                )
                        )
                    }
                    NavHost(
                        navController = navController,
                        startDestination = "library"
                    ) {
                        composable("library") {
                            LibraryScreen(
                                books = books,
                                collections = collections,
                                stats = stats,
                                settings = settings,
                                unlockedHiddenShelf = unlockedHidden,
                                viewModel = viewModel,
                                onOpenBook = { bookId -> navController.navigate("reader/$bookId") },
                                onOpenUrlInScraper = { url ->
                                    viewModel.queueUrlForScraper(url)
                                    navController.navigate("studio") {
                                        launchSingleTop = true
                                    }
                                },
                                onOpenGuide = { showGuideDialog = true },
                                onOpenApiKeys = {
                                    viewModel.queueOpenStudioTab(3)
                                    navController.navigate("studio") { launchSingleTop = true }
                                },
                                onOpenSearch = {
                                    navController.navigate("search") {
                                        popUpTo("library") { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            )
                        }
                        composable("search") {
                            SearchScreen(
                                books = books,
                                collections = collections,
                                settings = settings,
                                unlockedHiddenShelf = unlockedHidden,
                                viewModel = viewModel,
                                onOpenBook = { bookId -> navController.navigate("reader/$bookId") }
                            )
                        }
                        composable("browser") {
                            BrowserScreen(
                                bookmarks = bookmarks,
                                siteProfiles = siteProfiles,
                                settings = settings,
                                isScraperBusy = isScraperBusy,
                                scraperProgressText = scraperProgress,
                                viewModel = viewModel,
                                onExtractToScraper = { url ->
                                    viewModel.queueUrlForScraper(url)
                                    navController.navigate("studio") { launchSingleTop = true }
                                },
                                onOpenBook = { bookId -> navController.navigate("reader/$bookId") }
                            )
                        }
                        composable("studio") {
                            StudioScreen(
                                books = books,
                                stats = stats,
                                vocab = vocab,
                                rules = rules,
                                jobs = jobs,
                                siteProfiles = siteProfiles,
                                scraperPreview = scraperPreview,
                                isScraperBusy = isScraperBusy,
                                scraperProgressText = scraperProgress,
                                settings = settings,
                                viewModel = viewModel,
                                onOpenGuide = { showGuideDialog = true },
                                onOpenBook = { bookId -> navController.navigate("reader/$bookId") }
                            )
                        }
                        composable(
                            route = "reader/{bookId}",
                            arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                        ) { entry ->
                            val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                            ReaderScreen(
                                bookId = bookId,
                                viewModel = viewModel,
                                onBack = { navController.popBackStack() },
                                readerState = readerState,
                                ttsState = ttsState,
                                settings = settings,
                                volumeEventFlow = volumeEvents
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGuideDialog) {
        val isFirstRun = loadedSettings?.hasSeenOnboarding == false
        AppGuideDialog(
            currentAppearance = settings.appAppearance,
            isFirstRun = isFirstRun,
            onSelectAppearance = { modeId -> viewModel.updateSettings { it.copy(appAppearance = modeId) } },
            onDismiss = {
                showGuideDialog = false
                if (isFirstRun) viewModel.markOnboardingSeen()
            }
        )
    }

    // Startup Storage Permission Prompt (Android 11+ All Files Access or Fast Folder Picker)
    if (showStoragePermissionDialog && !showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showStoragePermissionDialog = false },
            title = { Text("Scan Device for Books") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Allow Lumina to find all EPUB and PDF files on your device and tag them in the background—or pick specific book folders for faster scanning.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = {
                            showStoragePermissionDialog = false
                            waitingForAllFilesGrant = true
                            runCatching {
                                context.startActivity(DeviceLibraryScanner.buildAllFilesAccessIntent(context))
                            }.onFailure {
                                viewModel.showToast("Could not open storage permission settings")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Allow Storage Access", maxLines = 1) }
                    OutlinedButton(
                        onClick = {
                            showStoragePermissionDialog = false
                            showStartupInternalFolderPicker = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Pick Specific Folders", maxLines = 1) }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStoragePermissionDialog = false }) { Text("Not Now") }
            }
        )
    }

    // Internal lightweight folder browser for startup setup
    if (showStartupInternalFolderPicker) {
        InternalFolderPickerDialog(
            onDismiss = { showStartupInternalFolderPicker = false },
            onFolderSelected = { path ->
                showStartupInternalFolderPicker = false
                viewModel.addScanFolderPath(path)
                showAddMoreFoldersDialog = true
            },
            onUseSystemPickerFallback = { startupFolderPicker.launch(null) }
        )
    }

    // Multi-folder chaining dialog after picking a folder at startup
    if (showAddMoreFoldersDialog) {
        val count = settings.libraryScanFolders.lines().count { it.isNotBlank() }
        AlertDialog(
            onDismissRequest = {
                showAddMoreFoldersDialog = false
                viewModel.startDeviceStorageScan()
            },
            title = { Text("$count Folder${if (count == 1) "" else "s"} Selected") },
            text = {
                Text(
                    "Want to add another book folder to import from, or start indexing now? You can always add or remove folders later in Library → Folders.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(onClick = {
                    showAddMoreFoldersDialog = false
                    viewModel.startDeviceStorageScan()
                }) { Text("Scan Now") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddMoreFoldersDialog = false
                    showStartupInternalFolderPicker = true
                }) { Text("Add Another") }
            }
        )
    }

    // Global Detailed Error Explanation Dialog
    errorReport?.let { report ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissError() },
            icon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(report.title) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Why this happened", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                    Text(report.reason, style = MaterialTheme.typography.bodyMedium)
                    Text("What to try next", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(report.suggestion, style = MaterialTheme.typography.bodySmall)
                    if (report.details.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                report.details,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.dismissError() }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val logs = AppErrorDiagnostics.formatLogSnapshot()
                    val fullText = buildString {
                        appendLine(report.title)
                        appendLine("Why: ${report.reason}")
                        appendLine("Try: ${report.suggestion}")
                        if (report.details.isNotBlank()) appendLine(report.details)
                        if (logs.isNotBlank()) {
                            appendLine()
                            appendLine("--- Diagnostic Log ---")
                            append(logs)
                        }
                    }
                    cm?.setPrimaryClip(ClipData.newPlainText("Lumina Error Details", fullText))
                    viewModel.showToast("Error details & log copied")
                }) { Text("Copy Details") }
            }
        )
    }
}
