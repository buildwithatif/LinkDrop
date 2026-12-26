package com.linkdrop.app.util

import java.net.URI

object UrlParser {
    private val URL_REGEX = Regex(
        """https?://[^\s<>"'\]\)]+""",
        RegexOption.IGNORE_CASE
    )

    private val TRACKING_PARAMS = setOf(
        "utm_source", "utm_medium", "utm_campaign", "utm_term", "utm_content", "utm_id",
        "fbclid", "igshid", "igsh", "cnvx", "efg", "gclid", "mc_cid", "mc_eid",
        "si", "feature", "pp", "ref", "ref_src", "ref_url",
        "share_id", "sender_device", "is_from_webapp", "web_id"
    )

    private val ZERO_WIDTH_REGEX = Regex("""[\u200B-\u200D\uFEFF]""")

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val sanitized = rawText.replace(ZERO_WIDTH_REGEX, "").trim()
        val match = URL_REGEX.find(sanitized)?.value ?: return null
        val trimmed = match.trimEnd('.', ',', ';', '!', '?', ':', ')', ']', '"', '\'')
        return runCatching {
            val uri = URI(trimmed)
            if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrBlank()) {
                null
            } else {
                stripTrackingParams(trimmed)
            }
        }.getOrNull()
    }

    fun stripTrackingParams(url: String): String {
        return runCatching {
            val uri = URI(url)
            val query = uri.rawQuery ?: return url
            val host = uri.host?.lowercase().orEmpty()
            val kept = query.split("&").filter { pair ->
                if (pair.isBlank()) return@filter false
                val key = pair.substringBefore("=").lowercase()
                if (key in TRACKING_PARAMS) return@filter false
                // Strip X/Twitter tracking param "s" and "t" safely
                if ((host.contains("x.com") || host.contains("twitter.com")) && (key == "s" || key == "t")) {
                    return@filter false
                }
                true
            }
            val newQuery = if (kept.isEmpty()) null else kept.joinToString("&")
            URI(uri.scheme, uri.authority, uri.path, newQuery, uri.fragment).toString()
        }.getOrDefault(url)
    }

    fun sanitizeFileName(name: String, maxLength: Int = 80): String {
        val cleaned = name
            .replace(Regex("""[\\/:*?"<>|\r\n\t]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.', ' ')
        val safe = if (cleaned.isBlank()) "linkdrop_media" else cleaned
        return if (safe.length > maxLength) safe.take(maxLength).trim() else safe
    }
}
