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

    fun extract(url: String, diagnostics: MutableList<String>? = null): MediaMetadata? {
        val shortcode = shortcodeRegex.find(url)?.groupValues?.getOrNull(1) ?: run {
            diagnostics?.add("ig=invalid-shortcode")
            return null
        }
        val mediaId = shortcodeToMediaId(shortcode) ?: run {
            diagnostics?.add("ig=invalid-media-id")
            return null
        }
        val canonicalUrl = "https://www.instagram.com/reel/$shortcode/"
        val postUrl = "https://www.instagram.com/p/$shortcode/"

        // Ephemeral in-memory cookie map scoped strictly to this single request (zero login, never persisted)
        val ephemeralCookies = mutableMapOf<String, String>()

        // 1. Fetch anonymous homepage to obtain public LSD token (same as yt-dlp _real_initialize)
        val homeResp = getText(
            url = "https://www.instagram.com/",
            headers = mapOf(
                "User-Agent" to DESKTOP_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9"
            ),
            cookies = ephemeralCookies
        )
        val lsdToken = homeResp.body?.let(::extractLsdToken)
        diagnostics?.add("home=${homeResp.statusTag},lsd=${if (lsdToken != null) "ok" else "miss"}")

        // 2. Call public ruling check to receive anonymous csrftoken cookie (same as yt-dlp _real_extract)
        val rulingUrl = "https://www.instagram.com/api/v1/web/get_ruling_for_content/?content_type=MEDIA&target_id=$mediaId"
        val rulingResp = getText(
            url = rulingUrl,
            headers = apiHeaders(referer = canonicalUrl),
            cookies = ephemeralCookies
        )
        val csrfToken = ephemeralCookies["csrftoken"]
        diagnostics?.add("ruling=${rulingResp.statusTag},csrf=${if (!csrfToken.isNullOrBlank()) "ok" else "miss"}")

        // 3. Call yt-dlp's exact logged-out Relay persisted query (with required Sec-Fetch-* CORS headers)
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
            val gqlBody = gqlResp.body
            if (!gqlBody.isNullOrBlank()) {
                val trimmed = gqlBody.trimStart()
                if (!trimmed.startsWith("{")) {
                    val kind = if (trimmed.startsWith("<")) "html" else "non-json"
                    diagnostics?.add("gql=${gqlResp.statusTag}:$kind(${gqlBody.length})")
                } else {
                    val parsed = parseGraphQlMedia(gqlBody, url, canonicalUrl, shortcode)
                    if (parsed != null) {
                        diagnostics?.add("gql=${gqlResp.statusTag}:ok")
                        return parsed
                    }
                    diagnostics?.add("gql=${gqlResp.statusTag}:${classifyEmptyGql(gqlBody)}")
                }
            } else {
                diagnostics?.add("gql=${gqlResp.statusTag}:empty")
            }
        }

        // 4a. Fallback: parse <script data-sjs> embedded RelayPrefetchedStreamCache from desktop webpage HTML
        val chromePage = getText(
            url = postUrl,
            headers = mapOf(
                "User-Agent" to DESKTOP_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8",
                "Accept-Language" to "en-US,en;q=0.9",
                "Sec-Fetch-Dest" to "document",
                "Sec-Fetch-Mode" to "navigate",
                "Sec-Fetch-Site" to "none",
                "Sec-Fetch-User" to "?1",
                "Upgrade-Insecure-Requests" to "1"
            ),
            cookies = ephemeralCookies
        )
        if (!chromePage.body.isNullOrBlank()) {
            if (chromePage.finalUrl.contains("/accounts/login")) {
                diagnostics?.add("sjs-chrome=${chromePage.statusTag}:login-redir")
            } else {
                val parsed = parseSjsPage(chromePage.body, url, canonicalUrl, shortcode, mediaId)
                if (parsed != null) {
                    diagnostics?.add("sjs-chrome=${chromePage.statusTag}:ok")
                    return parsed
                }
                diagnostics?.add("sjs-chrome=${chromePage.statusTag}:no-media(${chromePage.body.length})")
            }
        } else {
            diagnostics?.add("sjs-chrome=${chromePage.statusTag}:empty")
        }

        // 4b. Fallback: Googlebot UA on /reel/<shortcode>/ (proven zero-login Android pattern from InstaDownload)
        val botPage = getText(
            url = canonicalUrl,
            headers = mapOf(
                "User-Agent" to GOOGLEBOT_UA,
                "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
            ),
            cookies = mutableMapOf()
        )
        if (!botPage.body.isNullOrBlank()) {
            if (botPage.finalUrl.contains("/accounts/login")) {
                diagnostics?.add("sjs-bot=${botPage.statusTag}:login-redir")
            } else {
                val parsed = parseSjsPage(botPage.body, url, canonicalUrl, shortcode, mediaId)
                if (parsed != null) {
                    diagnostics?.add("sjs-bot=${botPage.statusTag}:ok")
                    return parsed
                }
                diagnostics?.add("sjs-bot=${botPage.statusTag}:no-media(${botPage.body.length})")
            }
        } else {
            diagnostics?.add("sjs-bot=${botPage.statusTag}:empty")
        }

        return null
    }

    private fun classifyEmptyGql(rawJson: String): String = runCatching {
        val root = json.parseToJsonElement(rawJson).asObj() ?: return "bad-root"
        val errMsg = root["errors"].asArr()?.firstOrNull().asObj()?.get("message").asStr()
        if (!errMsg.isNullOrBlank()) return "err:${errMsg.take(40)}"
        val media = root["data"].asObj()?.get("xig_polaris_media").asObj() ?: return "no-xig"
        if (media["if_not_gated_logged_out"].asObj() == null) return "gated"
        "no-video"
    }.getOrDefault("parse-err")

    internal fun extractLsdToken(html: String): String? {
        eqmcRegex.find(html)?.groupValues?.getOrNull(1)?.let { eqmcRaw ->
            runCatching {
                json.parseToJsonElement(eqmcRaw).asObj()?.get("l").asStr()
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
            val root = json.parseToJsonElement(rawJson).asObj() ?: return null
            val mediaNode = root["data"].asObj()
                ?.get("xig_polaris_media").asObj()
                ?: return null
            val product = mediaNode["if_not_gated_logged_out"].asObj()
                ?: mediaNode
            buildMetadataFromProduct(product, originalUrl, canonicalUrl, shortcode)
        }.getOrNull()
    }

    internal fun parseSjsPage(
        html: String,
        originalUrl: String,
        canonicalUrl: String,
        shortcode: String,
        expectedMediaId: String? = null
    ): MediaMetadata? {
        for (match in sjsRegex.findAll(html)) {
            val raw = match.groupValues.getOrNull(1) ?: continue
            if (!raw.contains("xig_polaris_media") && !raw.contains("video_versions")) continue
            if (expectedMediaId != null && !raw.contains(expectedMediaId) && !raw.contains(shortcode)) continue
            val parsed = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: continue
            val product = findPolarisProduct(parsed, expectedMediaId) ?: continue
            buildMetadataFromProduct(product, originalUrl, canonicalUrl, shortcode)?.let { return it }
        }
        return null
    }

    private fun findPolarisProduct(element: JsonElement, expectedMediaId: String?): JsonObject? {
        when (element) {
            is JsonObject -> {
                element["xig_polaris_media"].asObj()?.let { el ->
                    val elPk = el["pk"].asStr() ?: el["id"].asStr()
                    if (expectedMediaId == null || elPk == null || elPk == expectedMediaId) {
                        val gated = el["if_not_gated_logged_out"].asObj()
                        if (gated != null) return gated
                        return el
                    }
                }
                if (element["video_versions"] is JsonArray) {
                    val pk = element["pk"].asStr() ?: element["id"].asStr()
                    if (expectedMediaId == null || pk == expectedMediaId) {
                        return element
                    }
                }
                for ((_, v) in element) {
                    findPolarisProduct(v, expectedMediaId)?.let { return it }
                }
            }
            is JsonArray -> {
                for (item in element) {
                    findPolarisProduct(item, expectedMediaId)?.let { return it }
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
        val videoVersions = product["video_versions"].asArr()
        val parsedVersions = videoVersions
            ?.mapNotNull { it.asObj() }
            ?.mapNotNull { obj ->
                val vUrl = obj["url"].asStr()?.takeIf { it.startsWith("http") }
                    ?: return@mapNotNull null
                val w = obj["width"].asInt() ?: 0
                val h = obj["height"].asInt() ?: 0
                Triple(vUrl, w * h, h)
            }
            .orEmpty()
        val bestVideo = parsedVersions.maxByOrNull { it.second }

        val videoUrl = bestVideo?.first
            ?: product["video_url"].asStr()?.takeIf { it.startsWith("http") }
            ?: return null

        val height = bestVideo?.third?.takeIf { it > 0 }
        val qualityLabel = if (height != null) "${height}p MP4" else "Best MP4"

        val thumb = product["image_versions2"].asObj()
            ?.get("candidates").asArr()
            ?.mapNotNull { it.asObj() }
            ?.firstOrNull()
            ?.get("url").asStr()
            ?: product["display_uri"].asStr()
            ?: product["display_url"].asStr()

        val uploader = product["user"].asObj()?.get("username").asStr()
            ?: product["owner"].asObj()?.get("username").asStr()

        val caption = product["caption"].asObj()?.get("text").asStr()
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.take(80)
            ?.takeIf { it.isNotBlank() }
            ?: uploader?.let { "Video by $it" }
            ?: "Instagram Reel ($shortcode)"

        val duration = product["video_duration"].asDouble()?.toLong()
            ?: product["video_dash_manifest"].asStr()?.let(::parseDashDuration)
            ?: 0L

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

    internal fun parseDashDuration(manifest: String): Long? {
        val m = DASH_DURATION_REGEX.find(manifest) ?: return null
        val (h, min, sec) = m.destructured
        val total = (h.toDoubleOrNull() ?: 0.0) * 3600 +
            (min.toDoubleOrNull() ?: 0.0) * 60 +
            (sec.toDoubleOrNull() ?: 0.0)
        return total.toLong().takeIf { it > 0L }
    }

    private fun apiHeaders(referer: String): Map<String, String> = mapOf(
        "User-Agent" to DESKTOP_UA,
        "X-IG-App-ID" to WEB_APP_ID,
        "X-ASBD-ID" to "359341",
        "X-IG-WWW-Claim" to "0",
        "Origin" to "https://www.instagram.com",
        "Referer" to referer,
        "Accept" to "*/*",
        "Accept-Language" to "en-US,en;q=0.9",
        "Sec-Fetch-Dest" to "empty",
        "Sec-Fetch-Mode" to "cors",
        "Sec-Fetch-Site" to "same-origin"
    )

    private data class HttpTextResponse(
        val statusTag: String,
        val finalUrl: String,
        val body: String?
    )

    private fun getText(
        url: String,
        headers: Map<String, String>,
        cookies: MutableMap<String, String>
    ): HttpTextResponse = try {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (cookies.isNotEmpty()) {
            reqBuilder.header("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            collectCookies(resp.headers("Set-Cookie"), cookies)
            val body = if (resp.isSuccessful) resp.body?.string()?.take(2_000_000) else null
            HttpTextResponse("HTTP ${resp.code}", resp.request.url.toString(), body)
        }
    } catch (e: Exception) {
        HttpTextResponse("ERR:${e.javaClass.simpleName}", url, null)
    }

    private fun postForm(
        url: String,
        formBody: FormBody,
        headers: Map<String, String>,
        cookies: MutableMap<String, String>
    ): HttpTextResponse = try {
        val reqBuilder = Request.Builder().url(url).post(formBody)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        if (cookies.isNotEmpty()) {
            reqBuilder.header("Cookie", cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        }
        client.newCall(reqBuilder.build()).execute().use { resp ->
            collectCookies(resp.headers("Set-Cookie"), cookies)
            val body = if (resp.isSuccessful) resp.body?.string()?.take(1_500_000) else null
            HttpTextResponse("HTTP ${resp.code}", resp.request.url.toString(), body)
        }
    } catch (e: Exception) {
        HttpTextResponse("ERR:${e.javaClass.simpleName}", url, null)
    }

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

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asStr(): String? = (this as? kotlinx.serialization.json.JsonPrimitive)
        ?.takeIf { this !is kotlinx.serialization.json.JsonNull }
        ?.content
    private fun JsonElement?.asInt(): Int? = (this as? kotlinx.serialization.json.JsonPrimitive)?.intOrNull
    private fun JsonElement?.asDouble(): Double? = (this as? kotlinx.serialization.json.JsonPrimitive)?.doubleOrNull

    companion object {
        private const val ENCODING_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private const val WEB_APP_ID = "936619743392459"
        private const val FRIENDLY_NAME = "PolarisLoggedOutDesktopWWWPostRootContentQuery"
        private const val DOC_ID = "27130156389949648"
        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val GOOGLEBOT_UA = "Googlebot/2.1 (+http://www.google.com/bot.html)"
        private val DASH_DURATION_REGEX =
            Regex("""mediaPresentationDuration="PT(?:(\d+)H)?(?:(\d+)M)?(?:([\d.]+)S)?"""")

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
