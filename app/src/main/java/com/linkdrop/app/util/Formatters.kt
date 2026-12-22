package com.linkdrop.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {
    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%d:%02d", m, s)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt()
            .coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            String.format(Locale.US, "%d B", bytes)
        } else {
            String.format(Locale.US, "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatEta(seconds: Long): String {
        if (seconds < 0L) return ""
        if (seconds == 0L) return "Almost done"
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> String.format(Locale.US, "%dh %dm", h, m)
            m > 0 -> String.format(Locale.US, "%dm %ds", m, s)
            else -> String.format(Locale.US, "%ds", s)
        }
    }

    fun formatSpeed(bytesPerSec: Double): String {
        if (bytesPerSec <= 0.0) return ""
        return "${formatBytes(bytesPerSec.toLong())}/s"
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "Never"
        val fmt = SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault())
        return fmt.format(Date(millis))
    }

    fun humanReadableError(raw: String?): String {
        if (raw.isNullOrBlank()) return "Download failed. Please try again."
        val lower = raw.lowercase()
        return when {
            lower.contains("unable to resolve host") || lower.contains("no address associated") ->
                "No internet connection or domain could not be reached."
            lower.contains("timeout") || lower.contains("timed out") ->
                "Connection timed out. Check your network and retry."
            lower.contains("login") || lower.contains("sign in") || lower.contains("private") ->
                "This post appears to be private or requires sign-in."
            lower.contains("http error 403") || lower.contains("forbidden") ->
                "Access denied (403). Try updating yt-dlp in Settings."
            lower.contains("http error 404") || lower.contains("not found") ->
                "Media not found (404). The link may have expired or been removed."
            lower.contains("http error 429") || lower.contains("too many requests") ->
                "Rate limited by the platform. Wait a moment and retry."
            lower.contains("unsupported url") ->
                "This URL is not directly supported yet."
            lower.contains("space") || lower.contains("enospc") ->
                "Not enough storage space left on your device."
            else -> raw.lineSequence().firstOrNull { it.isNotBlank() }?.take(180)
                ?: "Download failed. Please try again."
        }
    }
}
