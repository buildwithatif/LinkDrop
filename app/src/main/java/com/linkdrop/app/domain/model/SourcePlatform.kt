package com.linkdrop.app.domain.model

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
        fun fromUrl(url: String): SourcePlatform {
            val host = runCatching { android.net.Uri.parse(url).host?.lowercase().orEmpty() }
                .getOrDefault("")
            return when {
                host.contains("youtube.com") || host.contains("youtu.be") -> YOUTUBE
                host.contains("soundcloud.com") -> SOUNDCLOUD
                host.contains("instagram.com") || host.contains("instagr.am") -> INSTAGRAM
                host.contains("twitter.com") || host.contains("x.com") || host.contains("t.co") -> TWITTER_X
                host.contains("facebook.com") || host.contains("fb.watch") || host.contains("fb.com") -> FACEBOOK
                host.contains("reddit.com") || host.contains("redd.it") -> REDDIT
                host.contains("tiktok.com") || host.contains("vm.tiktok.com") -> TIKTOK
                host.contains("vimeo.com") -> VIMEO
                url.substringBefore('?').let {
                    it.endsWith(".mp4", true) || it.endsWith(".m3u8", true) ||
                        it.endsWith(".mp3", true) || it.endsWith(".m4a", true) ||
                        it.endsWith(".webm", true)
                } -> DIRECT
                else -> OTHER
            }
        }
    }
}
