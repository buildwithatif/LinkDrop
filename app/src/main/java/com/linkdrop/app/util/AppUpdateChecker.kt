package com.linkdrop.app.util

import com.linkdrop.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?
)

@Serializable
private data class GitHubAsset(
    val name: String = "",
    val browser_download_url: String = ""
)

@Serializable
private data class GitHubReleaseResponse(
    val tag_name: String = "",
    val html_url: String = "",
    val assets: List<GitHubAsset> = emptyList()
)

class AppUpdateChecker(private val client: OkHttpClient) {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestRelease(): AppReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LinkDrop/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val parsed = json.decodeFromString(GitHubReleaseResponse.serializer(), body)
                val cleanRemote = parsed.tag_name.trim().removePrefix("v").removePrefix("V")
                if (cleanRemote.isBlank()) return@withContext null
                if (!isNewerVersion(cleanRemote, BuildConfig.VERSION_NAME)) return@withContext null

                val apkUrl = parsed.assets
                    .firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
                    ?.browser_download_url
                    ?.takeIf { it.isNotBlank() }

                AppReleaseInfo(
                    tagName = parsed.tag_name,
                    versionName = cleanRemote,
                    releaseUrl = parsed.html_url,
                    apkDownloadUrl = apkUrl
                )
            }
        }.getOrNull()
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

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/buildwithatif/LinkDrop/releases/latest"
    }
}
