package com.aether.player.core.util

import android.os.Environment
import com.aether.player.core.model.DiscoveredSubtitle
import java.io.File

/**
 * Automatically discovers `.srt`, `.ass`, `.ssa`, `.vtt`, and `.sub` subtitle files
 * across the video's folder, parent folder, `Subs/`, `Subtitles/`, and `Download/`,
 * ranking filename matches first.
 */
object SubtitleDiscovery {

    val supportedExtensions = setOf("srt", "ass", "ssa", "vtt", "sub")
    private val subDirs = listOf("Subtitles", "Subs", "subtitles", "subs")

    fun isSupportedSubtitleName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in supportedExtensions
    }

    fun discoverForVideo(videoFilePath: String): List<DiscoveredSubtitle> {
        val videoFile = if (videoFilePath.isNotBlank()) File(videoFilePath) else null
        val parent = videoFile?.parentFile
        val baseName = videoFile?.nameWithoutExtension?.lowercase().orEmpty()
        val matchPrefix = if (baseName.length >= 6) baseName.take(baseName.length.coerceAtMost(18)) else baseName

        val results = ArrayList<Pair<Int, DiscoveredSubtitle>>()
        val seen = HashSet<String>()

        fun rankFor(file: File, dirPriority: Int): Int {
            val nameLower = file.nameWithoutExtension.lowercase()
            return when {
                baseName.isNotEmpty() && nameLower == baseName -> 0
                baseName.isNotEmpty() && (nameLower.startsWith("$baseName.") || nameLower.startsWith("${baseName}_") || nameLower.startsWith("$baseName-")) -> 1
                matchPrefix.length >= 5 && nameLower.contains(matchPrefix) -> 2
                else -> 3 + dirPriority
            }
        }

        fun scanDir(dir: File?, sourceLabel: String, dirPriority: Int, includeUnmatched: Boolean) {
            if (dir == null || !dir.isDirectory) return
            val files = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in files) {
                if (!f.isFile || !f.canRead()) continue
                val ext = f.extension.lowercase()
                if (ext !in supportedExtensions) continue
                val rank = rankFor(f, dirPriority)
                if (!includeUnmatched && rank >= 3) continue
                val dedupKey = runCatching { f.canonicalPath.lowercase() }.getOrDefault(f.absolutePath.lowercase())
                if (seen.add(dedupKey)) {
                    results.add(
                        rank to DiscoveredSubtitle(
                            filePath = f.absolutePath,
                            displayName = f.name,
                            sourceLabel = sourceLabel,
                        ),
                    )
                }
            }
        }

        if (parent != null) {
            scanDir(parent, "Same Folder", 0, includeUnmatched = true)
            for (subName in subDirs) {
                scanDir(File(parent, subName), "$subName/", 0, includeUnmatched = true)
            }
            val grandParent = parent.parentFile
            if (grandParent != null && grandParent.isDirectory && grandParent.absolutePath != "/") {
                scanDir(grandParent, "Parent Folder", 1, includeUnmatched = false)
                for (subName in subDirs) {
                    scanDir(File(grandParent, subName), "Parent/$subName/", 1, includeUnmatched = false)
                }
            }
        }

        runCatching {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            scanDir(downloads, "Download/", 2, includeUnmatched = true)
            for (subName in subDirs) {
                scanDir(File(downloads, subName), "Download/$subName/", 2, includeUnmatched = true)
            }
        }

        return results
            .sortedWith(compareBy<Pair<Int, DiscoveredSubtitle>> { it.first }.thenBy { it.second.displayName.lowercase() })
            .take(60)
            .map { it.second }
    }
}
