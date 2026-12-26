package com.linkdrop.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlParserTest {

    @Test
    fun extractsUrlFromSharedCaptionWithZeroWidthSpaces() {
        val raw = "Watch this!\u200B https://youtu.be/dQw4w9WgXcQ?si=abc123&t=42\uFEFF)."
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?t=42",
            UrlParser.extractFirstUrl(raw)
        )
    }

    @Test
    fun stripsInstagramAndTwitterTrackingParams() {
        assertEquals(
            "https://www.instagram.com/reel/CxYZ123/",
            UrlParser.extractFirstUrl("https://www.instagram.com/reel/CxYZ123/?cnvx=Ymt3c2xxOXVhZ3Nu&igsh=xyz&utm_source=ig_web")
        )
        assertEquals(
            "https://x.com/user/status/12345",
            UrlParser.extractFirstUrl("https://x.com/user/status/12345?s=20&t=abc")
        )
    }

    @Test
    fun trimsTrailingMarkdownAndQuotes() {
        assertEquals(
            "https://example.com/video.mp4",
            UrlParser.extractFirstUrl("[\"https://example.com/video.mp4\"]")
        )
    }

    @Test
    fun returnsNullForInvalidOrNonHttpText() {
        assertNull(UrlParser.extractFirstUrl("just plain text"))
        assertNull(UrlParser.extractFirstUrl("ftp://example.com/file.mp4"))
        assertNull(UrlParser.extractFirstUrl("   "))
    }

    @Test
    fun sanitizesUnsafeFilenameCharacters() {
        assertEquals(
            "My Video Part 1",
            UrlParser.sanitizeFileName("My: Video / Part* 1?.")
        )
        assertEquals("linkdrop_media", UrlParser.sanitizeFileName("..."))
    }
}
