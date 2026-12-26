package com.linkdrop.app.util

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    private val checker = AppUpdateChecker(OkHttpClient())

    @Test
    fun comparesSemanticVersionsAccurately() {
        assertTrue(checker.isNewerVersion("1.5.0", "1.4.0"))
        assertTrue(checker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(checker.isNewerVersion("1.4.1", "1.4.0"))
        assertFalse(checker.isNewerVersion("1.4.0", "1.4.0"))
        assertFalse(checker.isNewerVersion("1.3.9", "1.4.0"))
        assertFalse(checker.isNewerVersion("1.4", "1.4.0"))
    }

    @Test
    fun cleansReleaseNotesMarkdownAndStripsSha() {
        val raw = """
            **LinkDrop v1.5.0**
            ### Features
            - **In-app updater** with `progress` bar
            **SHA-256**: `abcdef123456`
        """.trimIndent()
        val cleaned = checker.cleanReleaseNotes(raw)
        assertEquals(
            "LinkDrop v1.5.0\nFeatures\n• In-app updater with progress bar",
            cleaned
        )
    }
}
