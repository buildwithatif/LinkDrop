package com.linkdrop.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.extractor.OkHttpNewPipeDownloader
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.util.FileActions
import com.linkdrop.app.util.Formatters
import com.linkdrop.app.util.UrlParser
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var app: LinkDropApplication
    private lateinit var notificationHelper: DownloadNotificationHelper

    private val activeJobs = ConcurrentHashMap<Long, Job>()
    private val processIds = ConcurrentHashMap<Long, String>()
    private val pausedIds = ConcurrentHashMap.newKeySet<Long>()
    private val canceledIds = ConcurrentHashMap.newKeySet<Long>()

    private val permitMutex = kotlinx.coroutines.sync.Mutex()
    private val waitingSlots = java.util.concurrent.ConcurrentLinkedQueue<kotlinx.coroutines.CompletableDeferred<Unit>>()
    private var runningCount = 0

    @Volatile
    private var currentLimit = 2

    private val speedRegex = Regex("""at\s+([0-9.]+\s*[KMGTP]?i?B/s)""", RegexOption.IGNORE_CASE)
    private val totalSizeRegex = Regex("""of\s+~?\s*([0-9.]+)\s*([KMGTP]?i?B)""", RegexOption.IGNORE_CASE)

    override fun onCreate() {
        super.onCreate()
        app = application as LinkDropApplication
        notificationHelper = DownloadNotificationHelper(this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafely()

        when (intent?.action) {
            ACTION_ENQUEUE -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) launchDownload(id)
            }

            ACTION_PAUSE -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) pauseDownload(id)
            }

            ACTION_RESUME, ACTION_RETRY -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) resumeDownload(id)
            }

            ACTION_CANCEL -> {
                val id = intent.getLongExtra(EXTRA_DOWNLOAD_ID, -1L)
                if (id > 0L) cancelDownload(id)
            }
        }

        return START_NOT_STICKY
    }

    private suspend fun acquireSlot(limit: Int) {
        val waiter: kotlinx.coroutines.CompletableDeferred<Unit>? = permitMutex.withLock {
            currentLimit = limit
            if (runningCount < currentLimit) {
                runningCount++
                null
            } else {
                kotlinx.coroutines.CompletableDeferred<Unit>().also { waitingSlots.add(it) }
            }
        }
        waiter?.await()
    }

    private suspend fun releaseSlot() {
        permitMutex.withLock {
            if (runningCount > 0) runningCount--
            while (runningCount < currentLimit) {
                val next = waitingSlots.poll() ?: break
                if (next.complete(Unit)) {
                    runningCount++
                }
            }
        }
    }

    private fun startForegroundSafely() {
        val notification = notificationHelper.buildSummaryNotification(max(1, activeJobs.size))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(DownloadNotificationHelper.SUMMARY_NOTIFICATION_ID, notification)
        }
    }

    private fun launchDownload(id: Long) {
        if (activeJobs.containsKey(id)) return
        canceledIds.remove(id)
        pausedIds.remove(id)

        val job = serviceScope.launch {
            val prefs = app.settingsDataStore.current()
            val desired = prefs.maxConcurrentDownloads.coerceIn(1, 4)

            val item = app.downloadRepository.getById(id) ?: return@launch
            notificationHelper.preloadThumbnail(item.thumbnailUrl)
            app.downloadRepository.updateStatus(id, DownloadStatus.QUEUED)
            notificationHelper.notifyItemProgress(item.copy(status = DownloadStatus.QUEUED))

            var slotAcquired = false
            try {
                acquireSlot(desired)
                slotAcquired = true
                if (canceledIds.contains(id) || pausedIds.contains(id)) return@launch
                val fresh = app.downloadRepository.getById(id) ?: return@launch
                executeDownloadWithFallbacks(
                    item = fresh,
                    turboAria2c = prefs.turboAria2cEnabled && app.isAria2cReady,
                    concurrentFragments = prefs.concurrentFragments.coerceIn(1, 16),
                    includePlaylists = prefs.includePlaylists,
                    smartFolders = prefs.smartFolders
                )
            } catch (_: CancellationException) {
                // Handled by pause/cancel state updates
            } catch (e: Throwable) {
                if (!canceledIds.contains(id) && !pausedIds.contains(id)) {
                    val raw = e.message.orEmpty().take(2000)
                    val friendly = Formatters.humanReadableError(raw)
                    app.downloadRepository.updateStatus(
                        id = id,
                        status = DownloadStatus.FAILED,
                        errorMessage = friendly,
                        rawErrorLog = raw.ifBlank { e.javaClass.simpleName }
                    )
                    app.downloadRepository.getById(id)?.let {
                        notificationHelper.notifyFailed(it, friendly)
                    }
                    Log.e(TAG, "Download $id failed: $raw", e)
                }
            } finally {
                if (slotAcquired) releaseSlot()
                activeJobs.remove(id)
                processIds.remove(id)
                maybeStopService()
            }
        }
        activeJobs[id] = job
    }

    private suspend fun executeDownloadWithFallbacks(
        item: DownloadItem,
        turboAria2c: Boolean,
        concurrentFragments: Int,
        includePlaylists: Boolean,
        smartFolders: Boolean
    ) {
        val stagingDir = FileActions.getStagingDirectory(applicationContext, item.id)
        val startTime = System.currentTimeMillis() - 1000L

        // 1. Try fast zero-Python direct OkHttp download first whenever available
        if (item.useDirectStream && !item.directDownloadUrl.isNullOrBlank()) {
            val directError = runCatching {
                executeDirectOkHttpDownload(item, stagingDir, smartFolders)
                return
            }.exceptionOrNull()

            if (canceledIds.contains(item.id) || pausedIds.contains(item.id)) return
            Log.w(TAG, "Direct download failed for ${item.id}, falling back to yt-dlp", directError)
            // Only abort if there's no yt-dlp source URL to fall back on
            if (item.sourceUrl.isBlank()) {
                throw directError ?: IllegalStateException("Direct download failed")
            }
        }

        // 2. Ensure yt-dlp native runtime is initialized before spawning
        if (!app.awaitYoutubeDlReady()) {
            throw IllegalStateException(app.engineInitError ?: "yt-dlp engine failed to initialize")
        }

        // 3. Execute yt-dlp with automatic aria2c->native and outdated-engine->update+retry fallbacks
        val firstAttempt = runCatching {
            executeYtDlpDownload(item, stagingDir, smartFolders, useAria2c = turboAria2c, concurrentFragments = concurrentFragments, includePlaylists = includePlaylists, startTimeMs = startTime)
        }
        if (firstAttempt.isSuccess || canceledIds.contains(item.id) || pausedIds.contains(item.id)) return

        val firstErr = firstAttempt.exceptionOrNull()
        val firstMsg = firstErr?.message.orEmpty()
        var effectiveErr: Throwable? = firstErr
        var effectiveMsg: String = firstMsg

        // Fallback A: aria2c SSL/cert.pem/network failure -> retry immediately with native yt-dlp -N
        if (turboAria2c) {
            Log.w(TAG, "aria2c failed for ${item.id}, retrying with native yt-dlp -N $concurrentFragments")
            val nativeRetry = runCatching {
                executeYtDlpDownload(item, stagingDir, smartFolders, useAria2c = false, concurrentFragments = concurrentFragments, includePlaylists = includePlaylists, startTimeMs = System.currentTimeMillis() - 1000L)
            }
            if (nativeRetry.isSuccess || canceledIds.contains(item.id) || pausedIds.contains(item.id)) return
            effectiveErr = nativeRetry.exceptionOrNull() ?: firstErr
            effectiveMsg = effectiveErr?.message.orEmpty()
            if (!Formatters.isOutdatedEngineError(effectiveMsg) && !Formatters.isOutdatedEngineError(firstMsg)) {
                throw effectiveErr ?: IllegalStateException("Download failed")
            }
        }

        // Fallback B: Outdated yt-dlp (e.g. bundled 2025.11.12) -> auto-update NIGHTLY once and retry once
        val shouldUpdate = Formatters.isOutdatedEngineError(effectiveMsg) || Formatters.isOutdatedEngineError(firstMsg)
        if (shouldUpdate && !Formatters.isInstagramLoginWall(effectiveMsg) && !Formatters.isInstagramLoginWall(firstMsg)) {
            app.downloadRepository.updateProgress(
                id = item.id,
                status = DownloadStatus.FETCHING,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = item.totalBytes,
                speedText = "Updating yt-dlp…",
                etaSeconds = -1L
            )
            notificationHelper.notifyItemProgress(item.copy(status = DownloadStatus.FETCHING))
            val updateOk = app.updateYoutubeDlNow(silent = false).isSuccess
            if (updateOk && !canceledIds.contains(item.id) && !pausedIds.contains(item.id)) {
                executeYtDlpDownload(item, stagingDir, smartFolders, useAria2c = false, concurrentFragments = concurrentFragments, includePlaylists = includePlaylists, startTimeMs = System.currentTimeMillis() - 1000L)
                return
            }
        }

        throw effectiveErr ?: IllegalStateException("Download failed")
    }

    private suspend fun executeDirectOkHttpDownload(item: DownloadItem, outputDir: File, smartFolders: Boolean) {
        val targetUrl = item.directDownloadUrl ?: throw IllegalStateException("Missing direct URL")
        val safeTitle = UrlParser.sanitizeFileName(item.title, 80)
        val outFile = File(outputDir, "$safeTitle.${item.formatExtension}")

        app.downloadRepository.updateProgress(
            id = item.id,
            status = DownloadStatus.DOWNLOADING,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = item.totalBytes,
            speedText = "",
            etaSeconds = -1L
        )

        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
        if (targetUrl.contains("cdninstagram.com", ignoreCase = true) ||
            targetUrl.contains("fbcdn.net", ignoreCase = true)
        ) {
            reqBuilder.header("Referer", "https://www.instagram.com/")
        }
        val request = reqBuilder.build()

        app.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP Error ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IllegalStateException("Empty response body")
            val contentLength = body.contentLength().takeIf { it > 0L } ?: item.totalBytes

            var downloaded = 0L
            var lastEmit = 0L
            val startedMs = System.currentTimeMillis()

            body.byteStream().use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (canceledIds.contains(item.id) || pausedIds.contains(item.id)) {
                            outFile.delete()
                            return
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 300L) {
                            lastEmit = now
                            val elapsedSec = max(0.2, (now - startedMs) / 1000.0)
                            val bytesPerSec = downloaded / elapsedSec
                            val progress = if (contentLength > 0L) {
                                (downloaded.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            val eta = if (contentLength > 0L && bytesPerSec > 100.0) {
                                ((contentLength - downloaded) / bytesPerSec).toLong()
                            } else -1L
                            val speed = Formatters.formatSpeed(bytesPerSec)

                            app.downloadRepository.updateProgress(
                                id = item.id,
                                status = DownloadStatus.DOWNLOADING,
                                progress = progress,
                                downloadedBytes = downloaded,
                                totalBytes = contentLength,
                                speedText = speed,
                                etaSeconds = eta
                            )
                            notificationHelper.notifyItemProgress(
                                item.copy(
                                    status = DownloadStatus.DOWNLOADING,
                                    progress = progress,
                                    downloadedBytes = downloaded,
                                    totalBytes = contentLength,
                                    speedText = speed,
                                    etaSeconds = eta
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }

            if (outFile.length() < 1024L) {
                outFile.delete()
                throw IllegalStateException("Direct stream returned an empty file")
            }

            completeItem(item, outFile, smartFolders)
        }
    }

    private suspend fun executeYtDlpDownload(
        item: DownloadItem,
        outputDir: File,
        smartFolders: Boolean,
        useAria2c: Boolean,
        concurrentFragments: Int,
        includePlaylists: Boolean,
        startTimeMs: Long
    ) {
        val processId = "linkdrop_${item.id}"
        processIds[item.id] = processId

        app.downloadRepository.updateProgress(
            id = item.id,
            status = DownloadStatus.FETCHING,
            progress = 0f,
            downloadedBytes = 0L,
            totalBytes = item.totalBytes,
            speedText = "",
            etaSeconds = -1L
        )
        notificationHelper.notifyItemProgress(item.copy(status = DownloadStatus.FETCHING))

        val outputTemplate = "${outputDir.absolutePath}/%(title).80s.%(ext)s"
        val request = YoutubeDLRequest(item.sourceUrl).apply {
            addOption("--no-mtime")
            addOption("--no-update")
            addOption("--http-chunk-size", "10M")
            addOption("--buffer-size", "16K")
            if (!includePlaylists) {
                addOption("--no-playlist")
            }
            addOption("-o", outputTemplate)

            if (useAria2c) {
                addOption("--downloader", "libaria2c.so")
                addOption("--downloader-args", "aria2c:-x 8 -s 8 -k 1M -c --check-certificate=false")
            } else {
                // Recommended by YTDLnis: native yt-dlp concurrent fragment downloads (fast & TLS-safe)
                addOption("-N", concurrentFragments.toString())
            }

            if (item.mediaKind == MediaKind.AUDIO) {
                val ext = item.formatExtension.ifBlank { "mp3" }
                addOption("-x")
                addOption("--audio-format", ext)
                addOption("--audio-quality", "0")
                if (ext == "mp3" || ext == "m4a") {
                    addOption("--embed-thumbnail")
                    addOption("--add-metadata")
                }
            } else {
                val selector = item.ytDlpFormatSelector?.takeIf { it.isNotBlank() }
                    ?: "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"
                addOption("-f", selector)
                addOption("--merge-output-format", "mp4")
                if (item.embedSubtitles) {
                    addOption("--write-subs")
                    addOption("--write-auto-subs")
                    addOption("--embed-subs")
                    addOption("--sub-langs", "en.*,en")
                }
            }

            if (!item.trimSection.isNullOrBlank()) {
                addOption("--download-sections", item.trimSection)
                addOption("--force-keyframes-at-cuts")
            }
        }

        var lastEmit = 0L
        var estimatedTotalBytes = item.totalBytes
        var lastSpeed = ""

        val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
            if (canceledIds.contains(item.id) || pausedIds.contains(item.id)) return@execute

            val isMerging = line.contains("[Merger]", ignoreCase = true) ||
                line.contains("[ExtractAudio]", ignoreCase = true) ||
                line.contains("[EmbedThumbnail]", ignoreCase = true) ||
                line.contains("Merging formats", ignoreCase = true)

            speedRegex.find(line)?.groupValues?.getOrNull(1)?.let {
                lastSpeed = it
            }

            totalSizeRegex.find(line)?.let { m ->
                val num = m.groupValues[1].toDoubleOrNull() ?: 0.0
                val unit = m.groupValues[2].uppercase()
                val multiplier = when {
                    unit.startsWith("G") -> 1024L * 1024L * 1024L
                    unit.startsWith("M") -> 1024L * 1024L
                    unit.startsWith("K") -> 1024L
                    else -> 1L
                }
                val parsed = (num * multiplier).toLong()
                if (parsed > estimatedTotalBytes) estimatedTotalBytes = parsed
            }

            val now = System.currentTimeMillis()
            if (isMerging || now - lastEmit >= 350L) {
                lastEmit = now
                val normProgress = if (progress >= 0f) (progress / 100f).coerceIn(0f, 1f) else 0f
                val downloadedBytes = if (estimatedTotalBytes > 0L) {
                    (estimatedTotalBytes * normProgress).toLong()
                } else 0L
                val status = if (isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING

                serviceScope.launch {
                    app.downloadRepository.updateProgress(
                        id = item.id,
                        status = status,
                        progress = normProgress,
                        downloadedBytes = downloadedBytes,
                        totalBytes = estimatedTotalBytes,
                        speedText = if (isMerging) "" else lastSpeed,
                        etaSeconds = if (isMerging) -1L else etaInSeconds
                    )
                    notificationHelper.notifyItemProgress(
                        item.copy(
                            status = status,
                            progress = normProgress,
                            downloadedBytes = downloadedBytes,
                            totalBytes = estimatedTotalBytes,
                            speedText = if (isMerging) "" else lastSpeed,
                            etaSeconds = if (isMerging) -1L else etaInSeconds
                        )
                    )
                }
            }
        }

        if (canceledIds.contains(item.id) || pausedIds.contains(item.id)) return

        if (response.exitCode != 0) {
            val combined = buildString {
                if (response.err.isNotBlank()) append(response.err.trim())
                if (response.out.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(response.out.trim().takeLast(600))
                }
            }
            throw IllegalStateException(
                combined.ifBlank { "yt-dlp exited with code ${response.exitCode}" }
            )
        }

        val resolvedFile = findDownloadedFile(outputDir, item.formatExtension, startTimeMs)
        if (resolvedFile != null) {
            completeItem(item, resolvedFile, smartFolders)
        } else {
            throw IllegalStateException("Download completed but output file could not be located.")
        }
    }

    private suspend fun completeItem(item: DownloadItem, file: File, smartFolders: Boolean) {
        val saved = FileActions.publishToMediaStore(
            context = applicationContext,
            stagedFile = file,
            mediaKind = item.mediaKind,
            useSmartFolders = smartFolders
        )
        FileActions.cleanupStagingDirectory(applicationContext, item.id)
        app.downloadRepository.markCompleted(item.id, saved.uriOrPath, saved.sizeBytes)
        notificationHelper.notifyCompleted(
            item.copy(
                status = DownloadStatus.COMPLETED,
                progress = 1f,
                filePath = saved.uriOrPath,
                totalBytes = saved.sizeBytes,
                downloadedBytes = saved.sizeBytes
            ),
            folderLabel = saved.folderLabel
        )
    }

    private fun findDownloadedFile(dir: File, expectedExt: String, sinceMs: Long): File? {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
            .orEmpty()
        return files
            .filter { it.lastModified() >= sinceMs }
            .sortedWith(
                compareByDescending<File> { it.extension.equals(expectedExt, ignoreCase = true) }
                    .thenByDescending { it.lastModified() }
            )
            .firstOrNull()
    }

    private fun pauseDownload(id: Long) {
        pausedIds.add(id)
        processIds[id]?.let { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
        activeJobs[id]?.cancel()
        serviceScope.launch {
            app.downloadRepository.updateStatus(id, DownloadStatus.PAUSED)
            app.downloadRepository.getById(id)?.let {
                notificationHelper.notifyItemProgress(it.copy(status = DownloadStatus.PAUSED))
            }
        }
    }

    private fun resumeDownload(id: Long) {
        pausedIds.remove(id)
        canceledIds.remove(id)
        launchDownload(id)
    }

    private fun cancelDownload(id: Long) {
        canceledIds.add(id)
        processIds[id]?.let { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
        activeJobs[id]?.cancel()
        notificationHelper.cancelNotification(id)
        serviceScope.launch {
            FileActions.cleanupStagingDirectory(applicationContext, id)
            app.downloadRepository.updateStatus(id, DownloadStatus.CANCELED)
        }
    }

    private fun maybeStopService() {
        if (activeJobs.isEmpty()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        processIds.values.forEach { pid ->
            runCatching { YoutubeDL.getInstance().destroyProcessById(pid) }
        }
        serviceScope.cancel()
    }

    companion object {
        private const val TAG = "DownloadService"

        const val ACTION_ENQUEUE = "com.linkdrop.app.action.ENQUEUE"
        const val ACTION_PAUSE = "com.linkdrop.app.action.PAUSE"
        const val ACTION_RESUME = "com.linkdrop.app.action.RESUME"
        const val ACTION_CANCEL = "com.linkdrop.app.action.CANCEL"
        const val ACTION_RETRY = "com.linkdrop.app.action.RETRY"

        const val EXTRA_DOWNLOAD_ID = "extra_download_id"

        fun enqueue(context: Context, downloadId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_ENQUEUE
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            context.startForegroundService(intent)
        }

        fun enqueueAll(context: Context, downloadIds: List<Long>) {
            downloadIds.forEach { id -> enqueue(context, id) }
        }

        fun pause(context: Context, downloadId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_PAUSE
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            context.startService(intent)
        }

        fun resume(context: Context, downloadId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_RESUME
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            context.startForegroundService(intent)
        }

        fun cancel(context: Context, downloadId: Long) {
            val intent = Intent(context, DownloadService::class.java).apply {
                action = ACTION_CANCEL
                putExtra(EXTRA_DOWNLOAD_ID, downloadId)
            }
            context.startService(intent)
        }
    }
}
