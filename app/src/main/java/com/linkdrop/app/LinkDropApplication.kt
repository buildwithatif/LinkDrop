package com.linkdrop.app

import android.app.Application
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.linkdrop.app.data.local.LinkDropDatabase
import com.linkdrop.app.data.preferences.SettingsDataStore
import com.linkdrop.app.data.repository.DownloadRepository
import com.linkdrop.app.domain.extractor.MediaExtractorRouter
import com.linkdrop.app.domain.extractor.OkHttpNewPipeDownloader
import com.linkdrop.app.util.AppReleaseInfo
import com.linkdrop.app.util.AppUpdateChecker
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

sealed interface EngineUpdateState {
    data object Idle : EngineUpdateState
    data object Checking : EngineUpdateState
    data class Updated(val version: String, val message: String) : EngineUpdateState
    data class Error(val message: String) : EngineUpdateState
}

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data object UpToDate : AppUpdateState
    data class Available(val info: AppReleaseInfo) : AppUpdateState
    data class Downloading(
        val info: AppReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : AppUpdateState
    data class ReadyToInstall(val info: AppReleaseInfo, val apkFile: java.io.File) : AppUpdateState
    data class Error(val message: String, val info: AppReleaseInfo? = null) : AppUpdateState
}

class LinkDropApplication : Application(), SingletonImageLoader.Factory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttpClient by lazy { OkHttpNewPipeDownloader.defaultClient() }
    val database by lazy { LinkDropDatabase.getInstance(this) }
    val settingsDataStore by lazy { SettingsDataStore(this) }
    val downloadRepository by lazy { DownloadRepository(database.downloadDao()) }
    val extractorRouter by lazy { MediaExtractorRouter(this, settingsDataStore) }
    val updateChecker by lazy { AppUpdateChecker(okHttpClient) }

    private val initDeferred = CompletableDeferred<Boolean>()
    private val updateMutex = Mutex()
    private var appUpdateDownloadJob: kotlinx.coroutines.Job? = null

    private val _engineUpdateState = MutableStateFlow<EngineUpdateState>(EngineUpdateState.Idle)
    val engineUpdateState: StateFlow<EngineUpdateState> = _engineUpdateState.asStateFlow()

    private val _availableAppUpdate = MutableStateFlow<AppReleaseInfo?>(null)
    val availableAppUpdate: StateFlow<AppReleaseInfo?> = _availableAppUpdate.asStateFlow()

    private val _appUpdateState = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val appUpdateState: StateFlow<AppUpdateState> = _appUpdateState.asStateFlow()

    @Volatile
    var isYoutubeDlReady: Boolean = false
        private set

    @Volatile
    var isAria2cReady: Boolean = false
        private set

    @Volatile
    var isFfmpegReady: Boolean = false
        private set

    @Volatile
    var engineInitError: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        initNewPipeSafely()
        appScope.launch(Dispatchers.IO) {
            runCatching { downloadRepository.resetStuckActiveToPaused() }
            runCatching { com.linkdrop.app.util.FileActions.cleanupAllOrphanedStaging(this@LinkDropApplication) }
            runCatching { com.linkdrop.app.util.AppUpdateInstaller.cleanupOldUpdateApks(this@LinkDropApplication) }
        }
        appScope.launch(Dispatchers.IO) {
            initNativeEnginesSafely()
        }
        appScope.launch(Dispatchers.IO) {
            if (settingsDataStore.current().checkAppUpdates) {
                checkForAppUpdate()
            }
        }
    }

    suspend fun checkForAppUpdate(): com.linkdrop.app.util.UpdateCheckResult {
        _appUpdateState.value = AppUpdateState.Checking
        val result = updateChecker.checkLatestReleaseDetailed()
        when (result) {
            is com.linkdrop.app.util.UpdateCheckResult.Available -> {
                _availableAppUpdate.value = result.info
                _appUpdateState.value = AppUpdateState.Available(result.info)
            }
            com.linkdrop.app.util.UpdateCheckResult.UpToDate -> {
                _availableAppUpdate.value = null
                _appUpdateState.value = AppUpdateState.UpToDate
            }
            is com.linkdrop.app.util.UpdateCheckResult.Error -> {
                _appUpdateState.value = AppUpdateState.Error(result.message, _availableAppUpdate.value)
            }
        }
        return result
    }

    fun startAppUpdateDownload(info: AppReleaseInfo) {
        val url = info.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _appUpdateState.value = AppUpdateState.Error("No APK attached to ${info.tagName}.", info)
            return
        }
        appUpdateDownloadJob?.cancel()
        val destFile = com.linkdrop.app.util.AppUpdateInstaller.getUpdateApkFile(this, info.tagName)
        _appUpdateState.value = AppUpdateState.Downloading(info, 0f, 0L, info.apkSizeBytes)
        appUpdateDownloadJob = appScope.launch(Dispatchers.IO) {
            val result = updateChecker.downloadApk(
                url = url,
                destFile = destFile,
                expectedSizeBytes = info.apkSizeBytes
            ) { downloaded, total, progress ->
                _appUpdateState.value = AppUpdateState.Downloading(info, progress, downloaded, total)
            }
            result.onSuccess { file ->
                _appUpdateState.value = AppUpdateState.ReadyToInstall(info, file)
                withContext(Dispatchers.Main) {
                    com.linkdrop.app.util.AppUpdateInstaller.launchInstaller(this@LinkDropApplication, file)
                }
            }.onFailure { err ->
                if (err is kotlinx.coroutines.CancellationException) return@onFailure
                _appUpdateState.value = AppUpdateState.Error(
                    err.localizedMessage ?: "Failed to download update.",
                    info
                )
            }
        }
    }

    fun cancelAppUpdateDownload() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        val info = _availableAppUpdate.value
        _appUpdateState.value = if (info != null) AppUpdateState.Available(info) else AppUpdateState.Idle
    }

    suspend fun awaitYoutubeDlReady(timeoutMs: Long = 15_000L): Boolean {
        if (isYoutubeDlReady) return true
        return withTimeoutOrNull(timeoutMs) { initDeferred.await() } ?: false
    }

    private fun initNewPipeSafely() {
        runCatching {
            val loc = Localization.fromLocale(Locale.getDefault())
            NewPipe.init(OkHttpNewPipeDownloader(okHttpClient), loc)
        }.onFailure { err ->
            Log.e(TAG, "NewPipe init failed", err)
        }
    }

    private suspend fun initNativeEnginesSafely() {
        val errors = mutableListOf<String>()
        var ytdlpOk = false

        runCatching {
            YoutubeDL.getInstance().init(this)
            ytdlpOk = true
            isYoutubeDlReady = true
            val version = runCatching { YoutubeDL.getInstance().version(this) }.getOrNull()
            if (!version.isNullOrBlank()) {
                val prefs = settingsDataStore.current()
                settingsDataStore.setYtDlpVersionInfo(version, prefs.ytDlpLastUpdated)
            }
        }.onFailure { err ->
            Log.e(TAG, "YoutubeDL init failed", err)
            errors += "yt-dlp: ${err.localizedMessage}"
        }

        runCatching {
            FFmpeg.getInstance().init(this)
            isFfmpegReady = true
        }.onFailure { err ->
            Log.e(TAG, "FFmpeg init failed", err)
            errors += "FFmpeg: ${err.localizedMessage}"
        }

        runCatching {
            Aria2c.getInstance().init(this)
            isAria2cReady = true
        }.onFailure { err ->
            Log.e(TAG, "Aria2c init failed", err)
            errors += "aria2c: ${err.localizedMessage}"
        }

        if (errors.isNotEmpty()) {
            engineInitError = errors.joinToString("; ")
        }
        initDeferred.complete(ytdlpOk)

        if (ytdlpOk) {
            runCatching { autoUpdateYtDlpIfStale() }
        }
    }

    private suspend fun autoUpdateYtDlpIfStale() {
        val prefs = settingsDataStore.current()
        if (!prefs.autoUpdateYtDlp) return
        val now = System.currentTimeMillis()
        val ageMs = now - prefs.ytDlpLastUpdated
        val looksOldBundled = prefs.ytDlpVersion.startsWith("2025.") ||
            prefs.ytDlpVersion.startsWith("2024.") ||
            prefs.ytDlpVersion == "Bundled"
        val staleThresholdMs = 24L * 60L * 60L * 1000L
        if (looksOldBundled || ageMs > staleThresholdMs) {
            updateYoutubeDlNow(silent = true)
        }
    }

    suspend fun updateYoutubeDlNow(silent: Boolean = false): Result<String> = updateMutex.withLock {
        val ready = awaitYoutubeDlReady()
        if (!ready) {
            val msg = engineInitError ?: "yt-dlp engine failed to initialize"
            if (!silent) _engineUpdateState.value = EngineUpdateState.Error(msg)
            return@withLock Result.failure(IllegalStateException(msg))
        }

        if (!silent) _engineUpdateState.value = EngineUpdateState.Checking
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    this@LinkDropApplication,
                    YoutubeDL.UpdateChannel.NIGHTLY
                )
                val version = runCatching {
                    YoutubeDL.getInstance().version(this@LinkDropApplication)
                }.getOrNull().orEmpty()
                status to version
            }
        }

        return@withLock result.mapCatching { (status, version) ->
            val displayVersion = version.ifBlank { "NIGHTLY" }
            settingsDataStore.setYtDlpVersionInfo(displayVersion, System.currentTimeMillis())
            val msg = when (status) {
                YoutubeDL.UpdateStatus.DONE -> "Updated yt-dlp to $displayVersion"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Up to date ($displayVersion)"
                else -> "Engine ready ($displayVersion)"
            }
            _engineUpdateState.value = EngineUpdateState.Updated(displayVersion, msg)
            msg
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Failed to update yt-dlp"
            if (!silent) _engineUpdateState.value = EngineUpdateState.Error(msg)
            Log.e(TAG, "yt-dlp update failed", err)
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient }))
            }
            .build()
    }

    companion object {
        private const val TAG = "LinkDropApp"
    }
}
