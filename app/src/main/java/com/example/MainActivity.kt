package com.example

import android.content.Intent
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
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
import com.example.ui.guide.AppGuideDialog
import com.example.ui.library.LibraryScreen
import com.example.ui.reader.ReaderScreen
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
    TopDestination("browser", "Browser", Icons.Rounded.Language, Icons.Outlined.Language),
    TopDestination("studio", "Studio", Icons.Rounded.Tune, Icons.Outlined.Tune),
)

class MainActivity : ComponentActivity() {
    private val viewModel: LuminaViewModel by viewModels()
    private val volumeEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    @Volatile
    private var isInReader = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingEpubIntent(intent)

        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            var isUnlocked by remember { mutableStateOf(false) }
            var hadLockEnabled by remember { mutableStateOf<Boolean?>(null) }
            val lifecycleOwner = LocalLifecycleOwner.current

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
                        onReaderVisibilityChanged = { isInReader = it }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingEpubIntent(intent)
    }

    private fun handleIncomingEpubIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            val name = runCatching {
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
                }
            }.getOrNull() ?: "opened_book.epub"
            viewModel.importFiles(listOf(uri), getFileName = { name })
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
}

@Composable
private fun LuminaApp(
    viewModel: LuminaViewModel,
    volumeEvents: MutableSharedFlow<Int>,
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
    val loadedSettings by viewModel.settingsStore.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    var showGuideDialog by remember { mutableStateOf(false) }
    var checkedFirstRun by remember { mutableStateOf(false) }

    LaunchedEffect(loadedSettings) {
        val s = loadedSettings ?: return@LaunchedEffect
        if (!checkedFirstRun) {
            checkedFirstRun = true
            if (!s.hasSeenOnboarding) {
                showGuideDialog = true
            }
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastMessage) {
        toastMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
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
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            NavigationBarItem(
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
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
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
                    NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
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
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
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
                                onOpenGuide = { showGuideDialog = true }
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
                                onOpenGuide = { showGuideDialog = true }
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
}
