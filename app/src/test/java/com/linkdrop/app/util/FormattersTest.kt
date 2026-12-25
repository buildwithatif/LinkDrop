package com.linkdrop.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormattersTest {

    @Test
    fun prefersErrorLineOverWarnings() {
        val raw = """
            WARNING: Your yt-dlp version is older than 90 days!
            ERROR: [youtube] abc: Video unavailable
            WARNING: trailing note
        """.trimIndent()
        assertEquals("ERROR: [youtube] abc: Video unavailable", Formatters.extractPrimaryErrorLine(raw))
    }

    @Test
    fun detectsOutdatedEngineErrors() {
        assertTrue(Formatters.isOutdatedEngineError("WARNING: Your yt-dlp version (2025.11.12) is older than 90 days!"))
        assertTrue(Formatters.isOutdatedEngineError("ERROR: HTTP Error 403: Forbidden"))
        assertFalse(Formatters.isOutdatedEngineError("ERROR: Unable to resolve host"))
    }

    @Test
    fun detectsInstagramLoginWall() {
        assertTrue(Formatters.isInstagramLoginWall("ERROR: [Instagram] abc: empty media response — login required"))
        assertFalse(Formatters.isInstagramLoginWall("ERROR: [youtube] private video"))
    }

    @Test
    fun formatsDurationBytesAndEta() {
        assertEquals("1:05", Formatters.formatDuration(65))
        assertEquals("1:01:05", Formatters.formatDuration(3665))
        assertEquals("1.5 MB", Formatters.formatBytes(1_572_864))
        assertEquals("1m 15s", Formatters.formatEta(75))
        assertEquals("Almost done", Formatters.formatEta(0))
    }
}
