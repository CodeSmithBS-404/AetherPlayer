package com.aether.player.core.model

enum class AspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    CROP("Crop"),
    RATIO_16_9("16:9"),
    RATIO_21_9("21:9"),
    STRETCH("Stretch"),
    ;

    fun next(): AspectMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class LibrarySort(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name"),
    DURATION_DESC("Longest"),
    SIZE_DESC("Largest"),
}

data class VideoItem(
    val mediaKey: String,
    val contentUri: String,
    val filePath: String,
    val title: String,
    val displayName: String,
    val folderPath: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateAddedSec: Long,
    val dateModifiedSec: Long,
    val positionMs: Long = 0L,
    val lastPlayedMs: Long = 0L,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    val extension: String
        get() = displayName.substringAfterLast('.', "").uppercase()

    val is4K: Boolean
        get() = width >= 3800 || height >= 2100

    val is1080p: Boolean
        get() = !is4K && (width >= 1900 || height >= 1060)
}

data class FolderGroup(
    val folderPath: String,
    val folderName: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val newestDateSec: Long,
    val previewUri: String?,
)

data class TrackInfo(
    val id: Int,
    val type: String, // "video", "audio", "sub"
    val title: String,
    val lang: String,
    val codec: String,
    val channels: Int,
    val isDefault: Boolean,
    val isSelected: Boolean,
    val isExternal: Boolean,
) {
    val displayLabel: String
        get() = buildString {
            when {
                title.isNotBlank() -> append(title)
                lang.isNotBlank() -> append(lang.uppercase())
                else -> append("Track $id")
            }
            if (lang.isNotBlank() && !title.contains(lang, ignoreCase = true)) {
                append(" · ").append(lang.uppercase())
            }
            if (codec.isNotBlank()) {
                append(" · ").append(codec.uppercase())
            }
            if (channels > 0) {
                append(" · ").append(
                    when (channels) {
                        1 -> "Mono"
                        2 -> "2.0"
                        6 -> "5.1"
                        8 -> "7.1"
                        else -> "${channels}ch"
                    },
                )
            }
            if (isExternal) append(" [EXT]")
        }
}

data class ChapterInfo(
    val index: Int,
    val title: String,
    val startSeconds: Double,
)
