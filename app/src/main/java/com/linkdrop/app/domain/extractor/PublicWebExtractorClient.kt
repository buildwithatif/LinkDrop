package com.linkdrop.app.domain.extractor

import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder

class PublicWebExtractorClient(
    private val client: OkHttpClient = OkHttpNewPipeDownloader.defaultClient()
) {
    private val metaRegex = Regex(
        """<meta[^>]+(?:property|name)=["']([^"']+)["'][^>]+content=["']([^"']+)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val metaReverseRegex = Regex(
        """<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']([^"']+)["'][^>]*>""",
        RegexOption.IGNORE_CASE
    )
    private val directMediaRegex = Regex(
        """https?://[^\s"'<>\\]+?\.(?:mp4|m3u8)(?:\?[^\s"'<>\\]*)?""",
        RegexOption.IGNORE_CASE
    )

    fun extract(url: String, platform: SourcePlatform): MediaMetadata? {
        // Direct file link short-circuit
        val cleanPath = url.substringBefore('?').lowercase()
        if (cleanPath.endsWith(".mp4") || cleanPath.endsWith(".webm") ||
            cleanPath.endsWith(".mp3") || cleanPath.endsWith(".m4a") ||
            cleanPath.endsWith(".m3u8")
        ) {
            val isAudio = cleanPath.endsWith(".mp3") || cleanPath.endsWith(".m4a")
            val ext = cleanPath.substringAfterLast('.')
            val guessName = url.substringBefore('?').substringAfterLast('/')
                .let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
                .substringBeforeLast('.')
                .ifBlank { "Direct Media" }
            return MediaMetadata(
                originalUrl = url,
                cleanedUrl = url,
                title = guessName,
                platform = SourcePlatform.DIRECT,
                extractionTier = ExtractionTier.PUBLIC_EMBED,
                formats = listOf(
                    MediaFormatOption(
                        id = "direct_$ext",
                        label = if (isAudio) ext.uppercase() else "Direct ${ext.uppercase()}",
                        subLabel = ext.uppercase(),
                        kind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                        extension = ext,
                        directUrl = if (ext == "m3u8") null else url,
                        ytDlpFormatSelector = if (ext == "m3u8") "best" else null,
                        isBestDefault = true
                    )
                )
            )
        }

        val req = Request.Builder()
            .url(url)
            .header("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .get()
            .build()

        val html = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.take(500_000)
            }
        }.getOrNull() ?: return null

        val metas = mutableMapOf<String, String>()
        metaRegex.findAll(html).forEach { m ->
            metas[m.groupValues[1].lowercase()] = unescapeHtml(m.groupValues[2])
        }
        metaReverseRegex.findAll(html).forEach { m ->
            metas.putIfAbsent(m.groupValues[2].lowercase(), unescapeHtml(m.groupValues[1]))
        }

        val title = metas["og:title"] ?: metas["twitter:title"] ?: "${platform.displayName} video"
        val thumb = metas["og:image"] ?: metas["twitter:image"]

        val videoUrl = metas["og:video:secure_url"]
            ?: metas["og:video:url"]
            ?: metas["og:video"]
            ?: metas["twitter:player:stream"]
            ?: directMediaRegex.find(html)?.value?.replace("\\u0026", "&")?.replace("\\/", "/")

        if (videoUrl.isNullOrBlank() || !videoUrl.startsWith("http")) {
            return null
        }

        val isHls = videoUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true)
        return MediaMetadata(
            originalUrl = url,
            cleanedUrl = url,
            title = title,
            thumbnailUrl = thumb,
            platform = platform,
            extractionTier = ExtractionTier.PUBLIC_EMBED,
            formats = listOf(
                MediaFormatOption(
                    id = "og_video",
                    label = if (isHls) "Best Stream (HLS)" else "Best MP4",
                    subLabel = "MP4",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    directUrl = if (isHls) null else videoUrl,
                    ytDlpFormatSelector = if (isHls) "best" else null,
                    isBestDefault = true
                ),
                MediaFormatOption(
                    id = "og_audio",
                    label = "MP3 (320k)",
                    subLabel = "Audio",
                    kind = MediaKind.AUDIO,
                    extension = "mp3",
                    directUrl = null,
                    ytDlpFormatSelector = "bestaudio/best"
                )
            )
        )
    }

    private fun unescapeHtml(input: String): String = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
}
