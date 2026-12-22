package com.linkdrop.app.ui.share

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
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
            LinkDropTheme {
                val sheetState by shareViewModel.sheetState.collectAsState()
                val prefs by shareViewModel.preferences.collectAsState()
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
                        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                    ) {
                        FormatSheetContent(
                            state = sheetState,
                            fastDownloadEnabled = prefs.fastDownloadEnabled,
                            preferredVideoLabel = prefs.defaultVideoQuality.label,
                            onToggleFastDownload = shareViewModel::setFastDownloadEnabled,
                            onSelectFormat = shareViewModel::enqueueAndFinish,
                            onRetry = shareViewModel::retry,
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
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
