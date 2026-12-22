package com.linkdrop.app.domain.extractor

import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.PlaylistEntry
import com.linkdrop.app.domain.model.SourcePlatform
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.VideoStream
import kotlin.math.max

class NewPipeExtractorClient {

    fun canHandle(platform: SourcePlatform): Boolean {
        return platform == SourcePlatform.YOUTUBE || platform == SourcePlatform.SOUNDCLOUD
    }

    fun isLikelyPlaylistUrl(url: String): Boolean {
        val lower = url.lowercase()
        return (lower.contains("youtube.com/playlist") && lower.contains("list=")) ||
            (lower.contains("list=") && !lower.contains("watch?v=") && !lower.contains("youtu.be/")) ||
            lower.contains("soundcloud.com/") && lower.contains("/sets/")
    }

    fun extractPlaylist(url: String, platform: SourcePlatform): MediaMetadata {
        val service = when (platform) {
            SourcePlatform.YOUTUBE -> ServiceList.YouTube
            SourcePlatform.SOUNDCLOUD -> ServiceList.SoundCloud
            else -> NewPipe.getServiceByUrl(url)
        }
        val extractor = service.getPlaylistExtractor(url)
        extractor.fetchPage()

        val title = extractor.name?.takeIf { it.isNotBlank() } ?: "Playlist"
        val uploader = runCatching { extractor.uploaderName }.getOrNull()
        val thumb = runCatching {
            extractor.thumbnails.maxByOrNull { it.width * it.height }?.url
        }.getOrNull()

        val entries = extractor.initialPage.items
            .filterIsInstance<StreamInfoItem>()
            .take(50)
            .mapIndexed { idx, item ->
                val itemThumb = runCatching {
                    item.thumbnails.maxByOrNull { it.width * it.height }?.url
                }.getOrNull()
                PlaylistEntry(
                    id = "${idx}_${item.url.hashCode()}",
                    url = item.url,
                    title = item.name?.takeIf { it.isNotBlank() } ?: "Track ${idx + 1}",
                    durationSeconds = max(0L, item.duration),
                    thumbnailUrl = itemThumb
                )
            }

        if (entries.isEmpty()) {
            throw IllegalStateException("Playlist appears empty or unavailable.")
        }

        val formats = listOf(
            MediaFormatOption(
                id = "pl_1080",
                label = "1080p",
                subLabel = "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                height = 1080,
                ytDlpFormatSelector = "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080]/best",
                isBestDefault = true
            ),
            MediaFormatOption(
                id = "pl_720",
                label = "720p",
                subLabel = "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                height = 720,
                ytDlpFormatSelector = "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best"
            ),
            MediaFormatOption(
                id = "pl_480",
                label = "480p",
                subLabel = "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                height = 480,
                ytDlpFormatSelector = "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480]/best"
            ),
            MediaFormatOption(
                id = "pl_mp3",
                label = "MP3 320k",
                subLabel = "Audio",
                kind = MediaKind.AUDIO,
                extension = "mp3",
                ytDlpFormatSelector = "bestaudio/best"
            ),
            MediaFormatOption(
                id = "pl_m4a",
                label = "M4A Best",
                subLabel = "Audio",
                kind = MediaKind.AUDIO,
                extension = "m4a",
                ytDlpFormatSelector = "bestaudio[ext=m4a]/bestaudio/best"
            )
        )

        return MediaMetadata(
            originalUrl = url,
            cleanedUrl = url,
            title = title,
            uploader = uploader,
            thumbnailUrl = thumb ?: entries.firstOrNull()?.thumbnailUrl,
            durationSeconds = 0L,
            platform = platform,
            extractionTier = ExtractionTier.FAST_PATH,
            formats = formats,
            isPlaylist = true,
            playlistEntries = entries
        )
    }

    fun extract(url: String, platform: SourcePlatform): MediaMetadata {
        val service = when (platform) {
            SourcePlatform.YOUTUBE -> ServiceList.YouTube
            SourcePlatform.SOUNDCLOUD -> ServiceList.SoundCloud
            else -> NewPipe.getServiceByUrl(url)
        }

        val extractor = service.getStreamExtractor(url)
        extractor.fetchPage()

        val title = extractor.name?.takeIf { it.isNotBlank() } ?: "Untitled media"
        val uploader = runCatching { extractor.uploaderName }.getOrNull()
        val duration = runCatching { extractor.length }.getOrDefault(0L)
        val thumbnailUrl = runCatching {
            extractor.thumbnails
                .maxByOrNull { it.width * it.height }
                ?.url
        }.getOrNull()

        val audioStreams = runCatching { extractor.audioStreams }.getOrDefault(emptyList())
        val bestAudio = audioStreams.maxByOrNull { it.averageBitrate }
        val bestM4aAudio = audioStreams
            .filter { it.format?.suffix.equals("m4a", ignoreCase = true) }
            .maxByOrNull { it.averageBitrate }
            ?: bestAudio
        val estimatedAudioBytes = bestAudio?.let {
            if ((it.itagItem?.contentLength ?: -1L) > 0L) {
                it.itagItem!!.contentLength
            } else if (duration > 0L && it.averageBitrate > 0) {
                (it.averageBitrate * 1000L / 8L) * duration
            } else null
        }

        val formats = mutableListOf<MediaFormatOption>()

        formats += MediaFormatOption(
            id = "audio_m4a_best",
            label = "M4A Best",
            subLabel = "Direct",
            kind = MediaKind.AUDIO,
            extension = "m4a",
            fileSizeBytes = estimatedAudioBytes,
            ytDlpFormatSelector = "bestaudio[ext=m4a]/bestaudio/best",
            directUrl = bestM4aAudio?.content
        )
        formats += MediaFormatOption(
            id = "audio_mp3_320",
            label = "MP3 320k",
            subLabel = "FFmpeg",
            kind = MediaKind.AUDIO,
            extension = "mp3",
            fileSizeBytes = if (duration > 0L) (320_000L / 8L) * duration else estimatedAudioBytes,
            ytDlpFormatSelector = "bestaudio/best",
            directUrl = bestAudio?.content
        )

        if (platform != SourcePlatform.SOUNDCLOUD) {
            val allVideoStreams = buildList {
                addAll(runCatching { extractor.videoStreams }.getOrDefault(emptyList()))
                addAll(runCatching { extractor.videoOnlyStreams }.getOrDefault(emptyList()))
            }

            formats += buildDeduplicatedVideoTiers(allVideoStreams, duration, estimatedAudioBytes)
        }

        return MediaMetadata(
            originalUrl = url,
            cleanedUrl = url,
            title = title,
            uploader = uploader,
            thumbnailUrl = thumbnailUrl,
            durationSeconds = max(0L, duration),
            platform = platform,
            extractionTier = ExtractionTier.FAST_PATH,
            formats = formats
        )
    }

    private fun buildDeduplicatedVideoTiers(
        streams: List<VideoStream>,
        durationSeconds: Long,
        approxAudioBytes: Long?
    ): List<MediaFormatOption> {
        data class TierBucket(val id: String, val label: String, val selector: String, val range: IntRange)

        val buckets = listOf(
            TierBucket("v_360", "360p", "bestvideo[height<=360][ext=mp4]+bestaudio[ext=m4a]/best[height<=360][ext=mp4]/best[height<=360]/best", 0..399),
            TierBucket("v_480", "480p", "bestvideo[height<=480][ext=mp4]+bestaudio[ext=m4a]/best[height<=480][ext=mp4]/best[height<=480]/best", 400..599),
            TierBucket("v_720", "720p", "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720][ext=mp4]/best[height<=720]/best", 600..899),
            TierBucket("v_1080", "1080p", "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080][ext=mp4]/best[height<=1080]/best", 900..1299),
            TierBucket("v_best", "4K Best", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best", 1300..10000)
        )

        val result = mutableListOf<MediaFormatOption>()
        for (bucket in buckets) {
            val matching = streams.filter { it.height in bucket.range }
            if (matching.isEmpty()) continue
            val preferred = matching
                .sortedWith(
                    compareByDescending<VideoStream> { !it.isVideoOnly() && it.format?.suffix.equals("mp4", ignoreCase = true) }
                        .thenByDescending { it.format?.suffix.equals("mp4", ignoreCase = true) }
                        .thenByDescending { it.height }
                        .thenByDescending { it.bitrate }
                )
                .first()

            val videoBytes = preferred.itagItem?.contentLength?.takeIf { it > 0L }
                ?: if (durationSeconds > 0L && preferred.bitrate > 0) {
                    (preferred.bitrate.toLong() / 8L) * durationSeconds
                } else null

            val isProgressive = !preferred.isVideoOnly()
            val totalApprox = videoBytes?.let { v ->
                if (!isProgressive && approxAudioBytes != null) v + approxAudioBytes else v
            }

            result += MediaFormatOption(
                id = bucket.id,
                label = bucket.label,
                subLabel = if (isProgressive) "Direct" else "MP4",
                kind = MediaKind.VIDEO,
                extension = "mp4",
                height = preferred.height,
                fileSizeBytes = totalApprox,
                ytDlpFormatSelector = bucket.selector,
                directUrl = if (isProgressive) preferred.content else null,
                isBestDefault = bucket.id == "v_1080" || (bucket.id == "v_720" && isProgressive)
            )
        }

        if (result.isEmpty()) {
            result += listOf(
                MediaFormatOption(
                    id = "v_720",
                    label = "720p",
                    subLabel = "MP4",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    height = 720,
                    ytDlpFormatSelector = "bestvideo[height<=720][ext=mp4]+bestaudio[ext=m4a]/best[height<=720]/best"
                ),
                MediaFormatOption(
                    id = "v_1080",
                    label = "1080p",
                    subLabel = "MP4",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    height = 1080,
                    ytDlpFormatSelector = "bestvideo[height<=1080][ext=mp4]+bestaudio[ext=m4a]/best[height<=1080]/best",
                    isBestDefault = true
                ),
                MediaFormatOption(
                    id = "v_best",
                    label = "4K Best",
                    subLabel = "MP4",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    ytDlpFormatSelector = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/bestvideo+bestaudio/best"
                )
            )
        }

        return result
    }
}
