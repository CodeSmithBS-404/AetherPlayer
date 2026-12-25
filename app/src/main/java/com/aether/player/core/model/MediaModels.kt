package com.aether.player.core.model

import androidx.compose.runtime.Immutable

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

enum class LibraryViewMode(val label: String) {
    LIST("List"),
    POSTER_GRID("Grid"),
}

enum class QueueRepeatMode(val label: String) {
    NONE("Off"),
    LOOP_ALL("All"),
    LOOP_ONE("One"),
    ;

    fun next(): QueueRepeatMode {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

enum class GlobalSortField(val label: String, val shortLabel: String) {
    DATE_MODIFIED("Date Modified", "Date"),
    NAME("Name", "Name"),
    FILE_SIZE("File Size", "Size"),
    DURATION("Duration", "Length"),
    RESOLUTION_TYPE("Resolution / Type", "Type"),
}

enum class SortDirection(val label: String, val arrow: String) {
    ASC("Ascending", "↑"),
    DESC("Descending", "↓"),
    ;

    fun toggle(): SortDirection = if (this == ASC) DESC else ASC
}

@Immutable
data class GlobalSortConfig(
    val field: GlobalSortField = GlobalSortField.NAME,
    val direction: SortDirection = SortDirection.ASC,
) {
    val chipLabel: String get() = "${this.field.shortLabel} ${direction.arrow}"
}

enum class HwDecMode(val label: String, val mpvValue: String) {
    HW_PLUS("HW+ (Auto)", "mediacodec-copy,auto-safe"),
    HW_COPY("HW Copy", "mediacodec-copy"),
    SW("Software", "no"),
}

enum class VideoQualityMode(val label: String) {
    QUALITY("Quality (gpu-next HDR)"),
    BATTERY_SAVER("Fast Default (gpu)"),
}

enum class UpscalePreset(
    val label: String,
    val subtitle: String,
    val batteryTag: String,
    val tier: Int,
) {
    OFF("Off (Instant Launch)", "Fastest startup · vo=gpu hardware path", "Lowest", 0),
    AI_BALANCED_HD("AI Balanced HD", "gpu-next · FSR + CAS + spline36 chroma", "Low", 2),
    AI_CINEMA("AI Cinema Super-Res", "gpu-next · FSRCNNX + KrigBilateral + CAS", "Medium", 3),
    AI_ANIME("AI Anime Super-Res", "gpu-next · Anime4K Restore + x2 upscale", "High", 3),
    AI_AUTO("AI Auto (Smart Governor)", "Adapts shader tier to resolution & live FPS", "Auto", 3),
}

enum class UpscaleStrength(
    val label: String,
    val casSharpness: Float,
    val fsrSharpness: Float,
) {
    BALANCED("Balanced", 0.45f, 0.65f),
    SHARP("Sharp", 0.72f, 0.85f),
    ULTRA("Ultra", 0.92f, 1.00f),
}

enum class AudioDspPreset(
    val label: String,
    val subtitle: String,
) {
    STUDIO_PURE("Pure Direct", "Zero filters · guaranteed clean native audio"),
    CINEMA_SPATIAL("Cinema Spatial", "Wide stereo stage + warm bass + limiter"),
    VOCAL_CLARITY_PRO("Vocal Clarity Pro", "Crisp dialogue presence + gentle leveling"),
    DEEP_BASS_HD("Deep Bass & Crisp HD", "Rich sub-bass shelf + airy highs + limiter"),
    NIGHT_MODE("Night Mode", "Dynamic compression for late-night movies"),
}

enum class DefaultOrientation(val label: String) {
    AUTO_BY_RATIO("Auto by Video Ratio"),
    SENSOR("Sensor"),
    FORCE_LANDSCAPE("Force Landscape"),
    FORCE_PORTRAIT("Force Portrait"),
}

enum class AudioOutputMode(val label: String, val mpvValue: String) {
    AUDIOTRACK("AudioTrack", "audiotrack,opensles"),
    OPENSLES("OpenSL ES", "opensles,audiotrack"),
}

enum class BackgroundPlayMode(val label: String) {
    ALWAYS("Music Auto / Video Manual"),
    MANUAL("Manual Button Only"),
    OFF("Disabled"),
}

enum class OledAccent(val label: String, val hex: Long) {
    CYAN("Aurora Cyan", 0xFF22D3EE),
    AMBER("Cinema Amber", 0xFFF59E0B),
    CRIMSON("Crimson Velvet", 0xFFF43F5E),
    EMERALD("Emerald OLED", 0xFF10B981),
    VIOLET("Indigo Prism", 0xFF818CF8),
    DYNAMIC("Material You", 0xFF22D3EE),
}

enum class AppThemeMode(val label: String) {
    OLED_BLACK("True OLED Black"),
    OBSIDIAN_DARK("Obsidian Dark"),
    GRAPHITE_DARK("Graphite Dark"),
    CLEAN_LIGHT("Clean Light"),
    FOLLOW_SYSTEM("Follow System"),
}

enum class ScreenLockMode {
    NONE,
    STANDARD,
    KIDS,
}

enum class SubtitleFont(val label: String, val mpvFontName: String, val fileName: String) {
    JETBRAINS_MONO_SEMIBOLD("JetBrains Mono", "JetBrains Mono SemiBold", "jetbrains_mono_semibold.ttf"),
    JETBRAINS_MONO_BOLD("JetBrains Bold", "JetBrains Mono Bold", "jetbrains_mono_bold.ttf"),
    GOOGLE_SANS_CODE("Google Sans Code", "Google Sans Code SemiBold", "google_sans_code_semibold.ttf"),
    DROID_SANS_BOLD("Droid Sans Bold", "Droid Sans Bold", "droid_sans_bold.ttf"),
}

enum class NetworkProtocol(val label: String, val defaultPort: Int, val scheme: String) {
    SMB("SMB / LAN", 445, "smb"),
    WEBDAV("WebDAV", 80, "http"),
    FTP("FTP", 21, "ftp"),
    HTTP("Direct HTTP/S", 443, "https"),
}

enum class OrientationDecision {
    PORTRAIT,
    LANDSCAPE,
}

@Immutable
data class AdaptiveOrientationWeights(
    val wEffectiveAspect: Float = 2.6f,
    val wActiveAspect: Float = 3.2f,
    val wBlackBarRatio: Float = 0.0f,
    val wDurationNorm: Float = 0.45f,
    val wFolderPortraitHint: Float = -1.2f,
    val bias: Float = -5.6f,
    val bucketBiasJson: String = "{}",
)

@Immutable
data class VideoInfoSnapshot(
    val rawFilename: String = "",
    val filePath: String = "",
    val container: String = "",
    val videoCodec: String = "",
    val videoProfile: String = "",
    val resolution: String = "",
    val fps: String = "",
    val videoBitrate: String = "",
    val colorPrimaries: String = "",
    val hdrFormat: String = "",
    val hwdec: String = "",
    val droppedFrames: String = "0",
    val decoderDroppedFrames: String = "0",
    val audioCodec: String = "",
    val audioChannels: String = "",
    val audioSampleRate: String = "",
    val audioBitrate: String = "",
    val batteryTempC: String = "—",
    val isThermalHot: Boolean = false,
    val fileSize: String = "",
)

@Immutable
data class BookmarkItem(
    val id: Long = 0L,
    val mediaKey: String,
    val timestampMs: Long,
    val label: String,
    val createdAtMs: Long = 0L,
)

@Immutable
data class DiscoveredSubtitle(
    val filePath: String,
    val displayName: String,
    val sourceLabel: String,
)

@Immutable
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
    val isAudioOnly: Boolean = false,
    val artist: String = "",
    val album: String = "",
    val albumId: Long = 0L,
    val cleanTitle: String = title,
    val titleLower: String = title.lowercase(),
    val extension: String = displayName.substringAfterLast('.', "").uppercase(),
    val formattedDuration: String = "",
    val formattedSize: String = "",
    val resolutionBadge: String = "",
    val remainingLabel: String = "",
    val progressFraction: Float = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
    val is4K: Boolean = width >= 3800 || height >= 2100,
)

@Immutable
data class FolderGroup(
    val folderPath: String,
    val folderName: String,
    val videoCount: Int,
    val totalSizeBytes: Long,
    val newestDateSec: Long,
    val previewUri: String?,
    val previewDateModifiedSec: Long = 0L,
    val previewDurationMs: Long = 0L,
    val subtitleLabel: String = "",
    val candidateUris: List<String> = emptyList(),
)

@Immutable
data class SeriesGroup(
    val seriesName: String,
    val seasons: Map<Int, List<EpisodeItem>>,
    val totalEpisodes: Int,
    val previewUri: String?,
    val previewDateModifiedSec: Long = 0L,
    val previewDurationMs: Long = 0L,
    val newestDateSec: Long,
    val subtitleLabel: String = "",
)

@Immutable
data class EpisodeItem(
    val video: VideoItem,
    val season: Int,
    val episode: Int,
)

@Immutable
data class TrackInfo(
    val id: Int,
    val type: String,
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

@Immutable
data class ChapterInfo(
    val index: Int,
    val title: String,
    val startSeconds: Double,
    val isSkipTarget: Boolean = false,
)

@Immutable
data class VideoEqState(
    val brightness: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val gamma: Int = 0,
    val hue: Int = 0,
)

@Immutable
enum class AudioEqPreset(val label: String, val bandsDb: List<Int>, val nightMode: Boolean = false) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0)),
    CINEMA("Cinema", listOf(4, 2, -1, 2, 3)),
    BASS_BOOST("Bass Boost", listOf(7, 5, 0, 0, 1)),
    VOCAL("Vocal / Dialogue", listOf(-2, 0, 5, 4, 1)),
    TREBLE("Treble", listOf(-1, 0, 1, 4, 6)),
    NIGHT_MODE("Night Mode", listOf(-1, 0, 3, 2, 0), nightMode = true),
    CUSTOM("Custom", listOf(0, 0, 0, 0, 0)),
}

@Immutable
data class AudioEqState(
    val enabled: Boolean = false,
    val dspPreset: AudioDspPreset = AudioDspPreset.STUDIO_PURE,
    val eqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val preampDb: Int = 0,
    val nightMode: Boolean = false,
    val monoDownmix: Boolean = false,
    val stereoDownmix: Boolean = true,
    val dialogueBoostDb: Int = 0,
    val bassBoost: Int = 0,
    val soundstageWidth: Int = 0,
    val fiveBandDb: List<Int> = List(5) { 0 },
    val bandsDb: List<Int> = List(10) { 0 },
) {
    companion object {
        val FIVE_BAND_FREQUENCIES = listOf(60, 230, 910, 3600, 14000)
        val FIVE_BAND_LABELS = listOf("60Hz", "230Hz", "910Hz", "3.6k", "14k")
        val FREQUENCIES = listOf(32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        val LABELS = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    }
}

@Immutable
data class CustomEqPreset(
    val name: String,
    val bandsDb: List<Int>,
)

@Immutable
data class AbLoopState(
    val pointASec: Double? = null,
    val pointBSec: Double? = null,
) {
    val isActive: Boolean get() = pointASec != null && pointBSec != null
}

@Immutable
data class BluetoothAudioProfile(
    val deviceKey: String,
    val deviceName: String,
    val delayMs: Long,
)

@Immutable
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

@Immutable
data class NetworkEntry(
    val name: String,
    val uri: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
)

@Immutable
data class VaultItem(
    val id: String,
    val fileName: String,
    val filePath: String,
    val thumbPath: String = "",
    val sizeBytes: Long,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "video/mp4",
    val modifiedMs: Long = 0L,
) {
    val displayTitle: String get() = fileName.substringBeforeLast('.')
}

@Immutable
data class AppSettings(
    val globalSort: GlobalSortConfig = GlobalSortConfig(),
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val backgroundPlayMode: BackgroundPlayMode = BackgroundPlayMode.ALWAYS,
    val idleStopMinutes: Int = 3,
    val gesturesEnabled: Boolean = true,
    val doubleTapSeekSec: Int = 10,
    val holdSpeed: Double = 2.0,
    val volumeBoostEnabled: Boolean = true,
    val autoMatchFrameRate: Boolean = true,
    val autoAdaptiveOrientation: Boolean = true,
    val defaultOrientation: DefaultOrientation = DefaultOrientation.AUTO_BY_RATIO,
    val videoQualityMode: VideoQualityMode = VideoQualityMode.BATTERY_SAVER,
    val upscalePreset: UpscalePreset = UpscalePreset.OFF,
    val upscaleStrength: UpscaleStrength = UpscaleStrength.BALANCED,
    val ambientModeEnabled: Boolean = false,
    val renderProfile: String = "auto",
    val debandEnabled: Boolean = true,
    val hwdecMode: HwDecMode = HwDecMode.HW_PLUS,
    val audioOutputMode: AudioOutputMode = AudioOutputMode.AUDIOTRACK,
    val audioDspPreset: AudioDspPreset = AudioDspPreset.STUDIO_PURE,
    val audioEqEnabled: Boolean = false,
    val audioEqPreset: AudioEqPreset = AudioEqPreset.FLAT,
    val audioEqFiveBandDb: List<Int> = List(5) { 0 },
    val audioEqPreampDb: Int = 0,
    val audioNightMode: Boolean = false,
    val oledAccent: OledAccent = OledAccent.CYAN,
    val themeMode: AppThemeMode = AppThemeMode.OLED_BLACK,
    val autoAiUpscale: Boolean = true,
    val autoSkipIntroHint: Boolean = true,
    val autoChaptersEnabled: Boolean = true,
    val autoPlayNext: Boolean = true,
    val autoResumeAfterUnlock: Boolean = true,
    val networkCacheMb: Int = 128,
    val customShaderPath: String? = null,
    val customShaderName: String? = null,
    val customShaderEnabled: Boolean = false,
    val subFontSize: Int = 48,
    val subBorderSize: Float = 2.5f,
    val subPos: Int = 95,
    val subCharset: String = "auto",
    val subFontColorHex: String = "#FFFFFFFF",
    val subBackgroundEnabled: Boolean = false,
    val subFontName: String = SubtitleFont.JETBRAINS_MONO_SEMIBOLD.mpvFontName,
    val subAssOverride: Boolean = true,
    val preferredSubLanguage: String = "en",
    val openSubtitlesApiKey: String = "",
    val subDlApiKey: String = "",
    val adaptiveWeights: AdaptiveOrientationWeights = AdaptiveOrientationWeights(),
    val bluetoothProfiles: List<BluetoothAudioProfile> = emptyList(),
    val customEqPresets: List<CustomEqPreset> = emptyList(),
    val networkServers: List<NetworkServer> = emptyList(),
)

@Immutable
data class OnlineSubtitleResult(
    val id: String,
    val provider: String,
    val title: String,
    val language: String,
    val fileId: String = "",
    val downloadUrl: String = "",
    val downloadCount: Int = 0,
    val isHashMatch: Boolean = false,
    val format: String = "SRT",
)
