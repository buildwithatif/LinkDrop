package com.linkdrop.app.util

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object FileActions {
    fun getDownloadDirectory(
        mediaKind: com.linkdrop.app.domain.model.MediaKind = com.linkdrop.app.domain.model.MediaKind.VIDEO,
        useSmartFolders: Boolean = false
    ): File {
        val baseType = if (useSmartFolders) {
            if (mediaKind == com.linkdrop.app.domain.model.MediaKind.AUDIO) {
                Environment.DIRECTORY_MUSIC
            } else {
                Environment.DIRECTORY_MOVIES
            }
        } else {
            Environment.DIRECTORY_DOWNLOADS
        }
        val dir = File(
            Environment.getExternalStoragePublicDirectory(baseType),
            "LinkDrop"
        )
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun folderDisplayLabel(
        mediaKind: com.linkdrop.app.domain.model.MediaKind,
        useSmartFolders: Boolean
    ): String {
        return when {
            !useSmartFolders -> "Downloads/LinkDrop"
            mediaKind == com.linkdrop.app.domain.model.MediaKind.AUDIO -> "Music/LinkDrop"
            else -> "Movies/LinkDrop"
        }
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

    private fun getShareUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun openFile(context: Context, path: String?) {
        if (path.isNullOrBlank()) {
            Toast.makeText(context, "File not found", Toast.LENGTH_SHORT).show()
            return
        }
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(context, "File was moved or deleted", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = getShareUri(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, guessMimeType(file.name))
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
        val file = File(path)
        if (!file.exists()) {
            Toast.makeText(context, "File was moved or deleted", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val uri = getShareUri(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = guessMimeType(file.name)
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

    fun deleteFileQuietly(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return runCatching {
            val file = File(path)
            if (file.exists()) file.delete() else true
        }.getOrDefault(false)
    }
}
