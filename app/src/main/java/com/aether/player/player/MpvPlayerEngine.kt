package com.aether.player.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.TrackInfo
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MpvNode
import dev.jdtech.mpv.MpvPlayerEvent
import dev.jdtech.mpv.MpvStream
import dev.jdtech.mpv.booleanPropertyFlow
import dev.jdtech.mpv.commandAsync
import dev.jdtech.mpv.doublePropertyFlow
import dev.jdtech.mpv.eventFlow
import dev.jdtech.mpv.getPropertyNode
import dev.jdtech.mpv.nodePropertyFlow
import dev.jdtech.mpv.registerStreamProtocol
import dev.jdtech.mpv.setLogcatLevel
import dev.jdtech.mpv.setPropertyAsync
import dev.jdtech.mpv.stringPropertyFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Thin, lifecycle-safe wrapper around [MPVLib] configured for:
 * - Zero-copy hardware-first video decoding (`hwdec=mediacodec,mediacodec-copy`) on SurfaceView
 * - Independent native audio decoding (DTS/TrueHD/EAC3 never force software video fallback)
 * - Zero-delay AudioTrack output matched to Android's hardware native sample rate
 * - Scoped-storage random-access `local://` protocol via ContentResolver + FileChannel
 */
class MpvPlayerEngine(context: Context) : AutoCloseable {

    private val appContext = context.applicationContext
    private var mpv: MPVLib? = null
    private var surfaceAttached = false
    private var pendingSurface: Surface? = null
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var pendingLoadUri: String? = null
    private var pendingStartSec: Double = 0.0
    private var initialized = false

    val isReady: Boolean get() = initialized && mpv != null

    fun initialize(): Boolean {
        if (initialized) return true
        val instance = MPVLib.create(appContext) ?: return false

        // Keep logcat quiet in release builds
        instance.setLogcatLevel(MPVLib.MpvLogLevel.MPV_LOG_LEVEL_WARN)

        // Video pipeline: zero-copy SurfaceView + hardware-first MediaCodec
        instance.setOptionString("vo", "gpu")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", "mediacodec,mediacodec-copy")
        instance.setOptionString("hwdec-codecs", "all")
        instance.setOptionString("force-window", "yes")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("config", "no")
        instance.setOptionString("ytdl", "no")
        instance.setOptionString("save-position-on-quit", "no")

        // Audio pipeline: zero-delay AudioTrack + pitch correction + native sample rate
        instance.setOptionString("ao", "audiotrack")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("audio-pitch-correction", "yes")
        instance.setOptionString("audio-fallback-to-null", "yes")
        queryNativeSampleRate()?.let { rate ->
            instance.setOptionString("audio-samplerate", rate.toString())
        }

        // Bounded demuxer read-ahead cache
        instance.setOptionString("demuxer-max-bytes", "64MiB")
        instance.setOptionString("demuxer-max-back-bytes", "16MiB")

        // Subtitle defaults (preserve native ASS/SSA styling for anime & rich subs)
        instance.setOptionString("sub-auto", "fuzzy")
        instance.setOptionString("sub-ass-override", "no")
        instance.setOptionString("sub-font-size", "48")
        instance.setOptionString("sub-color", "#FFFFFFFF")
        instance.setOptionString("sub-border-color", "#CC000000")
        instance.setOptionString("sub-border-size", "2.5")

        // Strict TLS verification (default in mpv 0.42+)
        instance.setOptionString("tls-verify", "yes")

        instance.init()

        // Register custom random-access ContentResolver protocol for scoped-storage content:// URIs
        registerContentResolverProtocol(instance)

        mpv = instance
        initialized = true

        // If SurfaceView reported surfaceCreated before init finished, attach it now
        pendingSurface?.takeIf { it.isValid }?.let { surface ->
            attachSurface(surface, pendingSurfaceWidth, pendingSurfaceHeight)
        }
        return true
    }

    private fun queryNativeSampleRate(): Int? {
        return try {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val raw = audioManager?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
            raw?.toIntOrNull()?.takeIf { it in 8000..384000 }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to query native sample rate", e)
            null
        }
    }

    private fun registerContentResolverProtocol(instance: MPVLib) {
        instance.registerStreamProtocol("local") { wrappedUri ->
            val rawUri = wrappedUri.removePrefix("local://")
            val parsed = Uri.parse(rawUri)
            val pfd: ParcelFileDescriptor = appContext.contentResolver.openFileDescriptor(parsed, "r")
                ?: throw FileNotFoundException("Cannot open URI: $rawUri")
            val fis = FileInputStream(pfd.fileDescriptor)
            val channel = fis.channel
            object : MpvStream {
                @Volatile
                private var cancelled = false

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (cancelled) throw IOException("Stream cancelled")
                    return fis.read(buffer, offset, length)
                }

                override fun seek(position: Long): Long {
                    if (cancelled) throw IOException("Stream cancelled")
                    channel.position(position)
                    return channel.position()
                }

                override fun size(): Long = try {
                    val statSize = pfd.statSize
                    if (statSize >= 0L) statSize else channel.size()
                } catch (_: IOException) {
                    -1L
                }

                override fun cancel() {
                    cancelled = true
                }

                override fun close() {
                    runCatching { fis.close() }
                    runCatching { pfd.close() }
                }
            }
        }
    }

    fun attachSurface(surface: Surface, width: Int, height: Int) {
        pendingSurface = surface
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        val instance = mpv ?: return
        instance.attachSurface(surface)
        if (width > 0 && height > 0) {
            instance.setPropertyString("android-surface-size", "${width}x${height}")
        }
        instance.setPropertyString("vo", "gpu")
        surfaceAttached = true

        // Dispatch deferred load once the SurfaceView is live
        pendingLoadUri?.let { uri ->
            val start = pendingStartSec
            pendingLoadUri = null
            pendingStartSec = 0.0
            loadImmediate(uri, start)
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        val instance = mpv ?: return
        if (surfaceAttached && width > 0 && height > 0) {
            instance.setPropertyString("android-surface-size", "${width}x${height}")
        }
    }

    fun detachSurface() {
        pendingSurface = null
        val instance = mpv ?: return
        if (!surfaceAttached) return
        surfaceAttached = false
        // Switch vo off before releasing the ANativeWindow to avoid EGL surface errors
        runCatching { instance.setPropertyString("vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun loadFile(sourceUriOrPath: String, filePathHint: String? = null, startSec: Double = 0.0) {
        val resolved = resolvePlayableUri(sourceUriOrPath, filePathHint)
        if (!surfaceAttached || mpv == null) {
            pendingLoadUri = resolved
            pendingStartSec = startSec
            return
        }
        loadImmediate(resolved, startSec)
    }

    private fun loadImmediate(targetUri: String, startSec: Double) {
        val instance = mpv ?: return
        val options = buildString {
            if (startSec > 1.5) {
                append("start=").append(startSec)
            }
        }
        if (options.isNotEmpty()) {
            instance.command(arrayOf("loadfile", targetUri, "replace", "0", options))
        } else {
            instance.command(arrayOf("loadfile", targetUri, "replace"))
        }
    }

    /**
     * Prefer direct POSIX file path when readable (fastest mmap-grade demuxing),
     * otherwise route scoped-storage `content://` URIs through our seekable `local://` protocol.
     */
    private fun resolvePlayableUri(uriString: String, filePathHint: String?): String {
        if (!filePathHint.isNullOrBlank()) {
            val file = File(filePathHint)
            if (file.isFile && file.canRead()) {
                return file.absolutePath
            }
        }
        return when {
            uriString.startsWith("content://") -> "local://$uriString"
            uriString.startsWith("file://") -> uriString.removePrefix("file://")
            else -> uriString
        }
    }

    // --- Reactive Cold Flows (only active while collected) ---

    fun eventFlow(): Flow<MpvPlayerEvent> = mpv?.eventFlow() ?: emptyFlow()

    fun pausedFlow(): Flow<Boolean?> = mpv?.booleanPropertyFlow("pause") ?: emptyFlow()

    fun positionFlow(): Flow<Double?> = mpv?.doublePropertyFlow("time-pos") ?: emptyFlow()

    fun durationFlow(): Flow<Double?> = mpv?.doublePropertyFlow("duration") ?: emptyFlow()

    fun hwdecCurrentFlow(): Flow<String?> = mpv?.stringPropertyFlow("hwdec-current") ?: emptyFlow()

    fun videoFpsFlow(): Flow<Double?> = mpv?.doublePropertyFlow("container-fps") ?: emptyFlow()

    fun videoCodecFlow(): Flow<String?> = mpv?.stringPropertyFlow("video-codec") ?: emptyFlow()

    fun audioCodecFlow(): Flow<String?> = mpv?.stringPropertyFlow("audio-codec-name") ?: emptyFlow()

    fun mediaTitleFlow(): Flow<String?> = mpv?.stringPropertyFlow("media-title") ?: emptyFlow()

    fun trackListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("track-list") ?: emptyFlow()

    fun chapterListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("chapter-list") ?: emptyFlow()

    fun bufferingFlow(): Flow<Boolean?> = mpv?.booleanPropertyFlow("paused-for-cache") ?: emptyFlow()

    // --- Non-blocking Async Controls ---

    suspend fun togglePlayPause() {
        val instance = mpv ?: return
        runCatching { instance.commandAsync(MpvNode.command("cycle", "pause")) }
    }

    suspend fun setPaused(paused: Boolean) {
        val instance = mpv ?: return
        runCatching { instance.setPropertyAsync("pause", MpvNode.of(paused)) }
    }

    suspend fun seekAbsolute(seconds: Double) {
        val instance = mpv ?: return
        runCatching {
            instance.commandAsync(MpvNode.command("seek", seconds.coerceAtLeast(0.0), "absolute"))
        }
    }

    suspend fun seekRelative(deltaSeconds: Double) {
        val instance = mpv ?: return
        runCatching {
            instance.commandAsync(MpvNode.command("seek", deltaSeconds, "relative"))
        }
    }

    suspend fun setAudioTrack(trackId: Int?) {
        val instance = mpv ?: return
        val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
        runCatching { instance.setPropertyAsync("aid", value) }
    }

    suspend fun setSubTrack(trackId: Int?) {
        val instance = mpv ?: return
        val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
        runCatching { instance.setPropertyAsync("sid", value) }
    }

    suspend fun setSpeed(speed: Double) {
        val instance = mpv ?: return
        runCatching { instance.setPropertyAsync("speed", MpvNode.of(speed.coerceIn(0.25, 4.0))) }
    }

    suspend fun setAudioDelayMs(delayMs: Long) {
        val instance = mpv ?: return
        runCatching { instance.setPropertyAsync("audio-delay", MpvNode.of(delayMs / 1000.0)) }
    }

    suspend fun setSubDelayMs(delayMs: Long) {
        val instance = mpv ?: return
        runCatching { instance.setPropertyAsync("sub-delay", MpvNode.of(delayMs / 1000.0)) }
    }

    suspend fun applyAspectMode(mode: AspectMode) {
        val instance = mpv ?: return
        runCatching {
            when (mode) {
                AspectMode.FIT -> {
                    instance.setPropertyAsync("keepaspect", MpvNode.of(true))
                    instance.setPropertyAsync("panscan", MpvNode.of(0.0))
                    instance.setPropertyAsync("video-aspect-override", MpvNode.of("no"))
                }
                AspectMode.FILL, AspectMode.CROP -> {
                    instance.setPropertyAsync("keepaspect", MpvNode.of(true))
                    instance.setPropertyAsync("panscan", MpvNode.of(1.0))
                    instance.setPropertyAsync("video-aspect-override", MpvNode.of("no"))
                }
                AspectMode.RATIO_16_9 -> {
                    instance.setPropertyAsync("keepaspect", MpvNode.of(true))
                    instance.setPropertyAsync("panscan", MpvNode.of(0.0))
                    instance.setPropertyAsync("video-aspect-override", MpvNode.of("16:9"))
                }
                AspectMode.RATIO_21_9 -> {
                    instance.setPropertyAsync("keepaspect", MpvNode.of(true))
                    instance.setPropertyAsync("panscan", MpvNode.of(0.0))
                    instance.setPropertyAsync("video-aspect-override", MpvNode.of("21:9"))
                }
                AspectMode.STRETCH -> {
                    instance.setPropertyAsync("keepaspect", MpvNode.of(false))
                    instance.setPropertyAsync("panscan", MpvNode.of(0.0))
                    instance.setPropertyAsync("video-aspect-override", MpvNode.of("no"))
                }
            }
        }
    }

    // --- Synchronous Snapshot Reads (for Room DB persistence on lifecycle pause) ---

    fun getPositionSeconds(): Double = runCatching { mpv?.getPropertyDouble("time-pos") }.getOrNull() ?: 0.0

    fun getDurationSeconds(): Double = runCatching { mpv?.getPropertyDouble("duration") }.getOrNull() ?: 0.0

    fun getSelectedAudioTrackId(): Int? =
        runCatching { mpv?.getPropertyInt("aid") }.getOrNull()?.takeIf { it > 0 }

    fun getSelectedSubTrackId(): Int? =
        runCatching { mpv?.getPropertyInt("sid") }.getOrNull()?.takeIf { it > 0 }

    fun getAudioDelayMs(): Long =
        ((runCatching { mpv?.getPropertyDouble("audio-delay") }.getOrNull() ?: 0.0) * 1000.0).toLong()

    fun getSubDelayMs(): Long =
        ((runCatching { mpv?.getPropertyDouble("sub-delay") }.getOrNull() ?: 0.0) * 1000.0).toLong()

    fun getSpeed(): Double = runCatching { mpv?.getPropertyDouble("speed") }.getOrNull() ?: 1.0

    fun parseTracksSnapshot(): List<TrackInfo> {
        val node = runCatching { mpv?.getPropertyNode("track-list") }.getOrNull() ?: return emptyList()
        return parseTrackList(node)
    }

    override fun close() {
        val instance = mpv ?: return
        mpv = null
        initialized = false
        surfaceAttached = false
        runCatching { instance.destroy() }
    }

    companion object {
        private const val TAG = "MpvPlayerEngine"

        fun parseTrackList(node: MpvNode): List<TrackInfo> {
            val entries = node.list ?: return emptyList()
            return entries.mapNotNull { entry ->
                val id = entry["id"]?.long?.toInt() ?: return@mapNotNull null
                val type = entry["type"]?.string ?: return@mapNotNull null
                TrackInfo(
                    id = id,
                    type = type,
                    title = entry["title"]?.string.orEmpty(),
                    lang = entry["lang"]?.string.orEmpty(),
                    codec = entry["codec"]?.string.orEmpty(),
                    channels = entry["demux-channel-count"]?.long?.toInt() ?: 0,
                    isDefault = entry["default"]?.boolean == true,
                    isSelected = entry["selected"]?.boolean == true,
                    isExternal = entry["external"]?.boolean == true,
                )
            }
        }

        fun parseChapterList(node: MpvNode): List<ChapterInfo> {
            val entries = node.list ?: return emptyList()
            return entries.mapIndexedNotNull { index, entry ->
                val time = entry["time"]?.double ?: return@mapIndexedNotNull null
                val title = entry["title"]?.string?.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}"
                ChapterInfo(index = index, title = title, startSeconds = time)
            }
        }
    }
}
