package com.linkdrop.app.util

import com.linkdrop.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val apkSizeBytes: Long = 0L,
    val releaseNotes: String = ""
)

sealed interface UpdateCheckResult {
    data class Available(val info: AppReleaseInfo) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

@Serializable
private data class GitHubAsset(
    val name: String = "",
    val size: Long = 0L,
    val browser_download_url: String = ""
)

@Serializable
private data class GitHubReleaseResponse(
    val tag_name: String = "",
    val html_url: String = "",
    val body: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

class AppUpdateChecker(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestReleaseDetailed(): UpdateCheckResult = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LinkDrop/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val msg = when (resp.code) {
                        403, 429 -> "GitHub rate limit hit. Try again in a minute."
                        404 -> "No published release found."
                        else -> "GitHub returned HTTP ${resp.code}."
                    }
                    return@withContext UpdateCheckResult.Error(msg)
                }
                val body = resp.body?.string()
                    ?: return@withContext UpdateCheckResult.Error("Empty response from GitHub.")
                val parsed = json.decodeFromString(GitHubReleaseResponse.serializer(), body)
                val cleanRemote = parsed.tag_name.trim().removePrefix("v").removePrefix("V")
                if (cleanRemote.isBlank()) {
                    return@withContext UpdateCheckResult.Error("Invalid release tag from GitHub.")
                }
                if (!isNewerVersion(cleanRemote, BuildConfig.VERSION_NAME)) {
                    return@withContext UpdateCheckResult.UpToDate
                }

                val apkAsset = parsed.assets
                    .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }

                UpdateCheckResult.Available(
                    AppReleaseInfo(
                        tagName = parsed.tag_name,
                        versionName = cleanRemote,
                        releaseUrl = parsed.html_url,
                        apkDownloadUrl = apkAsset?.browser_download_url?.takeIf { it.isNotBlank() },
                        apkSizeBytes = apkAsset?.size ?: 0L,
                        releaseNotes = cleanReleaseNotes(parsed.body)
                    )
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            val msg = when {
                e.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                    "No internet connection."
                e.message?.contains("timeout", ignoreCase = true) == true ->
                    "Timed out checking GitHub Releases."
                else -> e.localizedMessage ?: "Could not check for updates."
            }
            UpdateCheckResult.Error(msg)
        }
    }

    suspend fun downloadApk(
        url: String,
        destFile: File,
        expectedSizeBytes: Long = 0L,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            destFile.parentFile?.mkdirs()
            val tmpFile = File(destFile.parentFile, "${destFile.name}.part")
            if (tmpFile.exists()) tmpFile.delete()

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "LinkDrop/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download failed (HTTP ${resp.code})."))
                }
                val body = resp.body
                    ?: return@withContext Result.failure(IllegalStateException("Empty APK response."))
                val total = body.contentLength().takeIf { it > 0L } ?: expectedSizeBytes
                var downloaded = 0L
                var lastEmit = 0L

                body.byteStream().use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                                onProgress(downloaded, total, pct)
                            }
                        }
                        output.flush()
                    }
                }

                if (tmpFile.length() < 100_000L) {
                    tmpFile.delete()
                    return@withContext Result.failure(IllegalStateException("Downloaded APK appears incomplete."))
                }

                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
                onProgress(destFile.length(), destFile.length(), 1f)
                Result.success(destFile)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = remote.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val cParts = current.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    internal fun cleanReleaseNotes(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.lineSequence()
            .filterNot { it.trimStart().startsWith("**SHA-256**") }
            .map { line ->
                line.trim()
                    .replace(Regex("^#{1,6}\\s+"), "")
                    .replace("**", "")
                    .replace("`", "")
                    .replace(Regex("^[-*]\\s+"), "• ")
            }
            .joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/buildwithatif/LinkDrop/releases/latest"
    }
}
