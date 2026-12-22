package com.linkdrop.app.domain.extractor

import android.content.Context
import com.linkdrop.app.data.preferences.SettingsDataStore
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import com.linkdrop.app.util.UrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaExtractorRouter(
    private val context: Context,
    private val settingsDataStore: SettingsDataStore,
    private val newPipeClient: NewPipeExtractorClient = NewPipeExtractorClient(),
    private val ytDlpClient: YtDlpExtractorClient = YtDlpExtractorClient(),
    private val cobaltClient: CobaltFallbackClient = CobaltFallbackClient(),
    private val publicWebClient: PublicWebExtractorClient = PublicWebExtractorClient(),
    private val webViewSniffer: WebViewStreamSniffer = WebViewStreamSniffer(context)
) {

    suspend fun resolve(rawSharedText: String): Result<MediaMetadata> = withContext(Dispatchers.IO) {
        val cleanedUrl = UrlParser.extractFirstUrl(rawSharedText)
            ?: return@withContext Result.failure(IllegalArgumentException("No valid http/https URL found in text."))

        val platform = SourcePlatform.fromUrl(cleanedUrl)
        val prefs = settingsDataStore.current()

        // Direct media URL shortcut
        if (platform == SourcePlatform.DIRECT) {
            publicWebClient.extract(cleanedUrl, platform)?.let {
                return@withContext Result.success(it)
            }
        }

        // Tier 1: Fast-Path (YouTube / SoundCloud) via NewPipeExtractor (<1s)
        if (newPipeClient.canHandle(platform)) {
            val fastResult = runCatching {
                newPipeClient.extract(cleanedUrl, platform)
            }.getOrNull()
            if (fastResult != null && fastResult.formats.isNotEmpty()) {
                return@withContext Result.success(fastResult)
            }
        }

        // Tier 2: Universal Path via yt-dlp
        val ytDlpError: Throwable? = runCatching {
            ytDlpClient.extract(
                url = cleanedUrl,
                platform = platform,
                includePlaylists = prefs.includePlaylists
            )
        }.onSuccess { metadata ->
            if (metadata.formats.isNotEmpty()) {
                return@withContext Result.success(metadata)
            }
        }.exceptionOrNull()

        // Tier 3a: Optional user-configured Cobalt API fallback
        if (prefs.cobaltApiUrl.isNotBlank()) {
            val cobaltResult = runCatching {
                cobaltClient.extract(
                    targetUrl = cleanedUrl,
                    platform = platform,
                    apiBaseUrl = prefs.cobaltApiUrl,
                    apiKey = prefs.cobaltApiKey,
                    preferredQuality = prefs.defaultVideoQuality.cobaltQuality
                )
            }.getOrNull()
            if (cobaltResult != null) {
                return@withContext Result.success(cobaltResult)
            }
        }

        // Tier 3b: Lightweight OkHttp Open Graph / embed extractor
        val ogResult = runCatching {
            publicWebClient.extract(cleanedUrl, platform)
        }.getOrNull()
        if (ogResult != null) {
            return@withContext Result.success(ogResult)
        }

        // Tier 3c: Short-lived invisible WebView network-request interceptor (6s timeout)
        val sniffResult = runCatching {
            webViewSniffer.sniff(cleanedUrl, platform)
        }.getOrNull()
        if (sniffResult != null) {
            return@withContext Result.success(sniffResult)
        }

        Result.failure(
            ytDlpError ?: IllegalStateException("Could not find a public downloadable stream for this link.")
        )
    }
}
