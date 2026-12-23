package com.aether.player.core.util

import androidx.compose.runtime.Immutable
import java.io.File

@Immutable
data class LyricLine(
    val timestampMs: Long,
    val text: String,
)

/**
 * Lightweight synced `.lrc` lyrics parser for the full-screen Audio interface.
 */
object LrcParser {

    private val timeTagRegex = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?\]""")

    fun loadForAudioFile(filePath: String): List<LyricLine> {
        if (filePath.isBlank()) return emptyList()
        val lrcFile = File(filePath.substringBeforeLast('.') + ".lrc")
        if (!lrcFile.isFile || !lrcFile.canRead()) return emptyList()
        return runCatching { parse(lrcFile.readText()) }.getOrDefault(emptyList())
    }

    fun parse(content: String): List<LyricLine> {
        val lines = ArrayList<LyricLine>()
        for (rawLine in content.lineSequence()) {
            val matches = timeTagRegex.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val lyricText = rawLine.replace(timeTagRegex, "").trim()
            if (lyricText.isEmpty()) continue
            for (m in matches) {
                val mins = m.groupValues[1].toLongOrNull() ?: 0L
                val secs = m.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = m.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                lines.add(LyricLine(timestampMs = (mins * 60L + secs) * 1000L + millis, text = lyricText))
            }
        }
        return lines.sortedBy { it.timestampMs }
    }

    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timestampMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }
}
