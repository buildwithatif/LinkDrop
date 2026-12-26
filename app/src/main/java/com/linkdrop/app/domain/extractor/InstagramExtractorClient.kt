package com.linkdrop.app.domain.extractor

import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.math.BigInteger

/**
 * Zero-login native Kotlin/OkHttp implementation of yt-dlp's 2026 logged-out Instagram flow
 * (`PolarisLoggedOutDesktopWWWPostRootContentQuery` + `doc_id=27130156389949648` + `data-sjs`).
 *
 * Why this is needed on Android: yt-dlp skips this exact GraphQL query when `curl_cffi`
 * impersonation is unavailable (`if self._can_impersonate else None`), which is always false
 * inside `youtubedl-android`. Running it natively via OkHttp (BoringSSL TLS) restores public
 * Reel downloads with zero login, zero user accounts, and zero persisted cookies.
 */
class InstagramExtractorClient(
    private val client: OkHttpClient = OkHttpNewPipeDownloader.defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val shortcodeRegex = Regex(
        """instagram\.com/(?:[^/]+/)?(?:reel|reels|p|tv)/([A-Za-z0-9_-]+)""",
        RegexOption.IGNORE_CASE
    )
    private val eqmcRegex = Regex(
        """<script\b[^>]*\bid=["']__eqmc["'][^>]*>(\{.*?\})</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val lsdRegex = Regex("""\["LSD",\[\],\{"token":"([^"]+)"""")
    private val sjsRegex = Regex(
        """<script\b[^>]*\bdata-sjs\b[^>]*>(\{.+?\})</script>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    fun extract(url: String): MediaMetadata? {
        val shortcode = shortcodeRegex.find(url)?.groupValues?.getOrNull(1) ?: return null
        val mediaId = shortcodeToMediaId(shortcode) ?: return null
        val canonicalUrl = "https://www.instagram.com/reel/$shortcode/"

        // Ephemeral in-memory cookie map scoped strictly to this single request (zero login, never persisted)
        val ephemeralCookies = mutableMapOf<String, String>()

        // 1. Fetch anonymous homepage to obtain public LSD token (same as yt-dlp _real_initialize)
        val homeHtml = getText(
            url = "https://www.instagram.com/",
            headers = mapOf(
                "User-Agent" to DESKTOP_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9"
            ),
            cookies = ephemeralCookies
        )
        val lsdToken = homeHtml?.let(::extractLsdToken)

        // 2. Call public ruling check to receive anonymous csrftoken cookie (same as yt-dlp _real_extract)
        val rulingUrl = "https://www.instagram.com/api/v1/web/get_ruling_for_content/?content_type=MEDIA&target_id=$mediaId"
        val rulingBody = getText(
            url = rulingUrl,
            headers = apiHeaders(referer = canonicalUrl),
            cookies = ephemeralCookies
        )
        val csrfToken = ephemeralCookies["csrftoken"]
        if (rulingBody == null && csrfToken.isNullOrBlank()) {
            // Continue — data-sjs HTML fallback below may still succeed without CSRF
        }

        // 3. Call yt-dlp's exact logged-out Relay persisted query
        if (!lsdToken.isNullOrBlank()) {
            val variables = """{"media_id":"$mediaId"}"""
            val formBody = FormBody.Builder()
                .add("lsd", lsdToken)
                .add("fb_api_caller_class", "RelayModern")
                .add("fb_api_req_friendly_name", FRIENDLY_NAME)
                .add("server_timestamps", "true")
                .add("variables", variables)
                .add("doc_id", DOC_ID)
                .build()

            val headers = apiHeaders(referer = canonicalUrl).toMutableMap().apply {
                put("X-FB-Friendly-Name", FRIENDLY_NAME)
                put("X-FB-LSD", lsdToken)
                put("X-Requested-With", "XMLHttpRequest")
                if (!csrfToken.isNullOrBlank()) put("X-CSRFToken", csrfToken)
            }

            val gqlResp = postForm(
                url = "https://www.instagram.com/api/graphql",
                formBody = formBody,
                headers = headers,
                cookies = ephemeralCookies
            )
            if (!gqlResp.isNullOrBlank()) {
                parseGraphQlMedia(gqlResp, url, canonicalUrl, shortcode)?.let { return it }
            }
        }

        // 4. Fallback: parse <script data-sjs> embedded RelayPrefetchedStreamCache directly from webpage HTML
        val pageHtml = getText(
            url = canonicalUrl,
            headers = mapOf(
                "User-Agent" to DESKTOP_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9",
                "Sec-Fetch-Dest" to "document",
                "Sec-Fetch-Mode" to "navigate",
                "Sec-Fetch-Site" to "none"
            ),
            cookies = ephemeralCookies
        )
        if (!pageHtml.isNullOrBlank()) {
            parseSjsPage(pageHtml, url, canonicalUrl, shortcode)?.let { return it }
        }

        return null
    }

    internal fun extractLsdToken(html: String): String? {
        eqmcRegex.find(html)?.groupValues?.getOrNull(1)?.let { eqmcRaw ->
            runCatching {
                json.parseToJsonElement(eqmcRaw).jsonObject["l"]?.jsonPrimitive?.content
            }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return lsdRegex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    internal fun parseGraphQlMedia(
        rawJson: String,
        originalUrl: String,
        canonicalUrl: String,
        shortcode: String
    ): MediaMetadata? {
        return runCatching {
            val root = json.parseToJsonElement(rawJson).jsonObject
            val mediaNode = root["data"]?.jsonObject
                ?.get("xig_polaris_media")?.jsonObject
                ?: return null
            val product = mediaNode["if_not_gated_logged_out"]?.jsonObject
                ?: mediaNode
            buildMetadataFromProduct(product, originalUrl, canonicalUrl, shortcode)
        }.getOrNull()
    }

    internal fun parseSjsPage(
        html: String,
        originalUrl: String,
        canonicalUrl: String,
        shortcode: String
    ): MediaMetadata? {
        for (match in sjsRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1) ?: continue
            if (!raw.contains("xig_polaris_media") && !raw.contains("video_versions")) continue
            val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: continue
            val product = findPolarisProduct(parsed) ?: continue
            buildMetadataFromProduct(product, originalUrl, canonicalUrl, shortcode)?.let { return it }
        }
        return null
    }

    private fun findPolarisProduct(element: JsonElement): JsonObject? {
        when (element) {
            is JsonObject -> {
                element["xig_polaris_media"]?.let { el ->
                    if (el is JsonObject) {
                        val gated = el["if_not_gated_logged_out"]
                        if (gated is JsonObject) return gated
                        return el
                    }
                }
                if (element["video_versions"] is JsonArray) return element
                for ((_, v) in element) {
                    findPolarisProduct(v)?.let { return it }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    findPolarisProduct(item)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    private fun buildMetadataFromProduct(
        product: JsonObject,
        originalUrl: String,
        canonicalUrl: String,
        shortcode: String
    ): MediaMetadata? {
        val videoVersions = product["video_versions"]?.let { it as? JsonArray }
        val bestVideo = videoVersions
            ?.mapNotNull { it as? JsonObject }
            ?.mapNotNull { obj ->
                val vUrl = obj["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
                    ?: return@mapNotNull null
                val w = obj["width"]?.jsonPrimitive?.intOrNull ?: 0
                val h = obj["height"]?.jsonPrimitive?.intOrNull ?: 0
                Triple(vUrl, w * h, h)
            }
            ?.maxByOrNull { it.second }

        val videoUrl = bestVideo?.first
            ?: product["video_url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
            ?: return null

        val height = bestVideo?.third?.takeIf { it > 0 }
        val qualityLabel = if (height != null) "${height}p MP4" else "Best MP4"

        val thumb = product["image_versions2"]?.jsonObject
            ?.get("candidates")?.let { it as? JsonArray }
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull()
            ?.get("url")?.jsonPrimitive?.content
            ?: product["display_url"]?.jsonPrimitive?.content

        val uploader = product["user"]?.jsonObject?.get("username")?.jsonPrimitive?.content
            ?: product["owner"]?.jsonObject?.get("username")?.jsonPrimitive?.content

        val caption = product["caption"]?.jsonObject?.get("text")?.jsonPrimitive?.content
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.take(80)
            ?.takeIf { it.isNotBlank() }
            ?: uploader?.let { "Video by $it" }
            ?: "Instagram Reel ($shortcode)"

        val duration = product["video_duration"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L

        return MediaMetadata(
            originalUrl = originalUrl,
            cleanedUrl = canonicalUrl,
            title = caption,
            uploader = uploader,
            thumbnailUrl = thumb,
            durationSeconds = duration,
            platform = SourcePlatform.INSTAGRAM,
            extractionTier = ExtractionTier.PUBLIC_EMBED,
            formats = listOf(
                MediaFormatOption(
                    id = "ig_gql_mp4",
                    label = qualityLabel,
                    subLabel = "Direct",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    height = height,
                    directUrl = videoUrl,
                    isBestDefault = true
                ),
                MediaFormatOption(
                    id = "ig_gql_mp3",
                    label = "MP3 320k",
                    subLabel = "FFmpeg",
                    kind = MediaKind.AUDIO,
                    extension = "mp3",
                    ytDlpFormatSelector = "bestaudio/best"
                )
            )
        )
    }

    private fun apiHeaders(referer: String): Map<String, String> = mapOf(
        "User-Agent" to DESKTOP_UA,
        "X-IG-App-ID" to WEB_APP_ID,
        "X-ASBD-ID" to "359341",
        "X-IG-WWW-Claim" to "0",
        "Origin" to "https://www.instagram.com",
        "Referer" to referer,
        "Accept" to "*/*",
        "Accept-Language" to "en-US,en;q=0.9"
    )

    private fun getText(
        url: String,
        headers: Map<String, String>,
        cookies: MutableMap<String, String>
    ): String? = runCatching {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (cookies.isNotEmpty()) {
            reqBuilder.header("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            collectCookies(resp.headers("Set-Cookie"), cookies)
            if (!resp.isSuccessful) return null
            resp.body?.string()?.take(1_500_000)
        }
    }.getOrNull()

    private fun postForm(
        url: String,
        formBody: FormBody,
        headers: Map<String, String>,
        cookies: MutableMap<String, String>
    ): String? = runCatching {
        val reqBuilder = Request.Builder().url(url).post(formBody)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (cookies.isNotEmpty()) {
            reqBuilder.header("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            collectCookies(resp.headers("Set-Cookie"), cookies)
            if (!resp.isSuccessful) return null
            resp.body?.string()?.take(1_000_000)
        }
    }.getOrNull()

    private fun collectCookies(setCookies: List<String>, target: MutableMap<String, String>) {
        for (raw in setCookies) {
            val pair = raw.substringBefore(';').trim()
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val name = pair.substring(0, eqIdx).trim()
                val value = pair.substring(eqIdx + 1).trim()
                if (value.isNotEmpty() && name != "sessionid" && name != "ds_user_id") {
                    target[name] = value
                }
            }
        }
    }

    companion object {
        private const val ENCODING_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private const val WEB_APP_ID = "936619743392459"
        private const val FRIENDLY_NAME = "PolarisLoggedOutDesktopWWWPostRootContentQuery"
        private const val DOC_ID = "27130156389949648"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        fun shortcodeToMediaId(rawShortcode: String): String? {
            val code = if (rawShortcode.length > 28) rawShortcode.dropLast(28) else rawShortcode
            if (code.isBlank()) return null
            var id = BigInteger.ZERO
            val base = BigInteger.valueOf(64L)
            for (ch in code) {
                val idx = ENCODING_CHARS.indexOf(ch)
                if (idx < 0) return null
                id = id.multiply(base).add(BigInteger.valueOf(idx.toLong()))
            }
            return id.toString()
        }
    }
}
