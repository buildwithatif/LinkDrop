package com.linkdrop.app.ui.share

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import com.linkdrop.app.MainActivity
import com.linkdrop.app.ui.components.FormatSheetContent
import com.linkdrop.app.ui.components.SheetUiState
import com.linkdrop.app.ui.theme.LinkDropTheme

class ShareActivity : ComponentActivity() {

    private val shareViewModel: ShareViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        overrideActivityTransitionIfSupported()

        val sharedText = extractSharedText(intent)
        shareViewModel.processSharedText(sharedText)

        setContent {
            val prefs by shareViewModel.preferences.collectAsState()
            LinkDropTheme(themeMode = prefs.themeMode) {
                val sheetState by shareViewModel.sheetState.collectAsState()
                val modalState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

                LaunchedEffect(Unit) {
                    shareViewModel.finishEvent.collect {
                        finish()
                        overrideActivityTransitionIfSupported()
                    }
                }

                if (sheetState != SheetUiState.Idle) {
                    ModalBottomSheet(
                        onDismissRequest = {
                            finish()
                            overrideActivityTransitionIfSupported()
                        },
                        sheetState = modalState,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
                    ) {
                        FormatSheetContent(
                            state = sheetState,
                            fastDownloadEnabled = prefs.fastDownloadEnabled,
                            preferredVideoLabel = prefs.defaultVideoQuality.label,
                            onToggleFastDownload = shareViewModel::setFastDownloadEnabled,
                            onSelectFormat = shareViewModel::enqueueAndFinish,
                            onSelectPlaylist = shareViewModel::enqueuePlaylistAndFinish,
                            onQuickDownload = shareViewModel::quickDownload,
                            onRetry = shareViewModel::retry,
                            onUpdateEngine = shareViewModel::updateEngine,
                            onOpenSettings = {
                                startActivity(
                                    Intent(this@ShareActivity, MainActivity::class.java).apply {
                                        putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_SETTINGS)
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    }
                                )
                                finish()
                                overrideActivityTransitionIfSupported()
                            },
                            onDismiss = {
                                finish()
                                overrideActivityTransitionIfSupported()
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        shareViewModel.processSharedText(extractSharedText(intent))
    }

    private fun extractSharedText(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            else -> intent.dataString
        }
    }

    private fun overrideActivityTransitionIfSupported() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }
}
