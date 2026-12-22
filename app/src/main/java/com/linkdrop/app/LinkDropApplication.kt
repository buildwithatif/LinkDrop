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
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

class LinkDropApplication : Application(), SingletonImageLoader.Factory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttpClient by lazy { OkHttpNewPipeDownloader.defaultClient() }
    val database by lazy { LinkDropDatabase.getInstance(this) }
    val settingsDataStore by lazy { SettingsDataStore(this) }
    val downloadRepository by lazy { DownloadRepository(database.downloadDao()) }
    val extractorRouter by lazy { MediaExtractorRouter(this, settingsDataStore) }

    @Volatile
    var isYoutubeDlReady: Boolean = false
        private set

    @Volatile
    var engineInitError: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        initNewPipeSafely()
        appScope.launch(Dispatchers.IO) {
            initNativeEnginesSafely()
        }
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
        runCatching {
            YoutubeDL.getInstance().init(this)
            isYoutubeDlReady = true
            val version = runCatching { YoutubeDL.getInstance().version(this) }.getOrNull()
            if (!version.isNullOrBlank()) {
                val prefs = settingsDataStore.current()
                if (prefs.ytDlpVersion == "Bundled") {
                    settingsDataStore.setYtDlpVersionInfo(version, prefs.ytDlpLastUpdated)
                }
            }
        }.onFailure { err ->
            Log.e(TAG, "YoutubeDL init failed", err)
            errors += "yt-dlp: ${err.localizedMessage}"
        }

        runCatching {
            FFmpeg.getInstance().init(this)
        }.onFailure { err ->
            Log.e(TAG, "FFmpeg init failed", err)
            errors += "FFmpeg: ${err.localizedMessage}"
        }

        runCatching {
            Aria2c.getInstance().init(this)
        }.onFailure { err ->
            Log.e(TAG, "Aria2c init failed", err)
            errors += "aria2c: ${err.localizedMessage}"
        }

        if (errors.isNotEmpty()) {
            engineInitError = errors.joinToString("; ")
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
