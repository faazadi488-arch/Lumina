package com.example.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.data.BookEntity
import com.example.data.ChapterEntity
import com.example.data.LuminaDatabase
import com.example.data.LuminaRepository
import com.example.data.ReaderSettingsStore
import com.example.data.ScraperJobEntity
import com.example.data.UniversalAiRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android Foreground Service that keeps single-novel and multi-novel scraping running
 * reliably in the background even if the user closes or swipes away the app.
 *
 * Supports:
 *  - Adaptive parallel batch scraping (1–5 novels dynamically scaled by device resources)
 *  - Live progress notification with a "Stop & Save" action button
 *  - Automatic EPUB naming: "<Novel Title> (Ch. First–Last)"
 *  - Graceful stop: saves every chapter already scraped into an EPUB file in the Library
 */
class ScrapeForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var repository: LuminaRepository
    private lateinit var notificationManager: NotificationManager
    private val cachedSettings = java.util.concurrent.atomic.AtomicReference(com.example.data.ReaderSettings())

    override fun onCreate() {
        super.onCreate()
        val settingsStore = ReaderSettingsStore(applicationContext)
        val db = LuminaDatabase.getInstance(applicationContext)
        val aiRepo = UniversalAiRepository { cachedSettings.get() }
        repository = LuminaRepository(applicationContext, db.luminaDao(), settingsStore, aiRepo)
        notificationManager = getSystemService(NotificationManager::class.java)
        ensureChannel()
        serviceScope.launch {
            runCatching { settingsStore.settingsFlow.first() }
                .onSuccess { cachedSettings.set(it) }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_AND_SAVE -> {
                ScrapeJobCoordinator.requestStopAndSave()
                updateNotification("Stopping & saving scraped chapters…", 0, 0, indeterminate = true)
                return START_NOT_STICKY
            }
            ACTION_START_BATCH -> {
                val batchKey = intent.getStringExtra(EXTRA_BATCH_KEY)
                val tasks = ScrapeJobCoordinator.takeBatch(batchKey)
                if (tasks.isNullOrEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val title = if (tasks.size == 1) tasks.first().title else "${tasks.size} novels"
                val totalEst = tasks.sumOf {
                    if (it.mode == PendingScrapeTask.Mode.AUTO_BROWSER) {
                        it.chapterLinks.size.coerceAtLeast(1)
                    } else {
                        (it.endChapter - it.startChapter + 1).coerceAtLeast(1)
                    }
                }
                startForegroundSafe(buildNotification("Scraping $title…", 0, totalEst, indeterminate = true))
                ScrapeJobCoordinator.markStarted(title, totalEst, tasks.size)

                serviceScope.launch {
                    runBatch(applicationContext, repository, tasks) { msg, done, total ->
                        updateNotification(msg, done, total, indeterminate = false)
                    }.also { (summaryMsg, _, _) ->
                        postCompletionNotification(summaryMsg)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Novel Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live progress for background web novel scraping and EPUB building"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(
        content: String,
        progress: Int,
        max: Int,
        indeterminate: Boolean,
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ScrapeForegroundService::class.java).apply {
                action = ACTION_STOP_AND_SAVE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Lumina Novel Scraper")
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setProgress(max.coerceAtLeast(1), progress.coerceIn(0, max.coerceAtLeast(1)), indeterminate)
            .addAction(
                android.R.drawable.ic_media_pause,
                "Stop & Save",
                stopIntent
            )
            .build()
    }

    private fun updateNotification(content: String, progress: Int, max: Int, indeterminate: Boolean) {
        runCatching {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(content, progress, max, indeterminate))
        }
    }

    private fun postCompletionNotification(message: String) {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val done = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Lumina Scrape Complete")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching {
            notificationManager.notify(NOTIFICATION_DONE_ID, done)
        }
    }

    companion object {
        const val CHANNEL_ID = "lumina_scraper_channel"
        const val NOTIFICATION_ID = 4102
        const val NOTIFICATION_DONE_ID = 4103
        const val ACTION_START_BATCH = "com.example.lumina.ACTION_START_SCRAPE_BATCH"
        const val ACTION_STOP_AND_SAVE = "com.example.lumina.ACTION_STOP_AND_SAVE_SCRAPE"
        const val EXTRA_BATCH_KEY = "extra_batch_key"

        fun startBatch(context: Context, tasks: List<PendingScrapeTask>): Boolean {
            val key = ScrapeJobCoordinator.enqueueBatch(tasks)
            val intent = Intent(context, ScrapeForegroundService::class.java).apply {
                action = ACTION_START_BATCH
                putExtra(EXTRA_BATCH_KEY, key)
            }
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            }.getOrDefault(false)
        }

        fun requestStop(context: Context) {
            ScrapeJobCoordinator.requestStopAndSave()
            val intent = Intent(context, ScrapeForegroundService::class.java).apply {
                action = ACTION_STOP_AND_SAVE
            }
            runCatching { context.startService(intent) }
        }

        /**
         * Executes one or several novels together with adaptive parallelism (1–5 novels
         * dynamically scaled by RAM, battery, thermals, and active reading state), compiling every
         * novel's scraped chapters into a real EPUB named "<Title> (Ch. First–Last)".
         * If stopped early via ScrapeJobCoordinator.requestStopAndSave(), saves every chapter
         * scraped so far instead of discarding them.
         */
        suspend fun runBatch(
            context: Context,
            repository: LuminaRepository,
            tasks: List<PendingScrapeTask>,
            onNotify: (msg: String, done: Int, total: Int) -> Unit = { _, _, _ -> },
        ): Triple<String, Int, Long?> = coroutineScope {
            val gate = AdaptiveConcurrencyGate(context)
            val totalEstAll = tasks.sumOf {
                if (it.mode == PendingScrapeTask.Mode.AUTO_BROWSER) {
                    it.chapterLinks.size.coerceAtLeast(1)
                } else {
                    (it.endChapter - it.startChapter + 1).coerceAtLeast(1)
                }
            }
            val doneChaptersAll = AtomicInteger(0)
            val savedTitles = mutableListOf<String>()
            val savedCount = AtomicInteger(0)
            var lastBookId: Long? = null

            val results = tasks.map { task ->
                async(Dispatchers.IO) {
                    gate.withAdaptivePermit({ it.scrapeParallelism }) {
                        if (ScrapeJobCoordinator.shouldStop()) return@withAdaptivePermit null
                        val baseTitle = task.title.trim().ifBlank { "Web Novel" }
                        val finalAuthor = task.author.trim().ifBlank { "Web Novel" }
                        val estCount = if (task.mode == PendingScrapeTask.Mode.AUTO_BROWSER) {
                            task.chapterLinks.size.coerceAtLeast(1)
                        } else {
                            (task.endChapter - task.startChapter + 1).coerceAtLeast(1)
                        }
                        val jobId = repository.upsertScraperJob(
                            ScraperJobEntity(
                                title = baseTitle,
                                author = finalAuthor,
                                sourceUrl = task.sourceUrl.trim(),
                                mirrorUrl = task.mirrorUrl.trim(),
                                startChapter = task.startChapter,
                                endChapter = if (task.mode == PendingScrapeTask.Mode.AUTO_BROWSER) estCount else task.endChapter,
                                status = "RUNNING",
                                cookiesHeader = task.cookies,
                                userAgent = task.userAgent,
                                wifiOnly = task.wifiOnly
                            )
                        )

                        var prevForTask = 0
                        val progressCb: (Int, Int, String) -> Unit = { done, total, chTitle ->
                            val delta = (done - prevForTask).coerceAtLeast(0)
                            prevForTask = done
                            val globalDone = doneChaptersAll.addAndGet(delta)
                            val label = if (tasks.size > 1) "$baseTitle: $chTitle" else chTitle
                            val globalTotal = maxOf(totalEstAll, globalDone, total)
                            ScrapeJobCoordinator.updateProgress(globalDone, globalTotal, label)
                            onNotify("[$globalDone/$globalTotal] $label", globalDone, globalTotal)
                        }

                        val scrapeRes: Result<List<ChapterEntity>> = when (task.mode) {
                            PendingScrapeTask.Mode.AUTO_BROWSER -> WebNovelScraper.scrapeDetectedChapters(
                                sourceUrl = task.sourceUrl.trim(),
                                chapterLinks = task.chapterLinks,
                                tocUrl = task.tocUrl,
                                firstChapterUrl = task.firstChapterUrl,
                                maxFallbackChapters = task.maxFallbackChapters,
                                cookies = task.cookies,
                                userAgent = task.userAgent,
                                speedConfig = task.speedConfig,
                                shouldStop = ScrapeJobCoordinator::shouldStop,
                                onProgress = progressCb
                            )
                            PendingScrapeTask.Mode.RANGE -> WebNovelScraper.scrapeChapters(
                                startUrl = task.sourceUrl.trim(),
                                mirrorUrl = task.mirrorUrl.trim(),
                                startChapter = task.startChapter,
                                endChapter = task.endChapter,
                                cookies = task.cookies,
                                userAgent = task.userAgent,
                                speedConfig = task.speedConfig,
                                shouldStop = ScrapeJobCoordinator::shouldStop,
                                onProgress = progressCb
                            )
                        }

                        val chapters = scrapeRes.getOrNull().orEmpty().filter { it.content.isNotBlank() }
                        val wasStopped = ScrapeJobCoordinator.shouldStop()
                        if (chapters.isEmpty()) {
                            val err = scrapeRes.exceptionOrNull()
                            val errMsg = err?.localizedMessage.orEmpty()
                            if (!wasStopped) {
                                val report = AppErrorDiagnostics.diagnoseWebExtraction(
                                    url = task.sourceUrl,
                                    error = err,
                                    rawHtml = ""
                                )
                                ScrapeJobCoordinator.reportError(report)
                            }
                            repository.updateScraperJob(
                                ScraperJobEntity(
                                    id = jobId,
                                    title = baseTitle,
                                    author = finalAuthor,
                                    sourceUrl = task.sourceUrl.trim(),
                                    mirrorUrl = task.mirrorUrl.trim(),
                                    startChapter = task.startChapter,
                                    endChapter = estCount,
                                    status = if (wasStopped) "STOPPED" else "FAILED",
                                    lastError = if (wasStopped) "Stopped before any chapter finished" else errMsg.ifBlank { "No readable text found" },
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            return@withAdaptivePermit null
                        }

                        val namedTitle = formatScrapedNovelTitle(baseTitle, chapters, task.startChapter)
                        ScrapeJobCoordinator.updateStatus("Building EPUB: $namedTitle…")
                        val cover = EpubEngine.generateMinimalistCover(context, namedTitle, finalAuthor)
                        val book = BookEntity(
                            title = namedTitle,
                            author = finalAuthor,
                            tags = if (wasStopped) "Web Novel, Partial" else "Web Novel, EPUB",
                            collectionName = "Web Novels",
                            sourceUrl = task.sourceUrl.trim(),
                            mirrorUrl = task.mirrorUrl.trim(),
                            lastDownloadedChapter = chapters.last().chapterIndex + 1,
                            totalChapters = chapters.size,
                            wordCount = chapters.sumOf { it.wordCount },
                            coverPath = cover,
                            contentHash = EpubEngine.computeSha256(namedTitle + "|" + chapters.first().content)
                        )
                        val epubRes = EpubEngine.writeEpubFile(context, book, chapters)
                        val epubFile = epubRes.getOrNull()
                        val validation = EpubValidator.validate(epubFile)
                        if (!validation.isValid) {
                            ScrapeJobCoordinator.reportError(
                                AppErrorReport(
                                    title = "EPUB Verification Warning",
                                    reason = "The scraped EPUB for \"$namedTitle\" did not pass all integrity checks.",
                                    suggestion = "You can still preview the scraped chapters below or retry scraping from a different source/selector.",
                                    details = validation.issues.joinToString("\n")
                                )
                            )
                        }
                        val deviceSave = EpubDeviceStorage.saveNovelAndChapters(
                            context = context,
                            epubFile = epubFile,
                            namedNovelTitle = namedTitle,
                            chapters = chapters
                        )
                        val (bookId, _) = repository.saveBookWithChapters(
                            book.copy(
                                filePath = epubFile?.absolutePath.orEmpty(),
                                fileSizeBytes = epubFile?.length() ?: 0L
                            ),
                            chapters,
                            skipIfDuplicateHash = false
                        )
                        ScrapeJobCoordinator.setLatestPreview(
                            ScrapedContentPreview(
                                bookId = bookId,
                                title = namedTitle,
                                author = finalAuthor,
                                sourceUrl = task.sourceUrl.trim(),
                                validation = validation,
                                chapters = chapters.take(12).map { ch ->
                                    ScrapedChapterPreview(
                                        chapterIndex = ch.chapterIndex,
                                        title = ch.title,
                                        wordCount = ch.wordCount,
                                        excerpt = ch.content.trim().take(500)
                                    )
                                }
                            )
                        )
                        repository.updateScraperJob(
                            ScraperJobEntity(
                                id = jobId,
                                title = namedTitle,
                                author = finalAuthor,
                                sourceUrl = task.sourceUrl.trim(),
                                mirrorUrl = task.mirrorUrl.trim(),
                                startChapter = task.startChapter,
                                endChapter = task.endChapter,
                                lastCompletedChapter = chapters.size,
                                totalDetected = estCount,
                                status = if (wasStopped) "PARTIAL" else if (validation.isValid) "COMPLETED" else "WARNING",
                                targetBookId = bookId,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        synchronized(savedTitles) {
                            savedTitles.add(namedTitle)
                        }
                        savedCount.incrementAndGet()
                        Triple(bookId, chapters.size, deviceSave.epubPublicLocation.isNotBlank())
                    }
                }
            }.awaitAll()

            val pairs = results.filterNotNull()
            lastBookId = pairs.lastOrNull()?.first
            val totalSavedChapters = pairs.sumOf { it.second }
            val exportedToDownloads = pairs.any { it.third }
            val storageSuffix = if (exportedToDownloads) " · Saved to Downloads/Lumina" else " · Saved on device"
            val wasStopped = ScrapeJobCoordinator.shouldStop()
            val message = when {
                pairs.isEmpty() && wasStopped -> "Stopped — no chapters were finished yet."
                pairs.isEmpty() -> "No readable chapters found to compile."
                pairs.size == 1 && wasStopped -> "Stopped & saved \"${savedTitles.first()}\" ($totalSavedChapters ch)$storageSuffix"
                pairs.size == 1 -> "Compiled \"${savedTitles.first()}\" ($totalSavedChapters ch)$storageSuffix"
                wasStopped -> "Stopped & saved ${pairs.size} novels ($totalSavedChapters ch)$storageSuffix"
                else -> "Compiled ${pairs.size} novels ($totalSavedChapters ch)$storageSuffix"
            }
            ScrapeJobCoordinator.markFinished(message, savedBookId = if (tasks.size == 1) lastBookId else null)
            Triple(message, savedCount.get(), lastBookId)
        }
    }
}
