package com.linkdrop.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import com.linkdrop.app.MainActivity
import com.linkdrop.app.R
import com.linkdrop.app.domain.model.DownloadItem
import com.linkdrop.app.domain.model.DownloadStatus
import com.linkdrop.app.util.Formatters
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class DownloadNotificationHelper(private val context: Context) {

    private val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val thumbCache = ConcurrentHashMap<String, Bitmap>()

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
                if (activeCount <= 1) "Downloading media..."
                else "Downloading $activeCount items..."
            )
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
                DownloadStatus.FETCHING -> add("Resolving stream...")
                DownloadStatus.MERGING -> add("Merging audio & video...")
                DownloadStatus.PAUSED -> add("Paused • $percent%")
                else -> {
                    add("$percent%")
                    if (item.speedText.isNotBlank()) add(item.speedText)
                    if (item.etaSeconds >= 0L) add("ETA ${Formatters.formatEta(item.etaSeconds)}")
                }
            }
        }.joinToString(" • ")

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title)
            .setContentText(details)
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
            thumbCache[url]?.let { bmp -> builder.setLargeIcon(bmp) }
        }

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun notifyCompleted(item: DownloadItem, folderLabel: String? = null) {
        val openIntent = PendingIntent.getActivity(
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
            .joinToString(" • ")

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Downloaded: ${item.title}")
            .setContentText(subtitle)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(openIntent)
            .setGroup(GROUP_KEY)

        item.thumbnailUrl?.let { url ->
            thumbCache[url]?.let { bmp -> builder.setLargeIcon(bmp) }
        }

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun notifyFailed(item: DownloadItem, reason: String) {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Failed: ${item.title}")
            .setContentText(reason)
            .setAutoCancel(true)
            .setOngoing(false)
            .setGroup(GROUP_KEY)

        runCatching {
            manager.notify(notificationId(item.id), builder.build())
        }
    }

    fun cancelNotification(downloadId: Long) {
        manager.cancel(notificationId(downloadId))
    }

    fun preloadThumbnail(url: String?) {
        if (url.isNullOrBlank() || thumbCache.containsKey(url)) return
        runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                doInput = true
            }
            conn.connect()
            conn.inputStream.use { stream ->
                BitmapFactory.decodeStream(stream)?.let { bmp ->
                    val scaled = Bitmap.createScaledBitmap(bmp, 256, 256, true)
                    thumbCache[url] = scaled
                }
            }
            conn.disconnect()
        }
    }

    private fun notificationId(downloadId: Long): Int = (10_000 + (downloadId % 50_000)).toInt()

    companion object {
        const val CHANNEL_ID = "linkdrop_downloads"
        const val SUMMARY_NOTIFICATION_ID = 1001
        private const val GROUP_KEY = "com.linkdrop.DOWNLOADS"
    }
}
