package com.linkdrop.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.linkdrop.app.ui.main.LinkDropApp
import com.linkdrop.app.ui.main.MainTab
import com.linkdrop.app.ui.screens.home.HomeViewModel
import com.linkdrop.app.ui.theme.LinkDropTheme
import com.linkdrop.app.util.UrlParser

class MainActivity : ComponentActivity() {

    private val homeViewModel: HomeViewModel by viewModels()
    private val initialTabState = mutableStateOf(MainTab.HOME)
    private var pendingAutoPasteFetch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntentExtras(intent)

        setContent {
            val prefs by homeViewModel.preferences.collectAsState()
            LinkDropTheme(themeMode = prefs.themeMode) {
                LinkDropApp(
                    initialTab = initialTabState.value,
                    homeViewModel = homeViewModel
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentExtras(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val clipboardText = readClipboardText()
            homeViewModel.onClipboardDetected(clipboardText)
            if (pendingAutoPasteFetch) {
                pendingAutoPasteFetch = false
                val validUrl = UrlParser.extractFirstUrl(clipboardText)
                if (validUrl != null) {
                    homeViewModel.fetchUrl(validUrl)
                }
            }
        }
    }

    private fun handleIntentExtras(intent: Intent?) {
        if (intent == null) return
        val requestedTab = intent.getStringExtra(EXTRA_INITIAL_TAB)
        initialTabState.value = when (requestedTab) {
            TAB_DOWNLOADS -> MainTab.DOWNLOADS
            TAB_SETTINGS -> MainTab.SETTINGS
            else -> MainTab.HOME
        }
        if (intent.getBooleanExtra(EXTRA_AUTO_PASTE_FETCH, false)) {
            pendingAutoPasteFetch = true
            initialTabState.value = MainTab.HOME
        }
    }

    private fun readClipboardText(): String? {
        return runCatching {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
        }.getOrNull()
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "extra_initial_tab"
        const val EXTRA_AUTO_PASTE_FETCH = "extra_auto_paste_fetch"
        const val TAB_HOME = "home"
        const val TAB_DOWNLOADS = "downloads"
        const val TAB_SETTINGS = "settings"
    }
}
