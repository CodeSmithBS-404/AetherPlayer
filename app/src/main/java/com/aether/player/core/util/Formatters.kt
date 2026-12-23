package com.aether.player.core.util

import java.util.Locale

object Formatters {

    fun formatDurationMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
        return formatDurationSeconds(totalSeconds.toDouble())
    }

    fun formatDurationSeconds(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0.0) return "0:00"
        val total = seconds.toLong()
        val hrs = total / 3600L
        val mins = (total % 3600L) / 60L
        val secs = total % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun resolutionBadge(width: Int, height: Int): String? = when {
        width >= 7600 || height >= 4200 -> "8K"
        width >= 3800 || height >= 2100 -> "4K"
        width >= 2500 || height >= 1400 -> "1440p"
        width >= 1900 || height >= 1060 -> "1080p"
        width >= 1260 || height >= 700 -> "720p"
        width > 0 && height > 0 -> "${minOf(width, height)}p"
        else -> null
    }
}
