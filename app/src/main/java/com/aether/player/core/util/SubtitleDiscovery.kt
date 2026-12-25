package com.aether.player.core.util

import com.aether.player.core.model.DiscoveredSubtitle
import java.io.File

/**
 * Automatically discovers matching `.srt`, `.ass`, `.ssa`, and `.vtt` subtitle files
 * in the video's folder or inside `Subtitles/` / `Subs/` subfolders.
 */
object SubtitleDiscovery {

    private val subExtensions = setOf("srt", "ass", "ssa", "vtt")
    private val subDirs = listOf("Subtitles", "Subs", "subtitles", "subs")

    fun discoverForVideo(videoFilePath: String): List<DiscoveredSubtitle> {
        if (videoFilePath.isBlank()) return emptyList()
        val videoFile = File(videoFilePath)
        val parent = videoFile.parentFile ?: return emptyList()
        if (!parent.isDirectory) return emptyList()

        val baseName = videoFile.nameWithoutExtension.lowercase()
        val results = ArrayList<DiscoveredSubtitle>()
        val seen = HashSet<String>()

        fun scanDir(dir: File, sourceLabel: String) {
            val files = runCatching { dir.listFiles() }.getOrNull() ?: return
            for (f in files) {
                if (!f.isFile || !f.canRead()) continue
                val ext = f.extension.lowercase()
                if (ext !in subExtensions) continue
                val nameLower = f.nameWithoutExtension.lowercase()
                val matches = nameLower == baseName ||
                    nameLower.startsWith("$baseName.") ||
                    nameLower.startsWith("${baseName}_") ||
                    nameLower.startsWith("$baseName-") ||
                    (baseName.length >= 6 && nameLower.contains(baseName.take(baseName.length.coerceAtMost(18))))
                if (matches && seen.add(f.absolutePath)) {
                    results.add(
                        DiscoveredSubtitle(
                            filePath = f.absolutePath,
                            displayName = f.name,
                            sourceLabel = sourceLabel,
                        ),
                    )
                }
            }
        }

        scanDir(parent, "Same Folder")
        for (subName in subDirs) {
            val subDir = File(parent, subName)
            if (subDir.isDirectory) scanDir(subDir, "$subName/")
        }

        // Exact matches first, then sorted alphabetically
        return results.sortedWith(
            compareByDescending<DiscoveredSubtitle> {
                it.displayName.substringBeforeLast('.').equals(baseName, ignoreCase = true)
            }.thenBy { it.displayName.lowercase() },
        )
    }
}
