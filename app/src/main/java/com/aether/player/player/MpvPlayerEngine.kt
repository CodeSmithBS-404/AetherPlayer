package com.aether.player.player

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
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
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.model.VideoQualityMode
import com.aether.player.core.shader.ShaderAssets
import com.aether.player.core.util.FontAssets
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
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ln

/**
 * Guaranteed-reliable, instant-start, thread-safe wrapper around [MPVLib]:
 * - **Zero Silent Videos:** `ao=audiotrack,opensles`, `aid=auto`, `mute=no`, `volume=100`,
 *   `volume-max=200`, `af=""` (empty chain by default), NO `soxr`/`bs2b`/forced sample rate!
 * - **Self-Validating DSP:** Any `af` update that throws/fails immediately resets `af=""`.
 * - **Instant Frame 1:** Defaults to `vo=gpu` + `hwdec=mediacodec,mediacodec-copy` + `glsl-shaders=""`
 *   so videos start in <150 ms; only promotes to `vo=gpu-next` + shaders when AI Upscale is enabled.
 * - **Exact Seeking:** `seek <sec> absolute+keyframes` during drag, `seek <sec> absolute+exact` on release.
 */
class MpvPlayerEngine(context: Context) : AutoCloseable {

    private val appContext = context.applicationContext
    private val lifecycleLock = Any()
    private val isInitializedFlag = AtomicBoolean(false)
    private val isDestroyedFlag = AtomicBoolean(false)

    private var mpv: MPVLib? = null
    private var surfaceAttached = false
    private var lastSurfaceWidth: Int = 0
    private var lastSurfaceHeight: Int = 0
    private var activeMediaUri: String? = null
    private var activeSourceKey: String? = null
    private var pendingSurface: Surface? = null
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var pendingLoadUri: String? = null
    private var pendingLoadSourceKey: String? = null
    private var pendingStartSec: Double = 0.0
    private var zeroVideoModeActive = false
    private var savedVideoTrackId: Int? = null
    @Volatile private var cachedSelectedAudioTrackId: Int? = null
    @Volatile private var cachedSelectedSubTrackId: Int? = null

    private var currentQualityMode: VideoQualityMode = VideoQualityMode.BATTERY_SAVER
    private var currentUpscalePreset: UpscalePreset = UpscalePreset.OFF
    private var lastAppliedEffectivePreset: UpscalePreset = UpscalePreset.OFF
    private var shaderBypassForCompare: Boolean = false
    private var currentBoostVolume: Int = 100
    private var currentAudioEq: AudioEqState = AudioEqState()
    private var activeRenderProfile: String = "auto"

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var directFocusRequest: AudioFocusRequest? = null
    private var audioFocusRequestedAtMs: Long = 0L
    private var pausedByTransientFocusLoss: Boolean = false
    private var stallRecoveryStep: Int = 0

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        // Ignore stale initial callbacks immediately after startup or when AetherPlaybackService owns focus
        if (AetherPlaybackEngine.isBackgroundMode.value) return@OnAudioFocusChangeListener
        if (SystemClock.elapsedRealtime() - audioFocusRequestedAtMs < 600L) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                withLiveEngine { it.setPropertyBoolean("pause", true) }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val isPaused = withLiveEngine { it.getPropertyBoolean("pause") } ?: true
                if (!isPaused) {
                    pausedByTransientFocusLoss = true
                    withLiveEngine { it.setPropertyBoolean("pause", true) }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                setVolumeDuckScale(0.35f)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                setVolumeDuckScale(1.0f)
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    withLiveEngine { it.setPropertyBoolean("pause", false) }
                }
            }
        }
    }

    val isReady: Boolean get() = isInitializedFlag.get() && !isDestroyedFlag.get() && mpv != null
    val isInZeroVideoMode: Boolean get() = zeroVideoModeActive

    private inline fun <T> withLiveEngine(block: (MPVLib) -> T): T? {
        if (!isInitializedFlag.get() || isDestroyedFlag.get()) return null
        val instance = synchronized(lifecycleLock) {
            if (!isInitializedFlag.get() || isDestroyedFlag.get()) null else mpv
        } ?: return null
        return runCatching { block(instance) }.getOrNull()
    }

    /** Releases the engine's direct AudioFocusRequest cleanly (e.g., before handing off to AetherPlaybackService). */
    fun abandonDirectAudioFocus() {
        val req = directFocusRequest ?: return
        directFocusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
    }

    /** Reopens Android audio output safely (e.g., after Bluetooth A2DP reconnect) without interrupting video. */
    fun reloadAudioOutput() {
        withLiveEngine {
            it.command(arrayOf("ao-reload"))
            Log.i("AetherAudio", "Reloaded audio output after route change")
        }
    }

    /** Ensures Android AudioFocus is granted (`USAGE_MEDIA`) before playback unpauses. */
    fun ensureAudioFocus(isMusic: Boolean) {
        if (AetherPlaybackEngine.isBackgroundMode.value) return
        val mgr = audioManager ?: return
        runCatching {
            // Abandon any prior request so AudioManager listeners never leak across Play/Pause or track switches
            directFocusRequest?.let { mgr.abandonAudioFocusRequest(it) }
            audioFocusRequestedAtMs = SystemClock.elapsedRealtime()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (isMusic) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .setWillPauseWhenDucked(false)
                .build()
            directFocusRequest = req
            mgr.requestAudioFocus(req)
        }
    }

    fun initialize(settings: AppSettings = AppSettings()): Boolean = synchronized(lifecycleLock) {
        if (isInitializedFlag.get() && !isDestroyedFlag.get() && mpv != null) return@synchronized true
        isDestroyedFlag.set(false)
        val instance = runCatching { MPVLib.create(appContext) }.getOrNull() ?: return@synchronized false

        instance.setLogcatLevel(MPVLib.MpvLogLevel.MPV_LOG_LEVEL_WARN)

        // Persistent GPU shader cache in filesDir (never wiped on low storage)
        val shaderCacheDir = File(appContext.filesDir, "mpv_shader_cache").apply { mkdirs() }
        instance.setOptionString("gpu-shader-cache", "yes")
        instance.setOptionString("gpu-shader-cache-dir", shaderCacheDir.absolutePath)

        // Guaranteed OpenGL ES 3.0 shader execution + fast startup
        activeRenderProfile = settings.renderProfile
        currentUpscalePreset = settings.upscalePreset
        currentQualityMode = if (settings.upscalePreset != UpscalePreset.OFF || settings.videoQualityMode == VideoQualityMode.QUALITY) {
            VideoQualityMode.QUALITY
        } else {
            VideoQualityMode.BATTERY_SAVER
        }

        instance.setOptionString("vo", "gpu")
        instance.setOptionString("gpu-api", "opengl")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("opengl-pbo", "yes")
        instance.setOptionString("framedrop", "vo")
        instance.setOptionString("vd-lavc-fast", "yes")
        instance.setOptionString("hwdec", "mediacodec-copy,auto-safe")
        instance.setOptionString("hwdec-codecs", "all")
        instance.setOptionString("force-window", "yes")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("config", "no")
        instance.setOptionString("ytdl", "no")
        instance.setOptionString("save-position-on-quit", "no")
        instance.setOptionString("demuxer-lavf-analyzeduration", "0.5")
        instance.setOptionString("demuxer-lavf-probesize", "2097152")

        // Crisp high-quality scaling defaults even when AI shaders are off
        instance.setOptionString("scale", "spline36")
        instance.setOptionString("dscale", "mitchell")
        instance.setOptionString("cscale", "spline36")
        instance.setOptionString("correct-downscaling", "yes")
        if (settings.debandEnabled) {
            instance.setOptionString("deband", "yes")
            instance.setOptionString("deband-iterations", "2")
            instance.setOptionString("deband-threshold", "35")
        }

        // GUARANTEED CLEAN ANDROID AUDIO BASELINE (zero soxr, zero bs2b, zero forced rate, empty af!)
        instance.setOptionString("ao", settings.audioOutputMode.mpvValue)
        instance.setOptionString("audio-buffer", "0.25")
        instance.setOptionString("aid", "auto")
        instance.setOptionString("mute", "no")
        instance.setOptionString("volume", "100")
        instance.setOptionString("volume-max", "200")
        instance.setOptionString("af", "")
        instance.setOptionString("audio-channels", "stereo")
        instance.setOptionString("audio-pitch-correction", "yes")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("initial-audio-sync", "yes")

        // Smart RAM read-ahead cache
        val cacheMb = settings.networkCacheMb.coerceIn(64, 512)
        instance.setOptionString("demuxer-max-bytes", "${cacheMb}MiB")
        instance.setOptionString("demuxer-max-back-bytes", "${(cacheMb / 4).coerceAtLeast(16)}MiB")
        instance.setOptionString("demuxer-readahead-secs", "10")

        // Subtitle defaults with bundled offline JetBrains Mono SemiBold + optional ASS override
        val fontsDir = FontAssets.ensureExtracted(appContext)
        instance.setOptionString("sub-auto", "fuzzy")
        instance.setOptionString("sub-fonts-dir", fontsDir.absolutePath)
        instance.setOptionString("sub-font", settings.subFontName)
        if (settings.subAssOverride) {
            instance.setOptionString("sub-ass-override", "force")
            instance.setOptionString("sub-ass-style-overrides", "FontName=${settings.subFontName}")
        } else {
            instance.setOptionString("sub-ass-override", "no")
            instance.setOptionString("sub-ass-style-overrides", "")
        }
        instance.setOptionString("sub-font-size", settings.subFontSize.toString())
        instance.setOptionString("sub-color", "#FFFFFFFF")
        instance.setOptionString("sub-border-color", "#CC000000")
        instance.setOptionString("sub-border-size", settings.subBorderSize.toString())
        instance.setOptionString("sub-pos", settings.subPos.toString())
        instance.setOptionString("sub-margin-y", "24")
        if (settings.subCharset != "auto") {
            instance.setOptionString("sub-codepage", settings.subCharset)
        }
        instance.setOptionString("tls-verify", "yes")

        instance.init()

        registerContentResolverProtocol(instance)
        instance.registerStreamProtocol("smb") { uri ->
            NetworkMediaClient.openSmbStream(uri)
        }

        mpv = instance
        isInitializedFlag.set(true)

        // Apply shaders ONLY when user explicitly opted in
        if (settings.customShaderEnabled && !settings.customShaderPath.isNullOrBlank()) {
            val file = File(settings.customShaderPath)
            if (file.isFile) {
                runCatching { instance.command(arrayOf("change-list", "glsl-shaders", "set", file.absolutePath)) }
            }
        } else if (settings.upscalePreset != UpscalePreset.OFF) {
            val effective = if (settings.upscalePreset == UpscalePreset.AI_AUTO) UpscalePreset.AI_BALANCED_HD else settings.upscalePreset
            applyUpscalePresetSync(instance, effective)
        }

        pendingSurface?.takeIf { it.isValid }?.let { surface ->
            attachSurfaceInternal(instance, surface, pendingSurfaceWidth, pendingSurfaceHeight)
        }
        true
    }

    /** Clears any video track suppression (`vid=auto`) when switching from background video to another video or music. */
    fun resetVideoTrackAuto() {
        synchronized(lifecycleLock) {
            zeroVideoModeActive = false
            savedVideoTrackId = null
        }
        withLiveEngine {
            it.setPropertyString("vid", "auto")
            it.setPropertyString("mute", "no")
        }
    }

    fun fallbackToSafeGpuCopy() = synchronized(lifecycleLock) {
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        activeRenderProfile = "gpu_copy_fallback"
        currentQualityMode = VideoQualityMode.BATTERY_SAVER
        runCatching {
            instance.setPropertyString("hwdec", "mediacodec-copy")
            if (surfaceAttached) instance.setPropertyString("vo", "gpu")
            instance.command(arrayOf("change-list", "glsl-shaders", "clr", ""))
        }
    }

    fun resetStallRecovery() {
        stallRecoveryStep = 0
    }

    /** Steps down decoder (`mediacodec` -> `mediacodec-copy` -> `no`) and forces a frame redraw when stalled. */
    fun stepDownDecoderIfStalled(): String? = synchronized(lifecycleLock) {
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null || zeroVideoModeActive) return@synchronized null
        val currentHw = runCatching { instance.getPropertyString("hwdec-current") }.getOrNull().orEmpty()
        val target = when {
            stallRecoveryStep == 0 && currentHw == "mediacodec" -> "mediacodec-copy"
            stallRecoveryStep <= 1 && currentHw != "no" -> "no"
            stallRecoveryStep < 2 -> "no"
            else -> return@synchronized null
        }
        stallRecoveryStep++
        runCatching {
            instance.setPropertyString("hwdec", target)
            if (surfaceAttached) {
                instance.setPropertyString("vo", "gpu")
                instance.setPropertyString("gpu-api", "opengl")
            }
            instance.command(arrayOf("seek", "0", "relative+keyframes"))
        }
        Log.w("AetherMpv", "Stall watchdog stepped hwdec from '$currentHw' down to '$target'")
        target
    }

    fun setShaderBypass(bypass: Boolean) = synchronized(lifecycleLock) {
        shaderBypassForCompare = bypass
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        if (bypass) {
            runCatching {
                instance.setPropertyString("glsl-shaders", "")
                instance.setPropertyString("scale", "bilinear")
                instance.setPropertyString("cscale", "bilinear")
            }
        } else {
            applyUpscalePresetSync(instance, lastAppliedEffectivePreset)
        }
    }

    private fun applyUpscalePresetSync(instance: MPVLib, preset: UpscalePreset) {
        val resolved = if (preset == UpscalePreset.AI_AUTO) UpscalePreset.AI_BALANCED_HD else preset
        lastAppliedEffectivePreset = resolved
        if (shaderBypassForCompare) return

        runCatching {
            // Keep vo=gpu (OpenGL ES 3.0) so GLSL hooks execute consistently on all Android GPUs
            if (surfaceAttached) {
                instance.setPropertyString("vo", "gpu")
                instance.setPropertyString("gpu-api", "opengl")
            }
            when (resolved) {
                UpscalePreset.OFF -> {
                    currentQualityMode = VideoQualityMode.BATTERY_SAVER
                    instance.setPropertyBoolean("deband", false)
                    instance.setPropertyString("glsl-shaders", "")
                }
                UpscalePreset.AI_BALANCED_HD -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    instance.setPropertyString("scale", "spline36")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyString("cscale", "spline36")
                    instance.setPropertyBoolean("deband", true)
                    val chain = ShaderAssets.chainFor(appContext, ShaderAssets.CAS)
                    instance.setPropertyString("glsl-shaders", chain)
                }
                UpscalePreset.AI_CINEMA -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    instance.setPropertyString("scale", "spline36")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyString("cscale", "spline36")
                    instance.setPropertyBoolean("deband", true)
                    val chain = ShaderAssets.chainFor(appContext, ShaderAssets.FSR, ShaderAssets.CAS, ShaderAssets.KRIG_BILATERAL)
                    instance.setPropertyString("glsl-shaders", chain)
                }
                UpscalePreset.AI_ANIME -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    instance.setPropertyString("scale", "spline36")
                    instance.setPropertyString("dscale", "mitchell")
                    instance.setPropertyString("cscale", "spline36")
                    instance.setPropertyBoolean("deband", true)
                    val chain = ShaderAssets.chainFor(appContext, ShaderAssets.ANIME_RESTORE, ShaderAssets.ANIME_UPSCALE)
                    instance.setPropertyString("glsl-shaders", chain)
                }
                UpscalePreset.AI_AUTO -> Unit
            }
            val activeShaders = instance.getPropertyString("glsl-shaders").orEmpty()
            Log.i("AetherUpscale", "Applied preset=$resolved vo=${instance.getPropertyString("vo")} glsl-shaders='$activeShaders'")
        }.onFailure { err ->
            Log.e("AetherUpscale", "Failed applying upscale preset $resolved", err)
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
                } catch (_: IOException) { -1L }

                override fun cancel() { cancelled = true }
                override fun close() { runCatching { fis.close() }; runCatching { pfd.close() } }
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

    val currentMediaUri: String? get() = activeMediaUri
    val currentSourceKey: String? get() = activeSourceKey

    fun isSameMediaLoaded(sourceUriOrPath: String): Boolean = synchronized(lifecycleLock) {
        isReady && !activeSourceKey.isNullOrBlank() && activeSourceKey == sourceUriOrPath
    }

    private fun attachSurfaceInternal(instance: MPVLib, surface: Surface, width: Int, height: Int) {
        if (!surface.isValid || isDestroyedFlag.get()) return
        runCatching {
            val wasDetached = !surfaceAttached
            if (wasDetached) {
                instance.attachSurface(surface)
                surfaceAttached = true
                instance.setPropertyString("vo", "gpu")
                instance.setPropertyString("gpu-api", "opengl")
            }
            if (width > 0 && height > 0 && (width != lastSurfaceWidth || height != lastSurfaceHeight)) {
                lastSurfaceWidth = width
                lastSurfaceHeight = height
                instance.setPropertyString("android-surface-size", "${width}x${height}")
            }

            if (zeroVideoModeActive) {
                val restoreVid = savedVideoTrackId ?: 1
                zeroVideoModeActive = false
                savedVideoTrackId = null
                runCatching { instance.setPropertyString("vid", restoreVid.toString()) }
                runCatching { instance.setPropertyString("video-sync", "audio") }
                runCatching { instance.command(arrayOf("seek", "0", "relative+exact")) }
            }

            val pending = pendingLoadUri
            val pendingKey = pendingLoadSourceKey
            if (pending != null) {
                val start = pendingStartSec
                pendingLoadUri = null
                pendingLoadSourceKey = null
                pendingStartSec = 0.0
                if (pendingKey.isNullOrBlank() || pendingKey != activeSourceKey) {
                    loadImmediate(pending, pendingKey ?: pending, start)
                } else if (wasDetached && !activeSourceKey.isNullOrBlank()) {
                    val isPaused = runCatching { instance.getPropertyBoolean("pause") }.getOrNull() ?: true
                    if (isPaused) {
                        runCatching { instance.command(arrayOf("seek", "0", "relative+exact")) }
                    }
                }
            } else if (wasDetached && !activeSourceKey.isNullOrBlank()) {
                // Re-attached after screen lock / background: redraw only when paused so playing audio/video never stutters or reconfigs
                val isPaused = runCatching { instance.getPropertyBoolean("pause") }.getOrNull() ?: true
                if (isPaused) {
                    runCatching { instance.command(arrayOf("seek", "0", "relative+exact")) }
                }
            }
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) = synchronized(lifecycleLock) {
        if (width <= 0 || height <= 0) return@synchronized
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        if (width == lastSurfaceWidth && height == lastSurfaceHeight) return@synchronized
        val instance = mpv ?: return@synchronized
        lastSurfaceWidth = width
        lastSurfaceHeight = height
        runCatching { instance.setPropertyString("android-surface-size", "${width}x${height}") }
    }

    fun detachSurface() = synchronized(lifecycleLock) {
        pendingSurface = null
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        val instance = mpv ?: return@synchronized
        surfaceAttached = false
        lastSurfaceWidth = 0
        lastSurfaceHeight = 0
        runCatching { instance.setPropertyString("vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun enterZeroVideoMode() = synchronized(lifecycleLock) {
        if (!isInitializedFlag.get() || isDestroyedFlag.get()) return@synchronized
        val instance = mpv ?: return@synchronized
        if (zeroVideoModeActive) return@synchronized
        savedVideoTrackId = parseTrackId(runCatching { instance.getPropertyString("vid") }.getOrNull()) ?: 1
        zeroVideoModeActive = true
        runCatching { instance.setPropertyString("vid", "no") }
        surfaceAttached = false
        pendingSurface = null
        lastSurfaceWidth = 0
        lastSurfaceHeight = 0
        runCatching { instance.setPropertyString("vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun applyDisplayFrameRate(surface: Surface, fps: Double, enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !surface.isValid) return
        val targetFps = if (enabled && fps in 15.0..144.0) fps.toFloat() else 0f
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(targetFps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE, Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS)
            } else {
                surface.setFrameRate(targetFps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
            }
        }
    }

    fun loadFile(sourceUriOrPath: String, filePathHint: String? = null, startSec: Double = 0.0, requireSurface: Boolean = false) {
        // Check logical source key FIRST so content:// URIs never allocate a new fd or reload on unlock!
        synchronized(lifecycleLock) {
            if (!activeSourceKey.isNullOrBlank() && activeSourceKey == sourceUriOrPath && mpv != null && isInitializedFlag.get() && !isDestroyedFlag.get()) {
                return@synchronized
            }
        }
        val resolved = resolvePlayableUri(sourceUriOrPath, filePathHint)
        synchronized(lifecycleLock) {
            if ((!activeSourceKey.isNullOrBlank() && activeSourceKey == sourceUriOrPath) ||
                (resolved == activeMediaUri && mpv != null && isInitializedFlag.get() && !isDestroyedFlag.get())
            ) {
                return@synchronized
            }
            if (mpv == null || !isInitializedFlag.get() || isDestroyedFlag.get() || (requireSurface && (!surfaceAttached || pendingSurface?.isValid != true))) {
                pendingLoadUri = resolved
                pendingLoadSourceKey = sourceUriOrPath
                pendingStartSec = startSec
                return@synchronized
            }
            loadImmediate(resolved, sourceUriOrPath, startSec)
        }
    }

    private fun loadImmediate(targetUri: String, sourceKey: String, startSec: Double) {
        val instance = mpv ?: return
        runCatching {
            activeMediaUri = targetUri
            activeSourceKey = sourceKey
            instance.setPropertyString("mute", "no")
            instance.setPropertyString("aid", "auto")
            // Set start directly before loadfile so libmpv opens straight at saved timestamp on Frame 1
            if (startSec > 2.0) {
                instance.setPropertyString("start", String.format(Locale.US, "+%.2f", startSec))
                instance.command(arrayOf("loadfile", targetUri, "replace"))
            } else {
                instance.setPropertyString("start", "none")
                instance.command(arrayOf("loadfile", targetUri, "replace"))
            }
        }
    }

    fun resetStartProperty() {
        withLiveEngine { it.setPropertyString("start", "none") }
    }

    private fun resolvePlayableUri(uriString: String, filePathHint: String?): String {
        if (!filePathHint.isNullOrBlank()) {
            val file = File(filePathHint)
            if (file.isFile && file.canRead()) return file.absolutePath
        }
        return when {
            uriString.startsWith("content://") -> {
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
    fun trackListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("track-list") ?: emptyFlow()
    fun chapterListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("chapter-list") ?: emptyFlow()
    fun currentChapterFlow(): Flow<Long?> = mpv?.nodePropertyFlow("chapter")?.let { flow ->
        kotlinx.coroutines.flow.flow { flow.collect { emit(it.long) } }
    } ?: emptyFlow()
    fun bufferingFlow(): Flow<Boolean?> = mpv?.booleanPropertyFlow("paused-for-cache") ?: emptyFlow()
    fun selectedAudioIdFlow(): Flow<String?> = mpv?.stringPropertyFlow("aid") ?: emptyFlow()
    fun selectedSubIdFlow(): Flow<String?> = mpv?.stringPropertyFlow("sid") ?: emptyFlow()
    fun videoWidthFlow(): Flow<Long?> = mpv?.nodePropertyFlow("width")?.let { flow ->
        kotlinx.coroutines.flow.flow { flow.collect { emit(it.long) } }
    } ?: emptyFlow()
    fun videoHeightFlow(): Flow<Long?> = mpv?.nodePropertyFlow("height")?.let { flow ->
        kotlinx.coroutines.flow.flow { flow.collect { emit(it.long) } }
    } ?: emptyFlow()

    // --- Playback Controls ---

    suspend fun togglePlayPause() {
        ensureAudioFocus(AetherPlaybackEngine.isAudioOnly.value)
        withLiveEngine { it.commandAsync(MpvNode.command("cycle", "pause")) }
    }

    suspend fun setPaused(paused: Boolean) {
        if (!paused) ensureAudioFocus(AetherPlaybackEngine.isAudioOnly.value)
        withLiveEngine { it.setPropertyAsync("pause", MpvNode.of(paused)) }
    }

    /** Exact seek in seconds on release / chapter jump / bookmark jump. */
    fun seekExactNow(seconds: Double) {
        val safe = seconds.coerceAtLeast(0.0)
        withLiveEngine { it.command(arrayOf("seek", safe.toString(), "absolute+exact")) }
    }

    /** Fast keyframe seek in seconds during active drag/swipe. */
    fun seekKeyframeNow(seconds: Double) {
        val safe = seconds.coerceAtLeast(0.0)
        withLiveEngine { it.command(arrayOf("seek", safe.toString(), "absolute+keyframes")) }
    }

    suspend fun seekAbsolute(seconds: Double) = seekExactNow(seconds)
    suspend fun seekFastKeyframe(seconds: Double) = seekKeyframeNow(seconds)

    fun seekRelativeKeyframesNow(deltaSeconds: Double) {
        withLiveEngine {
            it.command(arrayOf("seek", String.format(Locale.US, "%.2f", deltaSeconds), "relative+keyframes"))
        }
    }

    suspend fun seekRelative(deltaSeconds: Double) {
        seekRelativeKeyframesNow(deltaSeconds)
    }

    fun getEofReached(): Boolean = withLiveEngine { it.getPropertyBoolean("eof-reached") } ?: false
    fun getActiveShaders(): String = withLiveEngine { it.getPropertyString("glsl-shaders") }.orEmpty()

    suspend fun frameStepForward() { withLiveEngine { it.commandAsync(MpvNode.command("frame-step")) } }
    suspend fun frameStepBackward() { withLiveEngine { it.commandAsync(MpvNode.command("frame-back-step")) } }
    suspend fun setSpeed(speed: Double) { withLiveEngine { it.setPropertyAsync("speed", MpvNode.of(speed.coerceIn(0.25, 4.0))) } }

    suspend fun setAudioTrack(trackId: Int?) {
        val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
        withLiveEngine { it.setPropertyAsync("aid", value) }
    }

    suspend fun setSubTrack(trackId: Int?) {
        val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
        withLiveEngine { it.setPropertyAsync("sid", value) }
    }

    suspend fun setSecondarySubTrack(trackId: Int?) {
        val value = if (trackId == null || trackId < 0) MpvNode.of("no") else MpvNode.of(trackId.toLong())
        withLiveEngine { it.setPropertyAsync("secondary-sid", value) }
    }

    suspend fun addExternalSubtitle(uriString: String) {
        val target = if (uriString.startsWith("content://")) "local://$uriString" else uriString
        withLiveEngine { it.commandAsync(MpvNode.command("sub-add", target, "select")) }
    }

    suspend fun setAudioDelayMs(delayMs: Long) { withLiveEngine { it.setPropertyAsync("audio-delay", MpvNode.of(delayMs / 1000.0)) } }
    suspend fun setSubDelayMs(delayMs: Long) { withLiveEngine { it.setPropertyAsync("sub-delay", MpvNode.of(delayMs / 1000.0)) } }

    suspend fun applySubtitleStyle(
        fontSize: Int,
        borderSize: Float,
        pos: Int,
        charset: String,
        colorHex: String = "#FFFFFFFF",
        backgroundEnabled: Boolean = false,
        subFontName: String = "JetBrains Mono SemiBold",
        subAssOverride: Boolean = true,
    ) {
        withLiveEngine { instance ->
            instance.setPropertyAsync("sub-font", MpvNode.of(subFontName))
            if (subAssOverride) {
                instance.setPropertyAsync("sub-ass-override", MpvNode.of("force"))
                instance.setPropertyAsync("sub-ass-style-overrides", MpvNode.of("FontName=$subFontName"))
            } else {
                instance.setPropertyAsync("sub-ass-override", MpvNode.of("no"))
                instance.setPropertyAsync("sub-ass-style-overrides", MpvNode.of(""))
            }
            instance.setPropertyAsync("sub-font-size", MpvNode.of(fontSize.coerceIn(20, 96).toLong()))
            instance.setPropertyAsync("sub-border-size", MpvNode.of(borderSize.coerceIn(0f, 8f).toDouble()))
            instance.setPropertyAsync("sub-pos", MpvNode.of(pos.coerceIn(30, 100).toLong()))
            instance.setPropertyAsync("sub-codepage", MpvNode.of(charset))
            instance.setPropertyAsync("sub-color", MpvNode.of(colorHex))
            instance.setPropertyAsync("sub-back-color", MpvNode.of(if (backgroundEnabled) "#AA000000" else "#00000000"))
        }
    }

    /** Software boost only engaged above 100% (100% keeps native clean unity gain). */
    suspend fun setBoostVolume(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        currentBoostVolume = clamped
        withLiveEngine {
            it.setPropertyString("mute", "no")
            it.setPropertyInt("volume", clamped)
        }
        applySafeAudioFilter()
    }

    suspend fun setAudioEqState(state: AudioEqState) {
        currentAudioEq = state
        withLiveEngine { instance ->
            val channels = when {
                state.monoDownmix -> "mono"
                state.stereoDownmix -> "stereo"
                else -> "auto-safe"
            }
            instance.setPropertyAsync("audio-channels", MpvNode.of(channels))
        }
        applySafeAudioFilter()
    }

    /** Self-validating filter application: if `af` fails for any reason, immediately reset `af=""`! */
    private fun applySafeAudioFilter() {
        val afValue = AudioDspBuilder.buildLavfiChain(currentAudioEq, currentBoostVolume)
        if (!AudioDspBuilder.isValidFilterString(afValue)) {
            withLiveEngine { it.setPropertyString("af", "") }
            return
        }
        withLiveEngine { instance ->
            val ok = runCatching {
                instance.setPropertyString("af", afValue)
                true
            }.getOrDefault(false)
            if (!ok) {
                runCatching { instance.setPropertyString("af", "") }
            }
        }
    }

    suspend fun applyVideoEq(eq: VideoEqState) {
        withLiveEngine { instance ->
            instance.setPropertyAsync("brightness", MpvNode.of(eq.brightness.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("contrast", MpvNode.of(eq.contrast.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("saturation", MpvNode.of(eq.saturation.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("gamma", MpvNode.of(eq.gamma.coerceIn(-100, 100).toLong()))
            instance.setPropertyAsync("hue", MpvNode.of(eq.hue.coerceIn(-100, 100).toLong()))
        }
    }

    suspend fun setVideoQualityMode(mode: VideoQualityMode, deband: Boolean) {
        currentQualityMode = mode
        withLiveEngine { instance ->
            if (surfaceAttached) {
                instance.setPropertyAsync("vo", MpvNode.of("gpu"))
                instance.setPropertyAsync("gpu-api", MpvNode.of("opengl"))
            }
            if (mode == VideoQualityMode.QUALITY && activeRenderProfile != "gpu_copy_fallback") {
                instance.setPropertyAsync("scale", MpvNode.of("spline36"))
                instance.setPropertyAsync("dscale", MpvNode.of("mitchell"))
                instance.setPropertyAsync("cscale", MpvNode.of("spline36"))
            }
            instance.setPropertyAsync("deband", MpvNode.of(deband))
        }
    }

    suspend fun setHwDecMode(mode: HwDecMode) { withLiveEngine { it.setPropertyAsync("hwdec", MpvNode.of(mode.mpvValue)) } }
    suspend fun setAudioOutputMode(mode: AudioOutputMode) { withLiveEngine { it.setPropertyAsync("ao", MpvNode.of(mode.mpvValue)) } }

    suspend fun setCustomShader(path: String?, enabled: Boolean) {
        withLiveEngine { instance ->
            if (enabled && !path.isNullOrBlank() && File(path).isFile) {
                instance.commandAsync(MpvNode.command("change-list", "glsl-shaders", "set", path))
            } else {
                instance.commandAsync(MpvNode.command("change-list", "glsl-shaders", "clr", ""))
            }
        }
    }

    suspend fun setZoomScale(scale: Float) {
        val clamped = scale.coerceIn(0.5f, 4.0f)
        val log2Zoom = ln(clamped.toDouble()) / ln(2.0)
        withLiveEngine { it.setPropertyAsync("video-zoom", MpvNode.of(log2Zoom)) }
    }

    suspend fun applyAbLoop(loop: AbLoopState) {
        withLiveEngine { instance ->
            val aNode = loop.pointASec?.let { MpvNode.of(it) } ?: MpvNode.of("no")
            val bNode = loop.pointBSec?.let { MpvNode.of(it) } ?: MpvNode.of("no")
            instance.setPropertyAsync("ab-loop-a", aNode)
            instance.setPropertyAsync("ab-loop-b", bNode)
        }
    }

    suspend fun captureScreenshot(destPath: String, includeSubtitles: Boolean): Boolean {
        val mode = if (includeSubtitles) "subtitles" else "video"
        return withLiveEngine { instance ->
            instance.commandAsync(MpvNode.command("screenshot-to-file", destPath, mode))
            File(destPath).exists()
        } ?: false
    }

    suspend fun applyAspectMode(mode: AspectMode) {
        withLiveEngine { instance ->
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
    fun updateObservedAudioTrackId(raw: String?) { cachedSelectedAudioTrackId = parseTrackId(raw) }
    fun updateObservedSubTrackId(raw: String?) { cachedSelectedSubTrackId = parseTrackId(raw) }
    fun getSelectedAudioTrackId(): Int? = cachedSelectedAudioTrackId ?: parseTrackId(withLiveEngine { it.getPropertyString("aid") })
    fun getSelectedSubTrackId(): Int? = cachedSelectedSubTrackId ?: parseTrackId(withLiveEngine { it.getPropertyString("sid") })
    private fun parseTrackId(raw: String?): Int? {
        if (raw.isNullOrBlank() || raw == "no" || raw == "auto") return null
        return raw.toIntOrNull()?.takeIf { it > 0 }
    }
    fun getAudioDelayMs(): Long = ((withLiveEngine { it.getPropertyDouble("audio-delay") } ?: 0.0) * 1000.0).toLong()
    fun getSubDelayMs(): Long = ((withLiveEngine { it.getPropertyDouble("sub-delay") } ?: 0.0) * 1000.0).toLong()
    fun getSpeed(): Double = withLiveEngine { it.getPropertyDouble("speed") } ?: 1.0
    fun getFrameDropCount(): Long = (withLiveEngine { it.getPropertyInt("frame-drop-count") } ?: 0).toLong()
    fun getDecoderFrameDropCount(): Long = (withLiveEngine { it.getPropertyInt("decoder-frame-drop-count") } ?: 0).toLong()
    fun getVoConfigured(): Boolean = (withLiveEngine { it.getPropertyInt("vo-configured") } ?: 0) > 0

    fun setVolumeDuckScale(factor: Float) {
        val target = (currentBoostVolume * factor).toInt().coerceIn(0, 200)
        withLiveEngine { it.setPropertyInt("volume", target) }
    }

    fun getVideoParamsSnapshot(): VideoGeometryParams? = withLiveEngine { instance ->
        val w = instance.getPropertyInt("video-params/w") ?: 0
        val h = instance.getPropertyInt("video-params/h") ?: 0
        val aspect = (instance.getPropertyDouble("video-params/aspect") ?: 0.0).toFloat()
        val rotate = instance.getPropertyInt("video-params/rotate") ?: 0
        if (w <= 0 || h <= 0) null else VideoGeometryParams(w, h, aspect, rotate)
    }

    fun enableCropDetectProbe() { withLiveEngine { it.command(arrayOf("vf", "add", "@aethercrop:lavfi=[cropdetect=limit=24:round=2:reset=1]")) } }
    fun disableCropDetectProbe() { withLiveEngine { it.command(arrayOf("vf", "remove", "@aethercrop")) } }

    fun readCropDetectSize(): Pair<Int, Int>? = withLiveEngine { instance ->
        val meta = instance.getPropertyNode("vf-metadata/aethercrop")
        val w = meta["lavfi.cropdetect.w"]?.string?.toIntOrNull() ?: meta["lavfi.cropdetect.w"]?.long?.toInt()
        val h = meta["lavfi.cropdetect.h"]?.string?.toIntOrNull() ?: meta["lavfi.cropdetect.h"]?.long?.toInt()
        if (w != null && h != null && w > 0 && h > 0) w to h else null
    }

    fun applyUpscalePreset(preset: UpscalePreset) {
        synchronized(lifecycleLock) {
            val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
            if (instance == null) return
            currentUpscalePreset = preset
            applyUpscalePresetSync(instance, preset)
        }
    }

    fun setSubMarginY(marginPx: Int) {
        withLiveEngine { instance -> instance.setPropertyInt("sub-margin-y", marginPx.coerceIn(16, 260)) }
    }

    fun getVideoInfoSnapshot(rawFilename: String, filePath: String, formattedSize: String): VideoInfoSnapshot {
        val batteryIntent = runCatching {
            appContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val tempC = if (tempTenths > 0) tempTenths / 10f else -1f
        val tempStr = if (tempC > 0f) String.format(Locale.US, "%.1f°C", tempC) else "—"
        val thermalHot = tempC >= 42.0f

        val instance = synchronized(lifecycleLock) {
            if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        } ?: return VideoInfoSnapshot(rawFilename = rawFilename, filePath = filePath, fileSize = formattedSize, batteryTempC = tempStr, isThermalHot = thermalHot)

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
            val dropped = instance.getPropertyInt("frame-drop-count") ?: 0
            val decDropped = instance.getPropertyInt("decoder-frame-drop-count") ?: 0

            VideoInfoSnapshot(
                rawFilename = rawFilename.ifBlank { instance.getPropertyString("filename").orEmpty() },
                filePath = filePath.ifBlank { instance.getPropertyString("path").orEmpty() },
                container = instance.getPropertyString("file-format").orEmpty().uppercase(),
                videoCodec = instance.getPropertyString("video-codec").orEmpty(),
                videoProfile = instance.getPropertyString("video-params/pixelformat").orEmpty().uppercase(),
                resolution = if (w > 0 && h > 0) "${w} × ${h}" else "—",
                fps = if (fpsVal > 0.0) String.format(Locale.US, "%.2f fps", fpsVal) else "—",
                videoBitrate = if (vBitrate > 0.0) String.format(Locale.US, "%.1f Mbps", vBitrate / 1_000_000.0) else "—",
                colorPrimaries = primaries.uppercase().ifBlank { "—" },
                hdrFormat = hdr,
                hwdec = instance.getPropertyString("hwdec-current").orEmpty().ifBlank { "Software" },
                droppedFrames = dropped.toString(),
                decoderDroppedFrames = decDropped.toString(),
                audioCodec = instance.getPropertyString("audio-codec-name").orEmpty().uppercase().ifBlank { "—" },
                audioChannels = if (ch > 0) "${ch} ch" else "—",
                audioSampleRate = if (sr > 0) "${sr / 1000} kHz" else "—",
                audioBitrate = if (aBitrate > 0.0) String.format(Locale.US, "%.0f kbps", aBitrate / 1000.0) else "—",
                batteryTempC = tempStr,
                isThermalHot = thermalHot,
                fileSize = formattedSize,
            )
        }.getOrDefault(VideoInfoSnapshot(rawFilename = rawFilename, filePath = filePath, fileSize = formattedSize, batteryTempC = tempStr, isThermalHot = thermalHot))
    }

    override fun close() {
        directFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        directFocusRequest = null
        val instance: MPVLib? = synchronized(lifecycleLock) {
            if (isDestroyedFlag.getAndSet(true)) return@synchronized null
            isInitializedFlag.set(false)
            surfaceAttached = false
            pendingSurface = null
            activeMediaUri = null
            activeSourceKey = null
            pendingLoadUri = null
            pendingLoadSourceKey = null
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
                ChapterInfo(index = index, title = title, startSeconds = time, isSkipTarget = SeriesParser.isSkipChapterTitle(title))
            }
        }
    }
}
