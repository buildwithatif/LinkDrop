package com.linkdrop.app.domain.extractor

import com.linkdrop.app.LinkDropApplication
import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoFormat
import kotlin.math.max

class YtDlpExtractorClient(private val app: LinkDropApplication? = null) {

    suspend fun extract(
        url: String,
        platform: SourcePlatform,
        includePlaylists: Boolean
    ): MediaMetadata {
        if (app != null && !app.awaitYoutubeDlReady()) {
            throw IllegalStateException(app.engineInitError ?: "yt-dlp engine is still initializing.")
        }

        val request = YoutubeDLRequest(url).apply {
            if (!includePlaylists) {
                addOption("--no-playlist")
            }
            addOption("--no-mtime")
            addOption("--no-update")
            // Do NOT override --user-agent or add --sleep-requests 1:
            // native yt-dlp extractor headers are required for YouTube (tv_samsung/visionos) & Instagram.
        }

        val info = YoutubeDL.getInstance().getInfo(request)
        val rawFormats = info.formats.orEmpty()

        val title = info.title?.takeIf { it.isNotBlank() } ?: "${platform.displayName} media"
        val uploader = info.uploader
        val thumbnailUrl = info.thumbnail
        val duration = max(0L, info.duration.toLong())

        val formats = buildFormatOptions(rawFormats, duration)
        if (formats.none { it.kind == MediaKind.VIDEO } && rawFormats.isEmpty()) {
            throw IllegalStateException("No downloadable formats returned by yt-dlp.")
        }

        return MediaMetadata(
            originalUrl = url,
            cleanedUrl = url,
            title = title,
            uploader = uploader,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = duration,
            platform = platform,
            extractionTier = ExtractionTier.YT_DLP,
            formats = formats
        )
    }

    private fun buildFormatOptions(
        rawFormats: List<VideoFormat>,
        durationSeconds: Long
    ): List<MediaFormatOption> {
        val list = mutableListOf<MediaFormatOption>()

        val bestAudio = rawFormats
            .filter { it.vcodec == "none" && it.acodec != "none" }
            .maxByOrNull { it.tbr }
        val audioSize = bestAudio?.let {
            if (it.fileSize > 0L) it.fileSize
            else if (it.fileSizeApproximate > 0L) it.fileSizeApproximate
            else if (durationSeconds > 0L && it.abr > 0) (it.abr * 1000L / 8L) * durationSeconds
            else null
        }

        list += MediaFormatOption(
            id = "audio_m4a_best",
            label = "M4A Best",
            subLabel = "Audio",
            kind = MediaKind.AUDIO,
            extension = "m4a",
            fileSizeBytes = audioSize,
            ytDlpFormatSelector = "bestaudio[ext=m4a]/bestaudio/best",
            directUrl = bestAudio?.url?.takeIf {
                it.startsWith("http") && (bestAudio.ext.equals("m4a", ignoreCase = true) || it.contains(".m4a"))
            }
        )
        list += MediaFormatOption(
            id = "audio_mp3_320",
            label = "MP3 320k",
            subLabel = "FFmpeg",
            kind = MediaKind.AUDIO,
            extension = "mp3",
            fileSizeBytes = if (durationSeconds > 0L) (320_000L / 8L) * durationSeconds else audioSize,
            ytDlpFormatSelector = "bestaudio/best"
        )

        val videoFormats = rawFormats.filter { it.height > 0 && it.vcodec != "none" }
        data class Bucket(val id: String, val label: String, val range: IntRange, val fallbackSelector: String)

        val buckets = listOf(
            Bucket("v_360", "360p", 0..399, "bestvideo[height<=360][ext=mp4]+bestaudio[ext=m4a]/best[height<=360]/best"),
            Bucket("v_480", "480p", 400..599, "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480]/best"),
            Bucket("v_720", "720p", 600..899, "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best"),
            Bucket("v_1080", "1080p", 900..1299, "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080]/best"),
            Bucket("v_best", "1440p/4K", 1300..10000, "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best")
        )

        var addedVideo = false
        for (bucket in buckets) {
            val candidates = videoFormats.filter { it.height in bucket.range }
            if (candidates.isEmpty()) continue
            val chosen = candidates
                .sortedWith(
                    compareByDescending<VideoFormat> { it.ext.equals("mp4", true) }
                        .thenByDescending { it.acodec != "none" }
                        .thenByDescending { it.height }
                        .thenByDescending { it.tbr }
                )
                .first()

            val vSize = when {
                chosen.fileSize > 0L -> chosen.fileSize
                chosen.fileSizeApproximate > 0L -> chosen.fileSizeApproximate
                durationSeconds > 0L && chosen.tbr > 0 -> (chosen.tbr * 1000L / 8L) * durationSeconds
                else -> null
            }
            val approxTotal = vSize?.let { vs ->
                if (chosen.acodec == "none" && audioSize != null) vs + audioSize else vs
            }

            val isProgressive = chosen.acodec != "none" && chosen.vcodec != "none"
            val selector = if (!chosen.formatId.isNullOrBlank()) {
                if (chosen.acodec == "none") {
                    "${chosen.formatId}+bestaudio[ext=m4a]/bestvideo[ext=mp4]+bestaudio[ext=m4a]/best"
                } else {
                    "${chosen.formatId}/bestvideo[ext=mp4]+bestaudio[ext=m4a]/best"
                }
            } else {
                bucket.fallbackSelector
            }

            list += MediaFormatOption(
                id = bucket.id,
                label = bucket.label,
                subLabel = if (isProgressive) "MP4 • Direct" else "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                height = chosen.height,
                fileSizeBytes = approxTotal,
                ytDlpFormatSelector = selector,
                directUrl = if (isProgressive && chosen.url?.startsWith("http") == true) chosen.url else null,
                isBestDefault = bucket.id == "v_1080"
            )
            addedVideo = true
        }

        if (!addedVideo && rawFormats.isNotEmpty()) {
            val best = rawFormats.maxByOrNull { it.height.coerceAtLeast(0) * 1000L + it.tbr }
            val isDirect = best != null && best.acodec != "none" && best.vcodec != "none" && best.url?.startsWith("http") == true
            list += MediaFormatOption(
                id = "v_best",
                label = "Best MP4",
                subLabel = if (isDirect) "MP4 • Direct" else "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                fileSizeBytes = best?.let { it.fileSize.takeIf { s -> s > 0 } ?: it.fileSizeApproximate.takeIf { s -> s > 0 } },
                ytDlpFormatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best",
                directUrl = if (isDirect) best?.url else null,
                isBestDefault = true
            )
        }

        return list
    }
}
