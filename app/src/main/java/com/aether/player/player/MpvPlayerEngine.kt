package com.aether.player.player

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import com.aether.player.core.model.AbLoopState
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.AudioOutputMode
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.HwDecMode
import com.aether.player.core.model.TrackInfo
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoQualityMode
import com.aether.player.core.util.SeriesParser
import com.aether.player.data.network.NetworkMediaClient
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
import kotlin.math.ln

/**
 * Full-featured, lifecycle-safe wrapper around [MPVLib] powering all AetherPlayer phases:
 * - Zero-copy `SurfaceView` + hardware-first MediaCodec (independent of SW surround audio)
 * - Quality (`vo=gpu-next` + `libplacebo` HDR tone-mapping/debanding) & Battery-Saver (`vo=gpu`)
 * - True zero-video background play (`vid=no` + surface detach, seamless sync on return)
 * - Soft-clipped 200% boost (`alimiter`), Night Mode (`dynaudnorm`), Mono downmix, 10-Band EQ
 * - Dual subtitles (`sid` + `secondary-sid`), charset repair, styling, external sub loading
 * - Video EQ, custom GLSL shaders, frame stepping, screenshots, A-B loop, zoom
 * - Custom seekable `local://` (ContentResolver) & `smb://` (SMBJ) stream protocols
 */
class MpvPlayerEngine(context: Context) : AutoCloseable {

    private val appContext = context.applicationContext
    private val lifecycleLock = Any()
    private val isInitializedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    private val isDestroyedFlag = java.util.concurrent.atomic.AtomicBoolean(false)
    private var mpv: MPVLib? = null
    private var surfaceAttached = false
    private var pendingSurface: Surface? = null
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var pendingLoadUri: String? = null
    private var pendingStartSec: Double = 0.0
    private var zeroVideoModeActive = false
    private var savedVideoTrackId: Int? = null
    private var currentQualityMode: VideoQualityMode = VideoQualityMode.BATTERY_SAVER
    private var currentUpscalePreset: com.aether.player.core.model.UpscalePreset = com.aether.player.core.model.UpscalePreset.OFF
    private var currentBoostVolume: Int = 100
    private var currentAudioEq: AudioEqState = AudioEqState()

    val isReady: Boolean get() = isInitializedFlag.get() && !isDestroyedFlag.get() && mpv != null
    val isInZeroVideoMode: Boolean get() = zeroVideoModeActive

    private inline fun <T> withLiveEngine(block: (MPVLib) -> T): T? {
        if (!isInitializedFlag.get() || isDestroyedFlag.get()) return null
        val instance = synchronized(lifecycleLock) {
            if (!isInitializedFlag.get() || isDestroyedFlag.get()) null else mpv
        } ?: return null
        return runCatching { block(instance) }.getOrNull()
    }

    fun initialize(settings: AppSettings = AppSettings()): Boolean = synchronized(lifecycleLock) {
        if (isInitializedFlag.get() && !isDestroyedFlag.get() && mpv != null) return@synchronized true
        isDestroyedFlag.set(false)
        val instance = runCatching { MPVLib.create(appContext) }.getOrNull() ?: return@synchronized false

        instance.setLogcatLevel(MPVLib.MpvLogLevel.MPV_LOG_LEVEL_WARN)

        // Video pipeline: zero-copy SurfaceView + hardware-first MediaCodec
        currentUpscalePreset = settings.upscalePreset
        currentQualityMode = if (settings.upscalePreset != com.aether.player.core.model.UpscalePreset.OFF ||
            settings.videoQualityMode == VideoQualityMode.QUALITY
        ) {
            VideoQualityMode.QUALITY
        } else {
            VideoQualityMode.BATTERY_SAVER
        }
        val voName = if (currentQualityMode == VideoQualityMode.QUALITY) "gpu-next" else "gpu"
        instance.setOptionString("vo", voName)
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", settings.hwdecMode.mpvValue)
        instance.setOptionString("hwdec-codecs", "all")
        instance.setOptionString("force-window", "yes")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("config", "no")
        instance.setOptionString("ytdl", "no")
        instance.setOptionString("save-position-on-quit", "no")

        if (currentQualityMode == VideoQualityMode.QUALITY) {
            instance.setOptionString("tone-mapping", "bt.2446a")
            instance.setOptionString("hdr-compute-peak", "auto")
            instance.setOptionString("scale", "spline36")
            instance.setOptionString("dscale", "mitchell")
            instance.setOptionString("cscale", "spline36")
        }
        if (settings.debandEnabled || settings.upscalePreset == com.aether.player.core.model.UpscalePreset.CINEMA_ULTRA) {
            instance.setOptionString("deband", "yes")
            instance.setOptionString("deband-iterations", "2")
            instance.setOptionString("deband-threshold", "48")
        }

        // Audio pipeline: zero-delay AudioTrack/OpenSL ES + native sample rate
        instance.setOptionString("ao", settings.audioOutputMode.mpvValue)
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("audio-pitch-correction", "yes")
        instance.setOptionString("audio-fallback-to-null", "yes")
        instance.setOptionString("volume-max", "200")
        queryNativeSampleRate()?.let { rate ->
            instance.setOptionString("audio-samplerate", rate.toString())
        }

        // Smart RAM read-ahead cache
        val cacheMb = settings.networkCacheMb.coerceIn(16, 512)
        instance.setOptionString("demuxer-max-bytes", "${cacheMb}MiB")
        instance.setOptionString("demuxer-max-back-bytes", "${(cacheMb / 4).coerceAtLeast(8)}MiB")

        // Subtitle defaults (preserve native ASS/SSA styling)
        instance.setOptionString("sub-auto", "fuzzy")
        instance.setOptionString("sub-ass-override", "no")
        instance.setOptionString("sub-font-size", settings.subFontSize.toString())
        instance.setOptionString("sub-color", "#FFFFFFFF")
        instance.setOptionString("sub-border-color", "#CC000000")
        instance.setOptionString("sub-border-size", settings.subBorderSize.toString())
        instance.setOptionString("sub-pos", settings.subPos.toString())
        instance.setOptionString("sub-margin-y", "28")
        if (settings.subCharset != "auto") {
            instance.setOptionString("sub-codepage", settings.subCharset)
        }

        // Allow loopback Vault stream cleanly while keeping TLS strict on HTTPS
        instance.setOptionString("tls-verify", "yes")

        instance.init()

        registerContentResolverProtocol(instance)
        instance.registerStreamProtocol("smb") { uri ->
            NetworkMediaClient.openSmbStream(uri)
        }

        mpv = instance
        isInitializedFlag.set(true)

        // Apply initial upscale preset shaders or custom shader
        if (settings.customShaderEnabled && !settings.customShaderPath.isNullOrBlank()) {
            val file = File(settings.customShaderPath)
            if (file.isFile) {
                runCatching { instance.command(arrayOf("change-list", "glsl-shaders", "set", file.absolutePath)) }
            }
        } else if (settings.upscalePreset != com.aether.player.core.model.UpscalePreset.OFF) {
            applyUpscalePresetSync(instance, settings.upscalePreset)
        }

        pendingSurface?.takeIf { it.isValid }?.let { surface ->
            attachSurfaceInternal(instance, surface, pendingSurfaceWidth, pendingSurfaceHeight)
        }
        true
    }

    private fun applyUpscalePresetSync(instance: MPVLib, preset: com.aether.player.core.model.UpscalePreset) {
        currentUpscalePreset = preset
        runCatching {
            when (preset) {
                com.aether.player.core.model.UpscalePreset.OFF -> {
                    currentQualityMode = VideoQualityMode.BATTERY_SAVER
                    if (surfaceAttached) instance.setPropertyString("vo", "gpu")
                    instance.setPropertyString("scale", "bilinear")
                    instance.setPropertyBoolean("deband", false)
                    instance.command(arrayOf("change-list", "glsl-shaders", "clr", ""))
                }
                com.aether.player.core.model.UpscalePreset.CRISP_HD -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    if (surfaceAttached) instance.setPropertyString("vo", "gpu-next")
                    instance.setPropertyString("scale", "spline36")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyString("cscale", "spline36")
                    instance.setPropertyBoolean("deband", false)
                    val casPath = com.aether.player.core.shader.ShaderAssets.pathFor(appContext, com.aether.player.core.shader.ShaderAssets.CAS)
                    instance.command(arrayOf("change-list", "glsl-shaders", "set", casPath))
                }
                com.aether.player.core.model.UpscalePreset.CINEMA_ULTRA -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    if (surfaceAttached) instance.setPropertyString("vo", "gpu-next")
                    instance.setPropertyString("scale", "ewa_lanczossharp")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyString("cscale", "ewa_lanczos")
                    instance.setPropertyBoolean("deband", true)
                    val fsrPath = com.aether.player.core.shader.ShaderAssets.pathFor(appContext, com.aether.player.core.shader.ShaderAssets.FSR)
                    instance.command(arrayOf("change-list", "glsl-shaders", "set", fsrPath))
                }
                com.aether.player.core.model.UpscalePreset.ANIME_SUPER_RES -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    if (surfaceAttached) instance.setPropertyString("vo", "gpu-next")
                    instance.setPropertyString("scale", "spline36")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyBoolean("deband", true)
                    val restorePath = com.aether.player.core.shader.ShaderAssets.pathFor(appContext, com.aether.player.core.shader.ShaderAssets.ANIME_RESTORE)
                    val upscalePath = com.aether.player.core.shader.ShaderAssets.pathFor(appContext, com.aether.player.core.shader.ShaderAssets.ANIME_UPSCALE)
                    instance.command(arrayOf("change-list", "glsl-shaders", "set", "$restorePath:$upscalePath"))
                }
            }
        }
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

    fun attachSurface(surface: Surface, width: Int, height: Int) = synchronized(lifecycleLock) {
        pendingSurface = surface
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        attachSurfaceInternal(instance, surface, width, height)
    }

    private fun attachSurfaceInternal(instance: MPVLib, surface: Surface, width: Int, height: Int) {
        if (!surface.isValid || isDestroyedFlag.get()) return
        runCatching {
            instance.attachSurface(surface)
            if (width > 0 && height > 0) {
                instance.setPropertyString("android-surface-size", "${width}x${height}")
            }
            val voName = if (currentQualityMode == VideoQualityMode.QUALITY) "gpu-next" else "gpu"
            instance.setPropertyString("vo", voName)
            surfaceAttached = true

            if (zeroVideoModeActive) {
                val restoreVid = savedVideoTrackId ?: 1
                zeroVideoModeActive = false
                savedVideoTrackId = null
                runCatching { instance.setPropertyInt("vid", restoreVid) }
                runCatching { instance.setPropertyString("video-sync", "audio") }
                runCatching { instance.command(arrayOf("seek", "0", "relative+exact")) }
            }

            pendingLoadUri?.let { uri ->
                val start = pendingStartSec
                pendingLoadUri = null
                pendingStartSec = 0.0
                loadImmediate(uri, start)
            }
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) = synchronized(lifecycleLock) {
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        val instance = mpv ?: return@synchronized
        if (width > 0 && height > 0) {
            runCatching { instance.setPropertyString("android-surface-size", "${width}x${height}") }
        }
    }

    fun detachSurface() = synchronized(lifecycleLock) {
        pendingSurface = null
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        val instance = mpv ?: return@synchronized
        surfaceAttached = false
        runCatching { instance.setPropertyString("vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun enterZeroVideoMode() = synchronized(lifecycleLock) {
        if (!isInitializedFlag.get() || isDestroyedFlag.get()) return@synchronized
        val instance = mpv ?: return@synchronized
        if (zeroVideoModeActive) return@synchronized
        savedVideoTrackId = runCatching { instance.getPropertyInt("vid") }.getOrNull()?.takeIf { it > 0 } ?: 1
        zeroVideoModeActive = true
        runCatching { instance.setPropertyString("vid", "no") }
        surfaceAttached = false
        pendingSurface = null
        runCatching { instance.setPropertyString("vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun applyDisplayFrameRate(surface: Surface, fps: Double, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !surface.isValid) return
        val targetFps = if (enabled && fps in 15.0..144.0) fps.toFloat() else 0f
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    targetFps,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS,
                )
            } else {
                surface.setFrameRate(targetFps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
    }

    fun loadFile(sourceUriOrPath: String, filePathHint: String? = null, startSec: Double = 0.0) {
        val resolved = resolvePlayableUri(sourceUriOrPath, filePathHint)
        synchronized(lifecycleLock) {
            if (!surfaceAttached || mpv == null || !isInitializedFlag.get() || isDestroyedFlag.get()) {
                pendingLoadUri = resolved
                pendingStartSec = startSec
                return@synchronized
            }
            loadImmediate(resolved, startSec)
        }
    }

    private fun loadImmediate(targetUri: String, startSec: Double) {
        val instance = mpv ?: return
        runCatching {
            if (startSec > 1.5) {
                instance.command(arrayOf("loadfile", targetUri, "replace", "0", "start=$startSec"))
            } else {
                instance.command(arrayOf("loadfile", targetUri, "replace"))
            }
        }
    }

    private fun resolvePlayableUri(uriString: String, filePathHint: String?): String {
        if (!filePathHint.isNullOrBlank()) {
            val file = File(filePathHint)
            if (file.isFile && file.canRead()) {
                return file.absolutePath
            }
        }
        return when {
            uriString.startsWith("content://") -> {
                // Prefer zero-copy POSIX fdclose:// via ParcelFileDescriptor.detachFd();
                // fall back gracefully to our seekable ContentResolver local:// protocol.
                val fd = runCatching {
                    appContext.contentResolver.openFileDescriptor(Uri.parse(uriString), "r")?.detachFd()
                }.getOrNull()
                if (fd != null && fd >= 0) "fdclose://$fd" else "local://$uriString"
            }
            uriString.startsWith("file://") -> uriString.removePrefix("file://")
            else -> uriString
        }
    }

    // --- Reactive Cold Flows ---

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
    fun videoWidthFlow(): Flow<Long?> = mpv?.nodePropertyFlow("width")?.let { flow ->
        kotlinx.coroutines.flow.flow {
            flow.collect { emit(it.long) }
        }
    } ?: emptyFlow()
    fun videoHeightFlow(): Flow<Long?> = mpv?.nodePropertyFlow("height")?.let { flow ->
        kotlinx.coroutines.flow.flow {
            flow.collect { emit(it.long) }
        }
    } ?: emptyFlow()

    // --- Playback Controls ---

    suspend fun togglePlayPause() {
        mpv?.let { runCatching { it.commandAsync(MpvNode.command("cycle", "pause")) } }
    }

    suspend fun setPaused(paused: Boolean) {
        mpv?.let { runCatching { it.setPropertyAsync("pause", MpvNode.of(paused)) } }
    }

    suspend fun seekAbsolute(seconds: Double) {
        mpv?.let {
            runCatching { it.commandAsync(MpvNode.command("seek", seconds.coerceAtLeast(0.0), "absolute")) }
        }
    }

    suspend fun seekRelative(deltaSeconds: Double) {
        mpv?.let {
            runCatching { it.commandAsync(MpvNode.command("seek", deltaSeconds, "relative")) }
        }
    }

    suspend fun frameStepForward() {
        mpv?.let { runCatching { it.commandAsync(MpvNode.command("frame-step")) } }
    }

    suspend fun frameStepBackward() {
        mpv?.let { runCatching { it.commandAsync(MpvNode.command("frame-back-step")) } }
    }

    suspend fun setSpeed(speed: Double) {
        mpv?.let { runCatching { it.setPropertyAsync("speed", MpvNode.of(speed.coerceIn(0.25, 4.0))) } }
    }

    suspend fun setAudioTrack(trackId: Int?) {
        mpv?.let {
            val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
            runCatching { it.setPropertyAsync("aid", value) }
        }
    }

    suspend fun setSubTrack(trackId: Int?) {
        mpv?.let {
            val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
            runCatching { it.setPropertyAsync("sid", value) }
        }
    }

    suspend fun setSecondarySubTrack(trackId: Int?) {
        mpv?.let {
            val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
            runCatching { it.setPropertyAsync("secondary-sid", value) }
        }
    }

    suspend fun addExternalSubtitle(uriString: String) {
        val target = if (uriString.startsWith("content://")) "local://$uriString" else uriString
        mpv?.let { runCatching { it.commandAsync(MpvNode.command("sub-add", target, "select")) } }
    }

    suspend fun setAudioDelayMs(delayMs: Long) {
        mpv?.let { runCatching { it.setPropertyAsync("audio-delay", MpvNode.of(delayMs / 1000.0)) } }
    }

    suspend fun setSubDelayMs(delayMs: Long) {
        mpv?.let { runCatching { it.setPropertyAsync("sub-delay", MpvNode.of(delayMs / 1000.0)) } }
    }

    suspend fun applySubtitleStyle(fontSize: Int, borderSize: Float, pos: Int, charset: String) {
        val instance = mpv ?: return
        runCatching {
            instance.setPropertyAsync("sub-font-size", MpvNode.of(fontSize.coerceIn(20, 96).toLong()))
            instance.setPropertyAsync("sub-border-size", MpvNode.of(borderSize.coerceIn(0f, 8f).toDouble()))
            instance.setPropertyAsync("sub-pos", MpvNode.of(pos.coerceIn(30, 100).toLong()))
            val cp = if (charset == "auto") "auto" else charset
            instance.setPropertyAsync("sub-codepage", MpvNode.of(cp))
        }
    }

    /**
     * Soft-clipped 200% software volume boost using FFmpeg `alimiter` whenever volume > 100%.
     */
    suspend fun setBoostVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 200)
        currentBoostVolume = clamped
        val instance = mpv ?: return
        runCatching { instance.setPropertyAsync("volume", MpvNode.of(clamped.toLong())) }
        rebuildAudioFilterChain()
    }

    suspend fun setAudioEqState(state: AudioEqState) {
        currentAudioEq = state
        val instance = mpv ?: return
        runCatching {
            instance.setPropertyAsync(
                "audio-channels",
                MpvNode.of(if (state.monoDownmix) "mono" else "auto-safe"),
            )
        }
        rebuildAudioFilterChain()
    }

    private suspend fun rebuildAudioFilterChain() {
        val instance = mpv ?: return
        val filters = buildList {
            // Night Mode (Dialogue Boost): dynamic range compression for clear speech
            if (currentAudioEq.nightMode) {
                add("lavfi=[dynaudnorm=f=150:g=15:p=0.9:m=10.0]")
            }
            // 10-Band Equalizer
            if (currentAudioEq.enabled) {
                val eqParts = AudioEqState.FREQUENCIES.mapIndexedNotNull { idx, freq ->
                    val gain = currentAudioEq.bandsDb.getOrElse(idx) { 0 }
                    if (gain == 0) null else "equalizer=f=$freq:width_type=o:width=1:g=$gain"
                }
                if (eqParts.isNotEmpty()) {
                    add("lavfi=[${eqParts.joinToString(",")}]")
                }
            }
            // Soft-clipping limiter ONLY when volume boost > 100% (zero idle DSP cost)
            if (currentBoostVolume > 100) {
                add("lavfi=[alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50]")
            }
        }
        val afValue = filters.joinToString(",")
        runCatching { instance.setPropertyAsync("af", MpvNode.of(afValue)) }
    }

    suspend fun applyVideoEq(eq: VideoEqState) {
        val instance = mpv ?: return
        runCatching {
            instance.setPropertyAsync("brightness", MpvNode.of(eq.brightness.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("contrast", MpvNode.of(eq.contrast.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("saturation", MpvNode.of(eq.saturation.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("gamma", MpvNode.of(eq.gamma.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("hue", MpvNode.of(eq.hue.coerceIn(-100, 100).toLong()))
        }
    }

    suspend fun setVideoQualityMode(mode: VideoQualityMode, deband: Boolean) {
        currentQualityMode = mode
        val instance = mpv ?: return
        runCatching {
            if (mode == VideoQualityMode.QUALITY) {
                if (surfaceAttached) instance.setPropertyAsync("vo", MpvNode.of("gpu-next"))
                instance.setPropertyAsync("tone-mapping", MpvNode.of("bt.2446a"))
                instance.setPropertyAsync("hdr-compute-peak", MpvNode.of("auto"))
                instance.setPropertyAsync("scale", MpvNode.of("spline36"))
                instance.setPropertyAsync("dscale", MpvNode.of("mitchell"))
                instance.setPropertyAsync("cscale", MpvNode.of("spline36"))
            } else {
                if (surfaceAttached) instance.setPropertyAsync("vo", MpvNode.of("gpu"))
                instance.setPropertyAsync("scale", MpvNode.of("bilinear"))
            }
            instance.setPropertyAsync("deband", MpvNode.of(deband))
        }
    }

    suspend fun setHwDecMode(mode: HwDecMode) {
        mpv?.let { runCatching { it.setPropertyAsync("hwdec", MpvNode.of(mode.mpvValue)) } }
    }

    suspend fun setAudioOutputMode(mode: AudioOutputMode) {
        mpv?.let { runCatching { it.setPropertyAsync("ao", MpvNode.of(mode.mpvValue)) } }
    }

    suspend fun setCustomShader(path: String?, enabled: Boolean) {
        val instance = mpv ?: return
        runCatching {
            if (enabled && !path.isNullOrBlank() && File(path).isFile) {
                instance.commandAsync(MpvNode.command("change-list", "glsl-shaders", "set", path))
            } else {
                instance.commandAsync(MpvNode.command("change-list", "glsl-shaders", "clr", ""))
            }
        }
    }

    /**
     * Pinch-to-zoom mapping linear zoom factor (0.5x–4.0x) to mpv's log2 `video-zoom`.
     */
    suspend fun setZoomScale(scale: Float) {
        val clamped = scale.coerceIn(0.5f, 4.0f)
        val log2Zoom = ln(clamped.toDouble()) / ln(2.0)
        mpv?.let { runCatching { it.setPropertyAsync("video-zoom", MpvNode.of(log2Zoom)) } }
    }

    suspend fun applyAbLoop(loop: AbLoopState) {
        val instance = mpv ?: return
        runCatching {
            val aNode = loop.pointASec?.let { MpvNode.of(it) } ?: MpvNode.of("no")
            val bNode = loop.pointBSec?.let { MpvNode.of(it) } ?: MpvNode.of("no")
            instance.setPropertyAsync("ab-loop-a", aNode)
            instance.setPropertyAsync("ab-loop-b", bNode)
        }
    }

    suspend fun captureScreenshot(destPath: String, includeSubtitles: Boolean): Boolean {
        val instance = mpv ?: return false
        val mode = if (includeSubtitles) "subtitles" else "video"
        return runCatching {
            instance.commandAsync(MpvNode.command("screenshot-to-file", destPath, mode))
            File(destPath).exists()
        }.getOrDefault(false)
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

    // --- Synchronous Snapshot Reads ---

    fun getPositionSeconds(): Double = withLiveEngine { it.getPropertyDouble("time-pos") } ?: 0.0
    fun getDurationSeconds(): Double = withLiveEngine { it.getPropertyDouble("duration") } ?: 0.0
    fun getPaused(): Boolean = withLiveEngine { it.getPropertyBoolean("pause") } ?: true
    fun getSelectedAudioTrackId(): Int? = withLiveEngine { it.getPropertyInt("aid") }?.takeIf { it > 0 }
    fun getSelectedSubTrackId(): Int? = withLiveEngine { it.getPropertyInt("sid") }?.takeIf { it > 0 }
    fun getSelectedSecondarySubTrackId(): Int? =
        withLiveEngine { it.getPropertyInt("secondary-sid") }?.takeIf { it > 0 }
    fun getAudioDelayMs(): Long =
        ((withLiveEngine { it.getPropertyDouble("audio-delay") } ?: 0.0) * 1000.0).toLong()
    fun getSubDelayMs(): Long =
        ((withLiveEngine { it.getPropertyDouble("sub-delay") } ?: 0.0) * 1000.0).toLong()
    fun getSpeed(): Double = withLiveEngine { it.getPropertyDouble("speed") } ?: 1.0

    fun setVolumeDuckScale(factor: Float) {
        val target = (currentBoostVolume * factor).toInt().coerceIn(0, 200)
        withLiveEngine { it.setPropertyInt("volume", target) }
    }

    /**
     * Instant (<1 ms) Stage 1 metadata read from `mpv` for AdaptiveOrientationEngine.
     */
    fun getVideoParamsSnapshot(): VideoGeometryParams? = withLiveEngine { instance ->
        val w = instance.getPropertyInt("video-params/w") ?: 0
        val h = instance.getPropertyInt("video-params/h") ?: 0
        val aspect = (instance.getPropertyDouble("video-params/aspect") ?: 0.0).toFloat()
        val rotate = instance.getPropertyInt("video-params/rotate") ?: 0
        if (w <= 0 || h <= 0) null else VideoGeometryParams(w, h, aspect, rotate)
    }

    /**
     * Lightweight Stage 2 cropdetect probe: attaches FFmpeg `cropdetect` only for
     * a brief window while measuring active content bounds, then removes it completely
     * so ongoing playback incurs zero filter overhead.
     */
    fun enableCropDetectProbe() {
        withLiveEngine { instance ->
            instance.command(arrayOf("vf", "add", "@aethercrop:lavfi=[cropdetect=limit=24:round=2:reset=1]"))
        }
    }

    fun disableCropDetectProbe() {
        withLiveEngine { instance ->
            instance.command(arrayOf("vf", "remove", "@aethercrop"))
        }
    }

    fun readCropDetectSize(): Pair<Int, Int>? = withLiveEngine { instance ->
        val meta = instance.getPropertyNode("vf-metadata/aethercrop")
        val w = meta["lavfi.cropdetect.w"]?.string?.toIntOrNull()
            ?: meta["lavfi.cropdetect.w"]?.long?.toInt()
        val h = meta["lavfi.cropdetect.h"]?.string?.toIntOrNull()
            ?: meta["lavfi.cropdetect.h"]?.long?.toInt()
        if (w != null && h != null && w > 0 && h > 0) w to h else null
    }

    fun applyUpscalePreset(preset: com.aether.player.core.model.UpscalePreset) {
        synchronized(lifecycleLock) {
            val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
            if (instance == null) return
            applyUpscalePresetSync(instance, preset)
        }
    }

    /**
     * Dynamically adjusts `sub-margin-y` so subtitles never collide with the bottom HUD seekbar.
     */
    fun setSubMarginY(marginPx: Int) {
        withLiveEngine { instance ->
            instance.setPropertyInt("sub-margin-y", marginPx.coerceIn(16, 260))
        }
    }

    /**
     * Reads rich codec/container/HDR properties for the Video Properties & Codec Inspector modal.
     */
    fun getVideoInfoSnapshot(rawFilename: String, filePath: String, formattedSize: String): com.aether.player.core.model.VideoInfoSnapshot {
        val instance = synchronized(lifecycleLock) {
            if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        } ?: return com.aether.player.core.model.VideoInfoSnapshot(rawFilename = rawFilename, filePath = filePath, fileSize = formattedSize)

        return runCatching {
            val w = instance.getPropertyInt("video-params/w") ?: 0
            val h = instance.getPropertyInt("video-params/h") ?: 0
            val fpsVal = instance.getPropertyDouble("container-fps") ?: 0.0
            val vBitrate = instance.getPropertyDouble("video-bitrate") ?: 0.0
            val aBitrate = instance.getPropertyDouble("audio-bitrate") ?: 0.0
            val primaries = instance.getPropertyString("video-params/primaries").orEmpty()
            val gamma = instance.getPropertyString("video-params/gamma").orEmpty()
            val hdr = when {
                gamma.contains("pq", ignoreCase = true) -> "HDR10 / PQ"
                gamma.contains("hlg", ignoreCase = true) -> "HLG"
                primaries.contains("bt.2020", ignoreCase = true) -> "BT.2020 WCG"
                else -> "SDR"
            }
            val ch = instance.getPropertyInt("audio-params/channel-count") ?: 0
            val sr = instance.getPropertyInt("audio-params/samplerate") ?: 0

            com.aether.player.core.model.VideoInfoSnapshot(
                rawFilename = rawFilename.ifBlank { instance.getPropertyString("filename").orEmpty() },
                filePath = filePath.ifBlank { instance.getPropertyString("path").orEmpty() },
                container = instance.getPropertyString("file-format").orEmpty().uppercase(),
                videoCodec = instance.getPropertyString("video-codec").orEmpty(),
                videoProfile = instance.getPropertyString("video-params/pixelformat").orEmpty().uppercase(),
                resolution = if (w > 0 && h > 0) "${w} × ${h}" else "—",
                fps = if (fpsVal > 0.0) String.format(java.util.Locale.US, "%.2f fps", fpsVal) else "—",
                videoBitrate = if (vBitrate > 0.0) String.format(java.util.Locale.US, "%.1f Mbps", vBitrate / 1_000_000.0) else "—",
                colorPrimaries = primaries.uppercase().ifBlank { "—" },
                hdrFormat = hdr,
                hwdec = instance.getPropertyString("hwdec-current").orEmpty().ifBlank { "Software" },
                audioCodec = instance.getPropertyString("audio-codec-name").orEmpty().uppercase().ifBlank { "—" },
                audioChannels = if (ch > 0) "${ch} ch" else "—",
                audioSampleRate = if (sr > 0) "${sr / 1000} kHz" else "—",
                audioBitrate = if (aBitrate > 0.0) String.format(java.util.Locale.US, "%.0f kbps", aBitrate / 1000.0) else "—",
                fileSize = formattedSize,
            )
        }.getOrDefault(com.aether.player.core.model.VideoInfoSnapshot(rawFilename = rawFilename, filePath = filePath, fileSize = formattedSize))
    }

    override fun close() {
        val instance: MPVLib? = synchronized(lifecycleLock) {
            if (isDestroyedFlag.getAndSet(true)) return@synchronized null
            isInitializedFlag.set(false)
            surfaceAttached = false
            pendingSurface = null
            zeroVideoModeActive = false
            savedVideoTrackId = null
            val current = mpv
            mpv = null
            current
        }
        if (instance != null) {
            runCatching { instance.destroy() }
        }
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
                ChapterInfo(
                    index = index,
                    title = title,
                    startSeconds = time,
                    isSkipTarget = SeriesParser.isSkipChapterTitle(title),
                )
            }
        }
    }
}
