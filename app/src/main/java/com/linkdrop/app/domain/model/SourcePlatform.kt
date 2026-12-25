package com.linkdrop.app.domain.model

import java.net.URI

enum class SourcePlatform(val displayName: String) {
    YOUTUBE("YouTube"),
    SOUNDCLOUD("SoundCloud"),
    INSTAGRAM("Instagram"),
    TWITTER_X("X"),
    FACEBOOK("Facebook"),
    REDDIT("Reddit"),
    TIKTOK("TikTok"),
    VIMEO("Vimeo"),
    DIRECT("Direct Link"),
    OTHER("Web Media");

    companion object {
        private fun hostMatches(host: String, domain: String): Boolean =
            host == domain || host.endsWith(".$domain")

        fun fromUrl(url: String): SourcePlatform {
            val host = runCatching { URI(url.trim()).host?.lowercase().orEmpty() }
                .getOrDefault("")
                .removePrefix("www.")
                .removePrefix("m.")

            val pathLower = url.substringBefore('?').substringBefore('#').lowercase()
            return when {
                hostMatches(host, "youtube.com") || hostMatches(host, "youtu.be") -> YOUTUBE
                hostMatches(host, "soundcloud.com") || hostMatches(host, "on.soundcloud.com") -> SOUNDCLOUD
                hostMatches(host, "instagram.com") || hostMatches(host, "instagr.am") -> INSTAGRAM
                hostMatches(host, "twitter.com") || hostMatches(host, "x.com") || hostMatches(host, "t.co") -> TWITTER_X
                hostMatches(host, "facebook.com") || hostMatches(host, "fb.watch") || hostMatches(host, "fb.com") -> FACEBOOK
                hostMatches(host, "reddit.com") || hostMatches(host, "redd.it") -> REDDIT
                hostMatches(host, "tiktok.com") -> TIKTOK
                hostMatches(host, "vimeo.com") -> VIMEO
                pathLower.endsWith(".mp4") || pathLower.endsWith(".m3u8") ||
                    pathLower.endsWith(".mp3") || pathLower.endsWith(".m4a") ||
                    pathLower.endsWith(".webm") -> DIRECT
                else -> OTHER
            }
        }
    }
}
