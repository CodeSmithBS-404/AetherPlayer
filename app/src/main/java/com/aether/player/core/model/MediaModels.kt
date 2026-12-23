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

enum class HwDecMode(val label: String, val mpvValue: String) {
    HW_PLUS("HW+ (Auto)", "mediacodec,mediacodec-copy"),
    HW_COPY("HW Copy", "mediacodec-copy"),
    SW("Software", "no"),
}

enum class VideoQualityMode(val label: String) {
    QUALITY("Quality (gpu-next HDR)"),
    BATTERY_SAVER("Battery-Saver (gpu)"),
}

enum class AudioOutputMode(val label: String, val mpvValue: String) {
    AUDIOTRACK("AudioTrack", "audiotrack"),
    OPENSLES("OpenSL ES", "opensles"),
}

enum class BackgroundPlayMode(val label: String) {
    ALWAYS("Always Continue"),
    MANUAL("Button Only"),
    OFF("Disabled"),
}

enum class OledAccent(val label: String, val hex: Long) {
    CYAN("Cyan", 0xFF00E5FF),
    EMERALD("Emerald", 0xFF00E676),
    AMBER("Amber", 0xFFFFB300),
    CRIMSON("Crimson", 0xFFFF5252),
    VIOLET("Violet", 0xFFB388FF),
    DYNAMIC("System Dynamic", 0xFF00E5FF),
}

enum class ScreenLockMode {
    NONE,
    STANDARD,
    KIDS,
}

enum class NetworkProtocol(val label: String, val defaultPort: Int, val scheme: String) {
    SMB("SMB / LAN", 445, "smb"),
    WEBDAV("WebDAV", 80, "http"),
    FTP("FTP", 21, "ftp"),
    HTTP("Direct HTTP/S", 443, "https"),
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

data class EpisodeItem(
    val video: VideoItem,
    val season: Int,
    val episode: Int,
)

data class SeriesGroup(
    val seriesName: String,
    val seasons: Map<Int, List<EpisodeItem>>,
    val totalEpisodes: Int,
    val previewUri: String?,
    val newestDateSec: Long,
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
    val isSkipTarget: Boolean = false,
)

data class VideoEqState(
    val brightness: Int = 0, // -100..100
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0,
    val hue: Int = 0,
) {
    val isDefault: Boolean
        get() = brightness == 0 && contrast == 0 && saturation == 0 && gamma == 0 && hue == 0
}

data class AudioEqState(
    val enabled: Boolean = false,
    val nightMode: Boolean = false,
    val monoDownmix: Boolean = false,
    val bandsDb: List<Int> = List(10) { 0 }, // 31,62,125,250,500,1k,2k,4k,8k,16k Hz (-12..12)
) {
    companion object {
        val FREQUENCIES = listOf(31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val LABELS = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    }
}

data class AbLoopState(
    val pointASec: Double? = null,
    val pointBSec: Double? = null,
) {
    val isActive: Boolean get() = pointASec != null && pointBSec != null
}

data class BluetoothAudioProfile(
    val deviceKey: String,
    val deviceName: String,
    val delayMs: Long,
)

data class NetworkServer(
    val id: String,
    val name: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int,
    val shareOrPath: String = "",
    val username: String = "",
    val password: String = "",
)

data class NetworkEntry(
    val name: String,
    val uri: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
)

data class VaultItem(
    val fileName: String,
    val filePath: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
) {
    val displayTitle: String
        get() = fileName.substringBeforeLast('.')
}

data class AppSettings(
    val librarySort: LibrarySort = LibrarySort.DATE_DESC,
    val backgroundPlayMode: BackgroundPlayMode = BackgroundPlayMode.ALWAYS,
    val idleStopMinutes: Int = 3,
    val gesturesEnabled: Boolean = true,
    val doubleTapSeekSec: Int = 10,
    val holdSpeed: Double = 2.0,
    val volumeBoostEnabled: Boolean = true,
    val autoMatchFrameRate: Boolean = true,
    val videoQualityMode: VideoQualityMode = VideoQualityMode.BATTERY_SAVER,
    val debandEnabled: Boolean = false,
    val hwdecMode: HwDecMode = HwDecMode.HW_PLUS,
    val audioOutputMode: AudioOutputMode = AudioOutputMode.AUDIOTRACK,
    val oledAccent: OledAccent = OledAccent.CYAN,
    val autoSkipIntroHint: Boolean = true,
    val networkCacheMb: Int = 64,
    val customShaderPath: String? = null,
    val customShaderName: String? = null,
    val customShaderEnabled: Boolean = false,
    val subFontSize: Int = 48,
    val subBorderSize: Float = 2.5f,
    val subPos: Int = 95,
    val subCharset: String = "auto",
    val bluetoothProfiles: List<BluetoothAudioProfile> = emptyList(),
    val networkServers: List<NetworkServer> = emptyList(),
)
