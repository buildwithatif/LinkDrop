package com.linkdrop.app.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import com.linkdrop.app.domain.model.MediaKind
import java.io.File

object FileActions {

    data class SavedMedia(
        val uriOrPath: String,
        val folderLabel: String,
        val sizeBytes: Long
    )

    /**
     * Always writable by native Python / yt-dlp / FFmpeg / aria2c on Android 10-16
     * without hitting Scoped Storage EPERM errors.
     */
    fun getStagingDirectory(context: Context, downloadId: Long): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val dir = File(base, "staging/$downloadId")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun cleanupStagingDirectory(context: Context, downloadId: Long) {
        runCatching {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
            val dir = File(base, "staging/$downloadId")
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    fun cleanupAllOrphanedStaging(context: Context, maxAgeMs: Long = 24L * 60L * 60L * 1000L) {
        runCatching {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
            val stagingRoot = File(base, "staging")
            if (!stagingRoot.exists()) return
            val cutoff = System.currentTimeMillis() - maxAgeMs
            stagingRoot.listFiles()?.forEach { child ->
                if (child.isDirectory && child.lastModified() < cutoff) {
                    child.deleteRecursively()
                }
            }
        }
    }

    fun mediaExists(context: Context, pathOrUri: String?): Boolean {
        if (pathOrUri.isNullOrBlank()) return false
        return runCatching {
            if (pathOrUri.startsWith("content://")) {
                context.contentResolver.query(
                    Uri.parse(pathOrUri),
                    arrayOf(MediaStore.MediaColumns._ID),
                    null,
                    null,
                    null
                )?.use { it.moveToFirst() } ?: false
            } else {
                File(pathOrUri).exists()
            }
        }.getOrDefault(false)
    }

    fun folderDisplayLabel(mediaKind: MediaKind, useSmartFolders: Boolean): String {
        return when {
            !useSmartFolders -> "Downloads/LinkDrop"
            mediaKind == MediaKind.AUDIO -> "Music/LinkDrop"
            else -> "Movies/LinkDrop"
        }
    }

    /**
     * Publishes a staged file into MediaStore so Samsung Gallery / Samsung Music / Files
     * see it immediately under Movies/LinkDrop, Music/LinkDrop, or Download/LinkDrop.
     */
    fun publishToMediaStore(
        context: Context,
        stagedFile: File,
        mediaKind: MediaKind,
        useSmartFolders: Boolean
    ): SavedMedia {
        val size = stagedFile.length()
        val mime = guessMimeType(stagedFile.name)
        val displayName = stagedFile.name
        val folderLabel = folderDisplayLabel(mediaKind, useSmartFolders)
        val relativePath = when {
            !useSmartFolders -> "${Environment.DIRECTORY_DOWNLOADS}/LinkDrop"
            mediaKind == MediaKind.AUDIO -> "${Environment.DIRECTORY_MUSIC}/LinkDrop"
            else -> "${Environment.DIRECTORY_MOVIES}/LinkDrop"
        }

        val collection: Uri = when {
            !useSmartFolders && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            mediaKind == MediaKind.AUDIO ->
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else ->
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        }

        val insertedUri = runCatching { resolver.insert(collection, values) }.getOrNull()
        if (insertedUri != null) {
            val copyResult = runCatching {
                resolver.openOutputStream(insertedUri)?.use { out ->
                    stagedFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 64 * 1024)
                    }
                    out.flush()
                } ?: throw IllegalStateException("MediaStore output stream was null")
            }

            if (copyResult.isSuccess) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val doneValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    runCatching { resolver.update(insertedUri, doneValues, null, null) }
                }
                runCatching { stagedFile.delete() }
                return SavedMedia(
                    uriOrPath = insertedUri.toString(),
                    folderLabel = folderLabel,
                    sizeBytes = size
                )
            } else {
                runCatching { resolver.delete(insertedUri, null, null) }
            }
        }

        // Legacy fallback if MediaStore insert fails unexpectedly
        scanMediaFile(context, stagedFile)
        return SavedMedia(
            uriOrPath = stagedFile.absolutePath,
            folderLabel = "App Storage",
            sizeBytes = size
        )
    }

    fun scanMediaFile(context: Context, file: File) {
        if (!file.exists()) return
        val mime = guessMimeType(file.name)
        MediaScannerConnection.scanFile(
            context.applicationContext,
            arrayOf(file.absolutePath),
            arrayOf(mime),
            null
        )
    }

    fun guessMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mapped = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        return mapped ?: when (ext) {
            "mp4", "mkv", "webm", "mov" -> "video/$ext"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "opus", "ogg" -> "audio/ogg"
            else -> "*/*"
        }
    }

    private fun resolveUriAndMime(context: Context, pathOrUri: String): Pair<Uri, String>? {
        return if (pathOrUri.startsWith("content://")) {
            val uri = Uri.parse(pathOrUri)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            uri to mime
        } else {
            val file = File(pathOrUri)
            if (!file.exists()) return null
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            uri to guessMimeType(file.name)
        }
    }

    fun openFile(context: Context, path: String?) {
        if (path.isNullOrBlank()) {
            Toast.makeText(context, "File not found", Toast.LENGTH_SHORT).show()
            return
        }
        val resolved = runCatching { resolveUriAndMime(context, path) }.getOrNull()
        if (resolved == null) {
            Toast.makeText(context, "File was moved or deleted", Toast.LENGTH_SHORT).show()
            return
        }
        val (uri, mime) = resolved
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open with"))
        }.onFailure {
            Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareFile(context: Context, path: String?) {
        if (path.isNullOrBlank()) {
            Toast.makeText(context, "File not found", Toast.LENGTH_SHORT).show()
            return
        }
        val resolved = runCatching { resolveUriAndMime(context, path) }.getOrNull()
        if (resolved == null) {
            Toast.makeText(context, "File was moved or deleted", Toast.LENGTH_SHORT).show()
            return
        }
        val (uri, mime) = resolved
        runCatching {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, "Share media").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            )
        }.onFailure {
            Toast.makeText(context, "Unable to share file", Toast.LENGTH_SHORT).show()
        }
    }

    fun deleteFileQuietly(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            if (path.startsWith("content://")) {
                context.contentResolver.delete(Uri.parse(path), null, null) > 0
            } else {
                val file = File(path)
                if (file.exists()) file.delete() else true
            }
        }.getOrDefault(false)
    }
}
