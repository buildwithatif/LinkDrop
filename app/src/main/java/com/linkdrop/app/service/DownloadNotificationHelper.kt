package com.linkdrop.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.app.NotificationCompat
import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.MainActivity
import com.linkdrop.app.R
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.util.FileActions
import com.linkdrop.app.util.Formatters
import okhttp3.Request
import kotlin.math.min

class DownloadNotificationHelper(private val context: Context) {

    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val thumbCache = LruCache<String, Bitmap>(16)

    init {
        ensureChannel()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildSummaryNotification(activeCount: Int): Notification {
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_DOWNLOADS)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("LinkDrop")
            .setContentText(
                if (activeCount <= 1) "Downloading media…"
                else "Downloading $activeCount items…"
            )
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setSilent(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setGroup(GROUP_KEY)
            .setGroupSummary(true)
            .build()
    }

    fun notifyItemProgress(item: DownloadItem) {
        val openIntent = PendingIntent.getActivity(
            context,
            item.id.toInt(),
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_DOWNLOADS)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelPending = PendingIntent.getService(
            context,
            (item.id.toInt() * 10) + 1,
            Intent(context, DownloadService::class.java).apply {
                action = DownloadService.ACTION_CANCEL
                putExtra(DownloadService.EXTRA_DOWNLOAD_ID, item.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val isPaused = item.status == DownloadStatus.PAUSED
        val toggleActionIntent = PendingIntent.getService(
            context,
            (item.id.toInt() * 10) + 2,
            Intent(context, DownloadService::class.java).apply {
                action = if (isPaused) DownloadService.ACTION_RESUME else DownloadService.ACTION_PAUSE
                putExtra(DownloadService.EXTRA_DOWNLOAD_ID, item.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val percent = (item.progress * 100f).toInt().coerceIn(0, 100)
        val details = buildList {
            when (item.status) {
                DownloadStatus.QUEUED -> add("Queued")
                DownloadStatus.FETCHING -> add(item.speedText.ifBlank { "Resolving…" })
                DownloadStatus.MERGING -> add("Merging…")
                DownloadStatus.PAUSED -> add("Paused · $percent%")
                else -> {
                    add("$percent%")
                    if (item.speedText.isNotBlank()) add(item.speedText)
                    if (item.etaSeconds >= 0L) add(Formatters.formatEta(item.etaSeconds))
                }
            }
        }.joinToString(" · ")

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title)
            .setContentText(details)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setSilent(true)
            .setOngoing(item.status != DownloadStatus.PAUSED)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setGroup(GROUP_KEY)
            .setProgress(
                100,
                percent,
                item.status == DownloadStatus.FETCHING || item.status == DownloadStatus.MERGING ||
                    (item.status == DownloadStatus.DOWNLOADING && item.progress <= 0f)
            )
            .addAction(0, if (isPaused) "Resume" else "Pause", toggleActionIntent)
            .addAction(0, "Cancel", cancelPending)

        item.thumbnailUrl?.let { url ->
            thumbCache.get(url)?.let { bmp -> builder.setLargeIcon(bmp) }
        }

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun notifyCompleted(item: DownloadItem, folderLabel: String? = null) {
        val openAppIntent = PendingIntent.getActivity(
            context,
            item.id.toInt(),
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_DOWNLOADS)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val folder = folderLabel ?: when {
            item.filePath?.contains("/Music/") == true -> "Music/LinkDrop"
            item.filePath?.contains("/Movies/") == true -> "Movies/LinkDrop"
            else -> "Downloads/LinkDrop"
        }
        val sizeText = Formatters.formatBytes(item.totalBytes)
        val subtitle = listOf(item.formatExtension.uppercase(), sizeText, folder)
            .filter { it.isNotBlank() }
            .joinToString(" · ")

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title)
            .setContentText("Saved · $subtitle")
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openAppIntent)
            .setGroup(GROUP_KEY)

        val path = item.filePath
        if (!path.isNullOrBlank()) {
            val viewIntent = buildOpenIntent(path)
            if (viewIntent != null) {
                val viewPending = PendingIntent.getActivity(
                    context,
                    (item.id.toInt() * 10) + 3,
                    viewIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.setContentIntent(viewPending)
                builder.addAction(0, "Open", viewPending)
            }
            val shareIntent = buildShareIntent(path)
            if (shareIntent != null) {
                val sharePending = PendingIntent.getActivity(
                    context,
                    (item.id.toInt() * 10) + 4,
                    Intent.createChooser(shareIntent, "Share media"),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, "Share", sharePending)
            }
        }

        item.thumbnailUrl?.let { url ->
            thumbCache.get(url)?.let { bmp -> builder.setLargeIcon(bmp) }
        }

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun notifyFailed(item: DownloadItem, reason: String) {
        val openIntent = PendingIntent.getActivity(
            context,
            item.id.toInt(),
            Intent(context, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_DOWNLOADS)
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val retryPending = PendingIntent.getService(
            context,
            (item.id.toInt() * 10) + 5,
            Intent(context, DownloadService::class.java).apply {
                action = DownloadService.ACTION_RETRY
                putExtra(DownloadService.EXTRA_DOWNLOAD_ID, item.id)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Failed · ${item.title}")
            .setContentText(reason)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openIntent)
            .setGroup(GROUP_KEY)
            .addAction(0, "Retry", retryPending)

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun cancelNotification(downloadId: Long) {
        manager.cancel(notificationId(downloadId))
    }

    fun preloadThumbnail(url: String?) {
        if (url.isNullOrBlank() || thumbCache.get(url) != null) return
        val client = (context.applicationContext as? LinkDropApplication)?.okHttpClient ?: return
        runCatching {
            val req = Request.Builder().url(url).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use
                val bytes = resp.body?.bytes() ?: return@use
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
                    val cropped = centerCropSquare(bmp, 256)
                    if (cropped !== bmp) bmp.recycle()
                    thumbCache.put(url, cropped)
                }
            }
        }
    }

    private fun centerCropSquare(src: Bitmap, targetSize: Int): Bitmap {
        val side = min(src.width, src.height)
        val x = (src.width - side) / 2
        val y = (src.height - side) / 2
        val square = Bitmap.createBitmap(src, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(square, targetSize, targetSize, true)
        if (scaled !== square) square.recycle()
        return scaled
    }

    private fun buildOpenIntent(pathOrUri: String): Intent? = runCatching {
        if (!pathOrUri.startsWith("content://")) return@runCatching null
        val uri = android.net.Uri.parse(pathOrUri)
        val mime = context.contentResolver.getType(uri) ?: FileActions.guessMimeType(pathOrUri)
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }.getOrNull()

    private fun buildShareIntent(pathOrUri: String): Intent? = runCatching {
        if (!pathOrUri.startsWith("content://")) return@runCatching null
        val uri = android.net.Uri.parse(pathOrUri)
        val mime = context.contentResolver.getType(uri) ?: FileActions.guessMimeType(pathOrUri)
        Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }.getOrNull()

    private fun notificationId(downloadId: Long): Int = (10_000 + (downloadId % 50_000)).toInt()

    companion object {
        const val CHANNEL_ID = "linkdrop_downloads"
        const val SUMMARY_NOTIFICATION_ID = 1001
        private const val GROUP_KEY = "com.linkdrop.DOWNLOADS"
    }
}
