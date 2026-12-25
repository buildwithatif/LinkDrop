package com.linkdrop.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SourcePlatformTest {

    @Test
    fun detectsKnownPlatformsAccurately() {
        assertEquals(SourcePlatform.YOUTUBE, SourcePlatform.fromUrl("https://www.youtube.com/watch?v=abc"))
        assertEquals(SourcePlatform.YOUTUBE, SourcePlatform.fromUrl("https://youtu.be/abc"))
        assertEquals(SourcePlatform.INSTAGRAM, SourcePlatform.fromUrl("https://www.instagram.com/reel/xyz/"))
        assertEquals(SourcePlatform.TWITTER_X, SourcePlatform.fromUrl("https://x.com/user/status/123"))
        assertEquals(SourcePlatform.TWITTER_X, SourcePlatform.fromUrl("https://mobile.twitter.com/user/status/123"))
        assertEquals(SourcePlatform.FACEBOOK, SourcePlatform.fromUrl("https://fb.watch/abc/"))
        assertEquals(SourcePlatform.REDDIT, SourcePlatform.fromUrl("https://www.reddit.com/r/videos/comments/abc"))
        assertEquals(SourcePlatform.SOUNDCLOUD, SourcePlatform.fromUrl("https://on.soundcloud.com/xyz"))
        assertEquals(SourcePlatform.TIKTOK, SourcePlatform.fromUrl("https://vm.tiktok.com/xyz/"))
        assertEquals(SourcePlatform.VIMEO, SourcePlatform.fromUrl("https://vimeo.com/123456"))
    }

    @Test
    fun doesNotMislabelSubstringDomainsAsX() {
        assertEquals(SourcePlatform.OTHER, SourcePlatform.fromUrl("https://www.dropbox.com/s/abc/video"))
        assertEquals(SourcePlatform.OTHER, SourcePlatform.fromUrl("https://www.netflix.com/title/123"))
        assertEquals(SourcePlatform.OTHER, SourcePlatform.fromUrl("https://www.box.com/file/123"))
        assertEquals(SourcePlatform.OTHER, SourcePlatform.fromUrl("https://yandex.com/video/123"))
        assertEquals(SourcePlatform.OTHER, SourcePlatform.fromUrl("https://example.co/page"))
    }

    @Test
    fun detectsDirectMediaUrls() {
        assertEquals(SourcePlatform.DIRECT, SourcePlatform.fromUrl("https://cdn.example.com/clip.mp4?token=1"))
        assertEquals(SourcePlatform.DIRECT, SourcePlatform.fromUrl("https://cdn.example.com/live.m3u8#frag"))
        assertEquals(SourcePlatform.DIRECT, SourcePlatform.fromUrl("https://cdn.example.com/track.m4a"))
    }
}
