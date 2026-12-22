package com.linkdrop.app.domain.extractor

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Short-lived, invisible WebView network-request sniffer that intercepts public .mp4 / .m3u8
 * stream URLs with a strict 3.5-second timeout and immediate abort on login redirects.
 * Strictly zero-login: never shows UI, never prompts sign-in, and never reads or stores cookies.
 */
class WebViewStreamSniffer(private val context: Context) {

    @SuppressLint("SetJavaScriptEnabled")
    suspend fun sniff(url: String, platform: SourcePlatform): MediaMetadata? {
        val deferred = CompletableDeferred<Pair<String, String?>?>()
        val mainHandler = Handler(Looper.getMainLooper())
        var webView: WebView? = null

        val result = try {
            mainHandler.post {
                val wv = WebView(context.applicationContext)
                webView = wv
                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = false
                    mediaPlaybackRequiresUserGesture = true
                    userAgentString = OkHttpNewPipeDownloader.MOBILE_USER_AGENT
                }
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                        val u = url.orEmpty().lowercase()
                        if (u.contains("/accounts/login") || u.contains("/login/") || u.contains("accounts.google.com")) {
                            if (!deferred.isCompleted) deferred.complete(null)
                        }
                    }

                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        val reqUrl = request?.url?.toString().orEmpty()
                        val path = reqUrl.substringBefore('?').lowercase()
                        if ((path.endsWith(".mp4") || path.endsWith(".m3u8")) &&
                            !reqUrl.contains("preview", ignoreCase = true) &&
                            !deferred.isCompleted
                        ) {
                            deferred.complete(reqUrl to view?.title)
                        }
                        return super.shouldInterceptRequest(view, request)
                    }
                }
                wv.loadUrl(url)
            }
            withTimeoutOrNull(TIMEOUT_MS) {
                deferred.await()
            }
        } finally {
            mainHandler.post {
                runCatching {
                    webView?.stopLoading()
                    webView?.loadUrl("about:blank")
                    webView?.destroy()
                }
            }
        } ?: return null

        val (mediaUrl, pageTitle) = result
        val isHls = mediaUrl.substringBefore('?').endsWith(".m3u8", ignoreCase = true)

        return MediaMetadata(
            originalUrl = url,
            cleanedUrl = url,
            title = pageTitle?.takeIf { it.isNotBlank() } ?: "${platform.displayName} video",
            platform = platform,
            extractionTier = ExtractionTier.WEBVIEW_SNIFF,
            formats = listOf(
                MediaFormatOption(
                    id = "sniff_video",
                    label = if (isHls) "Best Stream (HLS)" else "Best MP4",
                    subLabel = "Public Stream",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    directUrl = if (isHls) null else mediaUrl,
                    ytDlpFormatSelector = if (isHls) "best" else null,
                    isBestDefault = true
                )
            )
        )
    }

    companion object {
        private const val TIMEOUT_MS = 3_500L
    }
}
