package com.linkdrop.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object AppUpdateInstaller {

    private const val UPDATES_DIR = "updates"

    fun getUpdateApkFile(context: Context, tagName: String): File {
        val safeTag = UrlParser.sanitizeFileName(tagName, 32).replace(' ', '_')
        return File(File(context.cacheDir, UPDATES_DIR), "LinkDrop-$safeTag.apk")
    }

    fun cleanupOldUpdateApks(context: Context) {
        runCatching {
            val dir = File(context.cacheDir, UPDATES_DIR)
            if (dir.exists()) dir.deleteRecursively()
        }
    }

    /**
     * Launches Android's system package installer for [apkFile].
     * Returns true if the installer intent was launched, false if user must first grant
     * "Install unknown apps" permission for LinkDrop (settings screen is opened automatically).
     */
    fun launchInstaller(context: Context, apkFile: File): Boolean {
        if (!apkFile.exists()) {
            Toast.makeText(context, "Update file not found. Download again.", Toast.LENGTH_SHORT).show()
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(
                context,
                "Allow LinkDrop to install updates, then tap Install again.",
                Toast.LENGTH_LONG
            ).show()
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return false
        }

        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            true
        }.onFailure {
            Toast.makeText(context, "Could not launch installer.", Toast.LENGTH_SHORT).show()
        }.getOrDefault(false)
    }
}
