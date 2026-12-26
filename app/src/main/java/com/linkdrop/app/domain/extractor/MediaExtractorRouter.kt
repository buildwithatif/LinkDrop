package com.linkdrop.app.domain.extractor

import android.content.Context
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.data.preferences.SettingsDataStore
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import com.linkdrop.app.util.UrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MediaExtractorRouter(
    private val context: Context,
    private val settingsDataStore: SettingsDataStore,
    private val newPipeClient: NewPipeExtractorClient = NewPipeExtractorClient(),
    private val ytDlpClient: YtDlpExtractorClient = YtDlpExtractorClient(context.applicationContext as? LinkDropApplication),
    private val cobaltClient: CobaltFallbackClient = CobaltFallbackClient(),
    private val publicWebClient: PublicWebExtractorClient = PublicWebExtractorClient(),
    private val instagramClient: InstagramExtractorClient = InstagramExtractorClient(),
    private val webViewSniffer: WebViewStreamSniffer = WebViewStreamSniffer(context)
) {

    suspend fun resolve(
        rawSharedText: String,
        onStatus: (String) -> Unit = {}
    ): Result<MediaMetadata> = withContext(Dispatchers.IO) {
        val initialUrl = UrlParser.extractFirstUrl(rawSharedText)
            ?: return@withContext Result.failure(IllegalArgumentException("No valid http/https URL found in text."))

        onStatus("Cleaning link…")
        val resolvedUrl = UrlParser.stripTrackingParams(publicWebClient.resolveRedirects(initialUrl))
        val platform = SourcePlatform.fromUrl(resolvedUrl)
        val prefs = settingsDataStore.current()

        // Direct media URL shortcut
        if (platform == SourcePlatform.DIRECT) {
            onStatus("Direct media detected…")
            publicWebClient.extract(resolvedUrl, platform)?.let {
                return@withContext Result.success(it)
            }
        }

        // Tier 1: Fast-Path (YouTube / SoundCloud) via NewPipeExtractor (<1s)
        if (newPipeClient.canHandle(platform)) {
            if (prefs.includePlaylists && newPipeClient.isLikelyPlaylistUrl(resolvedUrl)) {
                onStatus("Loading playlist…")
                val playlistResult = withTimeoutOrNull(10_000L) {
                    runCatching { newPipeClient.extractPlaylist(resolvedUrl, platform) }.getOrNull()
                }
                if (playlistResult != null && playlistResult.playlistEntries.isNotEmpty()) {
                    return@withContext Result.success(playlistResult)
                }
            }
            onStatus("Fast-path (${platform.displayName})…")
            val fastResult = withTimeoutOrNull(8_000L) {
                runCatching { newPipeClient.extract(resolvedUrl, platform) }.getOrNull()
            }
            if (fastResult != null && fastResult.formats.isNotEmpty()) {
                return@withContext Result.success(fastResult)
            }
        }

        // Instagram fast path: race yt-dlp's native logged-out GraphQL + data-sjs, /embed/captioned/, and optional Cobalt
        val igDiagnostics = java.util.Collections.synchronizedList(mutableListOf<String>())
        if (platform == SourcePlatform.INSTAGRAM) {
            onStatus("Fetching Instagram Reel…")
            val igFast = coroutineScope {
                val gqlJob = async {
                    withTimeoutOrNull(9_000L) {
                        runCatching { instagramClient.extract(resolvedUrl, igDiagnostics) }
                            .onFailure { igDiagnostics.add("ig-exc=${it.javaClass.simpleName}") }
                            .getOrNull()
                    }.also { if (it == null && igDiagnostics.none { d -> d.startsWith("gql=") || d.startsWith("sjs-") }) igDiagnostics.add("ig=timeout") }
                }
                val embedJob = async {
                    withTimeoutOrNull(6_000L) {
                        runCatching { publicWebClient.extractInstagramEmbed(resolvedUrl, igDiagnostics) }
                            .onFailure { igDiagnostics.add("embed-exc=${it.javaClass.simpleName}") }
                            .getOrNull()
                    }
                }
                val cobaltJob = if (prefs.cobaltApiUrl.isNotBlank()) {
                    async {
                        withTimeoutOrNull(7_000L) {
                            runCatching {
                                cobaltClient.extract(
                                    targetUrl = resolvedUrl,
                                    platform = platform,
                                    apiBaseUrl = prefs.cobaltApiUrl,
                                    apiKey = prefs.cobaltApiKey,
                                    preferredQuality = prefs.defaultVideoQuality.cobaltQuality
                                )
                            }.onFailure { igDiagnostics.add("cobalt-exc=${it.javaClass.simpleName}") }.getOrNull()
                        }
                    }
                } else null

                gqlJob.await() ?: embedJob.await() ?: cobaltJob?.await()
            }
            if (igFast != null) {
                return@withContext Result.success(igFast)
            }
        }

        // Tier 2: Universal Path via yt-dlp (18s for Instagram, 12s for other platforms)
        onStatus("Querying yt-dlp…")
        var ytDlpError: Throwable? = null
        val ytDlpTimeoutMs = if (platform == SourcePlatform.INSTAGRAM) 18_000L else 12_000L
        var ytDlpTimedOut = false
        val ytDlpResult = withTimeoutOrNull(ytDlpTimeoutMs) {
            runCatching {
                ytDlpClient.extract(
                    url = resolvedUrl,
                    platform = platform,
                    includePlaylists = prefs.includePlaylists
                )
            }.onFailure { ytDlpError = it }.getOrNull()
        }
        if (ytDlpResult == null && ytDlpError == null) {
            ytDlpTimedOut = true
        }
        if (ytDlpResult != null && ytDlpResult.formats.isNotEmpty()) {
            return@withContext Result.success(ytDlpResult)
        }

        // Tier 3a: Optional user-configured Cobalt API fallback (non-IG or if IG fast path timed out)
        if (prefs.cobaltApiUrl.isNotBlank()) {
            onStatus("Trying Cobalt fallback…")
            val cobaltResult = withTimeoutOrNull(7_000L) {
                runCatching {
                    cobaltClient.extract(
                        targetUrl = resolvedUrl,
                        platform = platform,
                        apiBaseUrl = prefs.cobaltApiUrl,
                        apiKey = prefs.cobaltApiKey,
                        preferredQuality = prefs.defaultVideoQuality.cobaltQuality
                    )
                }.getOrNull()
            }
            if (cobaltResult != null) {
                return@withContext Result.success(cobaltResult)
            }
        }

        // Tier 3b: Lightweight OkHttp Open Graph / embed extractor
        if (platform != SourcePlatform.INSTAGRAM) {
            onStatus("Checking public embed…")
            val ogResult = withTimeoutOrNull(5_000L) {
                runCatching { publicWebClient.extract(resolvedUrl, platform) }.getOrNull()
            }
            if (ogResult != null) {
                return@withContext Result.success(ogResult)
            }
        }

        // Tier 3c: Short-lived invisible WebView network-request interceptor (3.5s, instant login-abort)
        onStatus("Scanning public stream…")
        val sniffResult = runCatching {
            webViewSniffer.sniff(resolvedUrl, platform)
        }.getOrNull()
        if (sniffResult != null) {
            return@withContext Result.success(sniffResult)
        }

        val diagSuffix = if (platform == SourcePlatform.INSTAGRAM && igDiagnostics.isNotEmpty()) {
            "\n[debug] " + igDiagnostics.joinToString(" | ") +
                if (ytDlpTimedOut) " | ytdlp=timeout" else ""
        } else {
            ""
        }

        val primaryMessage = when {
            ytDlpError != null -> ytDlpError!!.message ?: ytDlpError!!.javaClass.simpleName
            ytDlpTimedOut && platform == SourcePlatform.INSTAGRAM ->
                "ERROR: [Instagram] Timed out fetching this Instagram Reel. Tap Retry or try again."
            platform == SourcePlatform.INSTAGRAM ->
                "ERROR: [Instagram] empty media response — login required for this Reel."
            else ->
                "Could not find a public downloadable stream for this link."
        }

        Result.failure(
            if (diagSuffix.isNotEmpty()) {
                IllegalStateException(primaryMessage + diagSuffix, ytDlpError)
            } else {
                ytDlpError ?: IllegalStateException(primaryMessage)
            }
        )
    }
}
