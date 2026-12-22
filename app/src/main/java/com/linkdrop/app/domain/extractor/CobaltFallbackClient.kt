package com.linkdrop.app.domain.extractor

import com.linkdrop.app.domain.model.ExtractionTier
import com.linkdrop.app.domain.model.MediaFormatOption
import com.linkdrop.app.domain.model.MediaKind
import com.linkdrop.app.domain.model.MediaMetadata
import com.linkdrop.app.domain.model.SourcePlatform
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
private data class CobaltRequest(
    val url: String,
    val videoQuality: String = "1080",
    val downloadMode: String = "auto"
)

@Serializable
private data class CobaltPickerItem(
    val type: String? = null,
    val url: String,
    val thumb: String? = null
)

@Serializable
private data class CobaltResponse(
    val status: String,
    val url: String? = null,
    val filename: String? = null,
    val picker: List<CobaltPickerItem>? = null,
    val error: CobaltError? = null
)

@Serializable
private data class CobaltError(
    val code: String? = null
)

class CobaltFallbackClient(
    private val client: OkHttpClient = OkHttpNewPipeDownloader.defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun extract(
        targetUrl: String,
        platform: SourcePlatform,
        apiBaseUrl: String,
        apiKey: String,
        preferredQuality: String = "1080"
    ): MediaMetadata? {
        val endpoint = normalizeEndpoint(apiBaseUrl) ?: return null

        val videoResponse = callCobalt(
            endpoint = endpoint,
            apiKey = apiKey,
            payload = CobaltRequest(
                url = targetUrl,
                videoQuality = preferredQuality,
                downloadMode = "auto"
            )
        ) ?: return null

        val formats = mutableListOf<MediaFormatOption>()
        var thumb: String? = null
        var title = videoResponse.filename?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: "${platform.displayName} media"

        when (videoResponse.status.lowercase()) {
            "tunnel", "redirect" -> {
                val direct = videoResponse.url ?: return null
                formats += MediaFormatOption(
                    id = "cobalt_video",
                    label = "${if (preferredQuality == "max") "Best" else "${preferredQuality}p"} MP4",
                    subLabel = "Cobalt",
                    kind = MediaKind.VIDEO,
                    extension = "mp4",
                    directUrl = direct,
                    isBestDefault = true
                )
            }

            "picker" -> {
                val items = videoResponse.picker.orEmpty()
                if (items.isEmpty()) return null
                thumb = items.firstOrNull { !it.thumb.isNullOrBlank() }?.thumb
                items.forEachIndexed { index, item ->
                    val isAudio = item.type.equals("audio", ignoreCase = true)
                    formats += MediaFormatOption(
                        id = "cobalt_picker_$index",
                        label = if (isAudio) "Audio ${index + 1}" else "Clip ${index + 1} (${item.type ?: "MP4"})",
                        subLabel = "Cobalt",
                        kind = if (isAudio) MediaKind.AUDIO else MediaKind.VIDEO,
                        extension = if (isAudio) "mp3" else "mp4",
                        directUrl = item.url,
                        isBestDefault = index == 0
                    )
                }
            }

            else -> return null
        }

        // Also offer audio mode via Cobalt
        runCatching {
            callCobalt(
                endpoint = endpoint,
                apiKey = apiKey,
                payload = CobaltRequest(
                    url = targetUrl,
                    videoQuality = preferredQuality,
                    downloadMode = "audio"
                )
            )
        }.getOrNull()?.let { audioResp ->
            if ((audioResp.status.equals("tunnel", true) || audioResp.status.equals("redirect", true)) &&
                !audioResp.url.isNullOrBlank()
            ) {
                formats.add(
                    0,
                    MediaFormatOption(
                        id = "cobalt_audio",
                        label = "MP3 (320k)",
                        subLabel = "Audio",
                        kind = MediaKind.AUDIO,
                        extension = "mp3",
                        directUrl = audioResp.url
                    )
                )
            }
        }

        if (formats.isEmpty()) return null

        return MediaMetadata(
            originalUrl = targetUrl,
            cleanedUrl = targetUrl,
            title = title,
            thumbnailUrl = thumb,
            platform = platform,
            extractionTier = ExtractionTier.COBALT_API,
            formats = formats
        )
    }

    private fun callCobalt(
        endpoint: String,
        apiKey: String,
        payload: CobaltRequest
    ): CobaltResponse? {
        val bodyJson = json.encodeToString(CobaltRequest.serializer(), payload)
        val reqBuilder = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))

        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Api-Key ${apiKey.trim()}")
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val raw = resp.body?.string() ?: return null
            return runCatching {
                json.decodeFromString(CobaltResponse.serializer(), raw)
            }.getOrNull()
        }
    }

    private fun normalizeEndpoint(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("https://") && !trimmed.startsWith("http://")) return null
        return trimmed
    }
}
