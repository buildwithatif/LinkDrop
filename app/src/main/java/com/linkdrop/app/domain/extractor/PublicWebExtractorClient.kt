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
    private val igShortcodeRegex = Regex(
        """instagram\.com/(?:[^/]+/)?(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val igVideoUrlJsonRegex = Regex(
        """"video_url"\s*:\s*"((?:\\.|[^"\\])+)"""",
        RegexOption.IGNORE_CASE
    )
    private val igDisplayUrlJsonRegex = Regex(
        """"display_url"\s*:\s*"((?:\\.|[^"\\])+)"""",
        RegexOption.IGNORE_CASE
    )
    private val igCaptionJsonRegex = Regex(
        """"accessibility_caption"\s*:\s*"((?:\\.|[^"\\])+)"""",
        RegexOption.IGNORE_CASE
    )

    fun resolveRedirects(url: String): String {
        val lower = url.lowercase()
        val needsResolve = lower.contains("/share/") ||
            lower.contains("vm.tiktok.com") ||
            lower.contains("t.co/") ||
            lower.contains("redd.it/") ||
            lower.contains("instagr.am/") ||
            lower.contains("fb.watch/")
        if (!needsResolve) return url

        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", OkHttpNewPipeDownloader.MOBILE_USER_AGENT)
                .head()
                .build()
            client.newCall(req).execute().use { resp ->
                resp.request.url.toString().ifBlank { url }
            }
        }.getOrDefault(url)
    }

    private val igVideoTagSrcRegex = Regex(
        """<video[^>]+src=["'](https?://[^"']+)["']""",
        RegexOption.IGNORE_CASE
    )
    private val igVideoVersionsRegex = Regex(
        """"video_versions"\s*:\s*\[\s*\{[^}]*"url"\s*:\s*"((?:\\.|[^"\\])+)"""",
        RegexOption.IGNORE_CASE
    )

    fun extractInstagramEmbed(url: String): MediaMetadata? {
        val shortcode = igShortcodeRegex.find(url)?.groupValues?.getOrNull(1) ?: return null
        val candidates = listOf(
            "https://www.instagram.com/reel/$shortcode/embed/captioned/",
            "https://www.instagram.com/p/$shortcode/embed/captioned/",
            "https://www.instagram.com/reel/$shortcode/embed/"
        )

        for (embedUrl in candidates) {
            val html = fetchInstagramEmbedHtml(embedUrl) ?: continue
            val normalizedHtml = html
                .replace("\\\\\"", "\"")
                .replace("\\\"", "\"")
                .replace("\\\\/", "/")

            val rawVideo = igVideoUrlJsonRegex.find(normalizedHtml)?.groupValues?.getOrNull(1)
                ?: igVideoVersionsRegex.find(normalizedHtml)?.groupValues?.getOrNull(1)
                ?: igVideoTagSrcRegex.find(normalizedHtml)?.groupValues?.getOrNull(1)
                ?: directMediaRegex.find(normalizedHtml)?.value
                ?: continue
            val videoUrl = unescapeJsonUrl(rawVideo)
            if (!videoUrl.startsWith("http")) continue

            val thumb = igDisplayUrlJsonRegex.find(normalizedHtml)?.groupValues?.getOrNull(1)
                ?.let { unescapeJsonUrl(it) }
                ?: run {
                    val metas = parseMetas(html)
                    metas["og:image"] ?: metas["twitter:image"]
                }

            val caption = igCaptionJsonRegex.find(normalizedHtml)?.groupValues?.getOrNull(1)
                ?.let { unescapeJsonUrl(it) }
                ?.take(80)
                ?: "Instagram Reel ($shortcode)"

            return buildInstagramMetadata(url, shortcode, caption, thumb, videoUrl)
        }

        // Anonymous public GraphQL query fallback (no login, no cookies)
        extractInstagramPublicGraphQl(url, shortcode)?.let { return it }

        return null
    }

    private fun extractInstagramPublicGraphQl(url: String, shortcode: String): MediaMetadata? {
        val variables = """{"shortcode":"$shortcode","fetch_comment_count":0}"""
        val encoded = java.net.URLEncoder.encode(variables, "UTF-8")
        val gqlUrl = "https://www.instagram.com/graphql/query/?query_hash=b3055c01b4b222b8a47dc12b090e4e64&variables=$encoded"
        val req = Request.Builder()
            .url(gqlUrl)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "*/*")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("X-IG-App-ID", "936619743392459")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Referer", "https://www.instagram.com/reel/$shortcode/")
            .get()
            .build()

        val body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.take(500_000)
            }
        }.getOrNull() ?: return null

        val rawVideo = igVideoUrlJsonRegex.find(body)?.groupValues?.getOrNull(1)
            ?: igVideoVersionsRegex.find(body)?.groupValues?.getOrNull(1)
            ?: return null
        val videoUrl = unescapeJsonUrl(rawVideo)
        if (!videoUrl.startsWith("http")) return null

        val thumb = igDisplayUrlJsonRegex.find(body)?.groupValues?.getOrNull(1)
            ?.let { unescapeJsonUrl(it) }
        val caption = igCaptionJsonRegex.find(body)?.groupValues?.getOrNull(1)
            ?.let { unescapeJsonUrl(it) }
            ?.take(80)
            ?: "Instagram Reel ($shortcode)"

        return buildInstagramMetadata(url, shortcode, caption, thumb, videoUrl)
    }

    private fun buildInstagramMetadata(
        originalUrl: String,
        shortcode: String,
        title: String,
        thumb: String?,
        videoUrl: String
    ): MediaMetadata = MediaMetadata(
        originalUrl = originalUrl,
        cleanedUrl = "https://www.instagram.com/reel/$shortcode/",
        title = title,
        thumbnailUrl = thumb,
        platform = SourcePlatform.INSTAGRAM,
        extractionTier = ExtractionTier.PUBLIC_EMBED,
        formats = listOf(
            MediaFormatOption(
                id = "ig_embed_mp4",
                label = "Best MP4",
                subLabel = "Embed • Direct",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                directUrl = videoUrl,
                isBestDefault = true
            ),
            MediaFormatOption(
                id = "ig_embed_mp3",
                label = "MP3 320k",
                subLabel = "FFmpeg",
                kind = MediaKind.AUDIO,
                extension = "mp3",
                ytDlpFormatSelector = "bestaudio/best"
            )
        )
    )

    private fun fetchInstagramEmbedHtml(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", DESKTOP_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .header("Referer", "https://www.instagram.com/")
            .header("Sec-Fetch-Dest", "iframe")
            .header("Sec-Fetch-Mode", "navigate")
            .header("Sec-Fetch-Site", "cross-site")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.take(900_000)
            }
        }.getOrNull()
    }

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
                        subLabel = "Direct",
                        kind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                        extension = ext,
                        directUrl = if (ext == "m3u8") null else url,
                        ytDlpFormatSelector = if (ext == "m3u8") "best" else null,
                        isBestDefault = true
                    )
                )
            )
        }

        if (platform == SourcePlatform.INSTAGRAM) {
            extractInstagramEmbed(url)?.let { return it }
        }

        val html = fetchHtml(url, useDesktopUa = false) ?: return null
        val metas = parseMetas(html)

        val title = metas["og:title"] ?: metas["twitter:title"] ?: "${platform.displayName} video"
        val thumb = metas["og:image"] ?: metas["twitter:image"]

        val videoUrl = metas["og:video:secure_url"]
            ?: metas["og:video:url"]
            ?: metas["og:video"]
            ?: metas["twitter:player:stream"]
            ?: directMediaRegex.find(html)?.value?.let { unescapeJsonUrl(it) }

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
                    subLabel = if (isHls) "HLS" else "Direct",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    directUrl = if (isHls) null else videoUrl,
                    ytDlpFormatSelector = if (isHls) "best" else null,
                    isBestDefault = true
                ),
                MediaFormatOption(
                    id = "og_audio",
                    label = "MP3 320k",
                    subLabel = "FFmpeg",
                    kind = MediaKind.AUDIO,
                    extension = "mp3",
                    directUrl = null,
                    ytDlpFormatSelector = "bestaudio/best"
                )
            )
        )
    }

    private fun fetchHtml(url: String, useDesktopUa: Boolean): String? {
        val ua = if (useDesktopUa) DESKTOP_USER_AGENT else OkHttpNewPipeDownloader.MOBILE_USER_AGENT
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", ua)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.take(700_000)
            }
        }.getOrNull()
    }

    private fun parseMetas(html: String): Map<String, String> {
        val metas = mutableMapOf<String, String>()
        metaRegex.findAll(html).forEach { m ->
            metas[m.groupValues[1].lowercase()] = unescapeHtml(m.groupValues[2])
        }
        metaReverseRegex.findAll(html).forEach { m ->
            metas.putIfAbsent(m.groupValues[2].lowercase(), unescapeHtml(m.groupValues[1]))
        }
        return metas
    }

    private fun unescapeJsonUrl(input: String): String = input
        .replace("\\u0026", "&")
        .replace("\\u002F", "/")
        .replace("\\u002f", "/")
        .replace("\\u003D", "=")
        .replace("\\u003d", "=")
        .replace("\\/", "/")
        .replace("&amp;", "&")
        .replace("\\\"", "\"")
        .trim()

    private fun unescapeHtml(input: String): String = input
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&#x27;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    companion object {
        private const val DESKTOP_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    }
}
