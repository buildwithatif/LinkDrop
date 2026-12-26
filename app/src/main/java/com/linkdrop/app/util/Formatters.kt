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

    fun extractPrimaryErrorLine(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .toList()
        // Never let WARNING: lines hide the actual ERROR: line
        return lines.lastOrNull { it.startsWith("ERROR:", ignoreCase = true) }
            ?: lines.lastOrNull { !it.startsWith("WARNING:", ignoreCase = true) && !it.startsWith("[debug]", ignoreCase = true) }
            ?: lines.lastOrNull()
            ?: ""
    }

    fun isOutdatedEngineError(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val lower = raw.lowercase()
        return lower.contains("older than 90 days") ||
            lower.contains("confirm you are on the latest version") ||
            lower.contains("no supported javascript runtime") ||
            lower.contains("unable to extract") ||
            lower.contains("requested format is not available") ||
            lower.contains("http error 403")
    }

    fun isInstagramLoginWall(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val lower = raw.lowercase()
        return lower.contains("instagram") && (
            lower.contains("empty media response") ||
                lower.contains("login required") ||
                lower.contains("rate-limit") ||
                lower.contains("use --cookies") ||
                lower.contains("login page")
            )
    }

    fun humanReadableError(raw: String?): String {
        if (raw.isNullOrBlank()) return "Download failed. Please try again."
        val primary = extractPrimaryErrorLine(raw)
        val lower = primary.lowercase().ifBlank { raw.lowercase() }
        val fullLower = raw.lowercase()

        return when {
            lower.contains("unable to resolve host") || lower.contains("no address associated") ->
                "No internet connection or domain could not be reached."
            lower.contains("timeout") || lower.contains("timed out") ->
                "Timed out waiting for a response. Retry or check your network."
            isInstagramLoginWall(raw) ->
                "Instagram restricted anonymous access for this Reel (private/age-gated/rate-limited). Try again later or add an optional Cobalt endpoint in Settings."
            lower.contains("not a bot") || fullLower.contains("not a bot") ->
                "YouTube triggered a bot check on your IP. Try switching network (Wi-Fi / 5G) or updating yt-dlp."
            lower.contains("requested format is not available") ->
                "That quality isn't available for this video. Update yt-dlp or try a lower tier."
            lower.contains("login") || lower.contains("sign in") || lower.contains("private") ->
                "This post is private or requires sign-in (LinkDrop is zero-login)."
            lower.contains("aria2c exited") || fullLower.contains("cert.pem") ->
                "aria2c failed (SSL/network). Disable aria2c in Settings to use native -N 8."
            lower.contains("http error 403") || lower.contains("forbidden") ->
                "Access denied (403). Update yt-dlp in Settings and retry."
            lower.contains("http error 404") || lower.contains("not found") ->
                "Media not found (404). The link may have expired or been removed."
            lower.contains("http error 429") || lower.contains("too many requests") ->
                "Rate limited by the platform. Wait a minute and retry."
            lower.contains("unsupported url") ->
                "This URL isn't supported yet."
            lower.contains("space") || lower.contains("enospc") ->
                "Not enough storage space on your device."
            primary.isNotBlank() ->
                primary.removePrefix("ERROR:").trim().take(200)
            else -> "Download failed. Please try again."
        }
    }
}
