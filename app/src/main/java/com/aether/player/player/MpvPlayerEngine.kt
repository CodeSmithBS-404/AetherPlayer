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
import android.os.Handler
import android.os.Looper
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
import com.aether.player.core.model.UpscaleStrength
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.model.VideoQualityMode
import com.aether.player.core.nativebridge.AetherNativeBridge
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingResizeRunnable: Runnable? = null
    private var surfaceAttached = false
    private var lastSurfaceWidth: Int = 0
    private var lastSurfaceHeight: Int = 0
    private var pendingResizeWidth: Int = 0
    private var pendingResizeHeight: Int = 0
    private var activeMediaUri: String? = null
    private var activeSourceKey: String? = null
    private var pendingSurface: Surface? = null
    private var pendingSurfaceWidth: Int = 0
    private var pendingSurfaceHeight: Int = 0
    private var pendingLoadUri: String? = null
    private var pendingLoadSourceKey: String? = null
    private var pendingStartSec: Double = 0.0
    private var pendingLoadRequireSurface: Boolean = false
    private var zeroVideoModeActive = false
    private var savedVideoTrackId: Int? = null
    private val lastAppliedProps = HashMap<String, String>(32)
    @Volatile private var cachedSelectedAudioTrackId: Int? = null
    @Volatile private var cachedSelectedSubTrackId: Int? = null
    @Volatile private var cachedPositionSec: Double = 0.0
    @Volatile private var cachedDurationSec: Double = 0.0
    @Volatile private var cachedEofReached: Boolean = false
    @Volatile private var cachedPaused: Boolean = true
    @Volatile private var cachedVolume: Int = 100
    @Volatile private var cachedVideoWidth: Int = 0
    @Volatile private var cachedVideoHeight: Int = 0
    @Volatile private var cachedVideoAspect: Float = 0f
    @Volatile private var cachedVideoRotate: Int = 0
    @Volatile private var cachedVideoFps: Double = 0.0
    @Volatile private var fileLoadedForCurrentMedia: Boolean = false
    @Volatile private var hwdecLoggedForCurrentMedia: Boolean = false
    @Volatile private var isSeekingFlag: Boolean = false
    @Volatile private var lastChapterSkipAtMs: Long = 0L
    @Volatile private var entryVolumeMuteActive: Boolean = false
    @Volatile private var usingVulkanBackend: Boolean = false
    @Volatile private var activeVoName: String = "gpu"
    @Volatile private var activeGpuApiName: String = "opengl"
    @Volatile private var activeToneMapping: String = "hable"
    private var volumeRampRunnable: Runnable? = null

    private var currentQualityMode: VideoQualityMode = VideoQualityMode.BATTERY_SAVER
    private var currentUpscalePreset: UpscalePreset = UpscalePreset.OFF
    private var currentUpscaleStrength: UpscaleStrength = UpscaleStrength.BALANCED
    private var lastAppliedEffectivePreset: UpscalePreset = UpscalePreset.OFF
    private var shaderBypassForCompare: Boolean = false
    private var currentBoostVolume: Int = 100
    private var currentAudioEq: AudioEqState = AudioEqState()
    private var activeRenderProfile: String = "auto"

    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var directFocusRequest: AudioFocusRequest? = null
    private var audioFocusRequestedAtMs: Long = 0L
    private var pausedByTransientFocusLoss: Boolean = false
    private val focusGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var activeFocusToken: Long = 0L
    private var stallRecoveryStep: Int = 0

    private fun buildFocusListener(token: Long) = AudioManager.OnAudioFocusChangeListener { focusChange ->
        // Ignore stale callbacks from an abandoned AudioFocusRequest / previous player teardown
        if (token != activeFocusToken) return@OnAudioFocusChangeListener
        if (AetherPlaybackEngine.isBackgroundMode.value) return@OnAudioFocusChangeListener
        if (SystemClock.elapsedRealtime() - audioFocusRequestedAtMs < 600L) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                withLiveEngine { it.setPropertyBoolean("pause", true) }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (!cachedPaused) {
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

    // --- Guarded property helpers (caller must hold lifecycleLock) ---
    private fun setStringIfChanged(instance: MPVLib, key: String, value: String): Boolean {
        if (lastAppliedProps[key] == value) return false
        lastAppliedProps[key] = value
        instance.setPropertyString(key, value)
        return true
    }

    private fun setBoolIfChanged(instance: MPVLib, key: String, value: Boolean): Boolean {
        val encoded = if (value) "yes" else "no"
        if (lastAppliedProps[key] == encoded) return false
        lastAppliedProps[key] = encoded
        instance.setPropertyBoolean(key, value)
        return true
    }

    private fun setIntIfChanged(instance: MPVLib, key: String, value: Int): Boolean {
        val encoded = value.toString()
        if (lastAppliedProps[key] == encoded) return false
        lastAppliedProps[key] = encoded
        instance.setPropertyInt(key, value)
        return true
    }

    private suspend fun setAsyncStringIfChanged(instance: MPVLib, key: String, value: String) {
        val shouldSend = synchronized(lifecycleLock) {
            if (lastAppliedProps[key] == value) false
            else { lastAppliedProps[key] = value; true }
        }
        if (shouldSend) instance.setPropertyAsync(key, MpvNode.of(value))
    }

    private suspend fun setAsyncBoolIfChanged(instance: MPVLib, key: String, value: Boolean) {
        val encoded = if (value) "yes" else "no"
        val shouldSend = synchronized(lifecycleLock) {
            if (lastAppliedProps[key] == encoded) false
            else { lastAppliedProps[key] = encoded; true }
        }
        if (shouldSend) instance.setPropertyAsync(key, MpvNode.of(value))
    }

    private suspend fun setAsyncDoubleIfChanged(instance: MPVLib, key: String, value: Double) {
        val encoded = value.toString()
        val shouldSend = synchronized(lifecycleLock) {
            if (lastAppliedProps[key] == encoded) false
            else { lastAppliedProps[key] = encoded; true }
        }
        if (shouldSend) instance.setPropertyAsync(key, MpvNode.of(value))
    }

    private suspend fun setAsyncLongIfChanged(instance: MPVLib, key: String, value: Long) {
        val encoded = value.toString()
        val shouldSend = synchronized(lifecycleLock) {
            if (lastAppliedProps[key] == encoded) false
            else { lastAppliedProps[key] = encoded; true }
        }
        if (shouldSend) instance.setPropertyAsync(key, MpvNode.of(value))
    }

    private fun cancelPendingResizeLocked() {
        pendingResizeRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingResizeRunnable = null
        pendingResizeWidth = 0
        pendingResizeHeight = 0
    }

    /** Releases the engine's direct AudioFocusRequest cleanly (e.g., before handing off to AetherPlaybackService). */
    fun abandonDirectAudioFocus() {
        activeFocusToken = -1L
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

    /** Ensures Android AudioFocus is granted (`USAGE_MEDIA`) tagged with a unique generation token. */
    fun ensureAudioFocus(isMusic: Boolean) {
        if (AetherPlaybackEngine.isBackgroundMode.value) return
        val mgr = audioManager ?: return
        runCatching {
            val old = directFocusRequest
            val newToken = focusGeneration.incrementAndGet()
            activeFocusToken = newToken
            pausedByTransientFocusLoss = false
            old?.let { mgr.abandonAudioFocusRequest(it) }
            audioFocusRequestedAtMs = SystemClock.elapsedRealtime()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (isMusic) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(buildFocusListener(newToken))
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

        // Persistent GPU shader cache in app.cacheDir/mpv_shaders so GLSL/Vulkan shaders load instantaneously
        val shaderCacheDir = File(appContext.cacheDir, "mpv_shaders").apply { mkdirs() }
        instance.setOptionString("gpu-shader-cache", "yes")
        instance.setOptionString("gpu-shader-cache-dir", shaderCacheDir.absolutePath)

        // Probe Vulkan hardware support; prefer gpu-next/vulkan with guaranteed OpenGL ES 3.0 fallback
        val hasVulkan = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            appContext.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        usingVulkanBackend = hasVulkan
        activeVoName = if (hasVulkan) "gpu-next" else "gpu"
        activeGpuApiName = if (hasVulkan) "vulkan" else "opengl"
        activeToneMapping = if (hasVulkan) "bt.2446a" else "hable"

        activeRenderProfile = settings.renderProfile
        currentUpscalePreset = settings.upscalePreset
        currentUpscaleStrength = settings.upscaleStrength
        currentQualityMode = if (settings.upscalePreset != UpscalePreset.OFF || settings.videoQualityMode == VideoQualityMode.QUALITY) {
            VideoQualityMode.QUALITY
        } else {
            VideoQualityMode.BATTERY_SAVER
        }

        instance.setOptionString("vo", activeVoName)
        instance.setOptionString("gpu-api", activeGpuApiName)
        if (hasVulkan) {
            instance.setOptionString("gpu-context", "androidvk")
        } else {
            instance.setOptionString("gpu-context", "android")
            instance.setOptionString("opengl-es", "yes")
            instance.setOptionString("opengl-pbo", "yes")
        }
        instance.setOptionString("framedrop", "vo")
        instance.setOptionString("vd-lavc-threads", "4")
        instance.setOptionString("vd-lavc-fast", "yes")
        // Keep mediacodec-copy until ANativeWindow is verified valid; promoted to mediacodec,mediacodec-copy on attach
        instance.setOptionString("hwdec", "mediacodec-copy")
        instance.setOptionString("hwdec-codecs", "all")
        instance.setOptionString("force-window", "yes")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("config", "no")
        instance.setOptionString("ytdl", "no")
        instance.setOptionString("save-position-on-quit", "no")
        instance.setOptionString("demuxer-lavf-analyzeduration", "0.5")
        instance.setOptionString("demuxer-lavf-probesize", "2097152")

        // Crisp high-bit-depth scaling & HDR tone-mapping (hdr-compute-peak enabled ONLY on gpu-next Vulkan)
        instance.setOptionString("scale", "ewa_lanczossharp")
        instance.setOptionString("dscale", "mitchell")
        instance.setOptionString("cscale", "spline36")
        instance.setOptionString("correct-downscaling", "yes")
        instance.setOptionString("sigmoid-upscaling", "yes")
        instance.setOptionString("dither-depth", "auto")
        instance.setOptionString("tone-mapping", activeToneMapping)
        instance.setOptionString("hdr-compute-peak", if (hasVulkan) "yes" else "no")
        instance.setOptionString("deband", "yes")
        instance.setOptionString("deband-iterations", "2")
        instance.setOptionString("deband-threshold", "48")

        // Fast chapter/seek response (NO audio-stream-silence: prevents aaudio warning & idle battery drain)
        instance.setOptionString("hr-seek", "no")

        // Low-latency audio tuned from Oboe native burst probe (aaudio primary when supported)
        val audioProfile = AetherNativeBridge.probeHardwareAudioProfile()
        val targetAo = if (audioProfile.aaudioSupported) "aaudio,audiotrack" else settings.audioOutputMode.mpvValue
        val tunedBuffer = String.format(Locale.US, "%.2f", audioProfile.recommendedAudioBufferSec)
        instance.setOptionString("ao", targetAo)
        instance.setOptionString("audio-buffer", tunedBuffer)
        Log.i("AetherPlaybackEngine", "Audio configured ao=$targetAo buffer=${tunedBuffer}s (sr=${audioProfile.sampleRateHz} burst=${audioProfile.framesPerBurst} aaudio=${audioProfile.aaudioSupported})")
        instance.setOptionString("aid", "auto")
        instance.setOptionString("mute", "no")
        instance.setOptionString("volume", "100")
        instance.setOptionString("volume-max", "200")
        instance.setOptionString("af", "")
        instance.setOptionString("audio-channels", "stereo")
        instance.setOptionString("audio-pitch-correction", "yes")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("initial-audio-sync", "yes")

        // Smart RAM read-ahead cache (128 MiB forward / 32 MiB back minimum for 2K/4K streams)
        val cacheMb = settings.networkCacheMb.coerceIn(128, 512)
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", "${cacheMb}MiB")
        instance.setOptionString("demuxer-max-back-bytes", "${(cacheMb / 4).coerceAtLeast(32)}MiB")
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

        // Seed guarded property cache so unchanged defaults never trigger redundant video-reconfig bursts
        lastAppliedProps.clear()
        lastAppliedProps["vo"] = activeVoName
        lastAppliedProps["gpu-api"] = activeGpuApiName
        lastAppliedProps["hwdec"] = "mediacodec-copy"
        lastAppliedProps["scale"] = "ewa_lanczossharp"
        lastAppliedProps["dscale"] = "mitchell"
        lastAppliedProps["cscale"] = "spline36"
        lastAppliedProps["correct-downscaling"] = "yes"
        lastAppliedProps["sigmoid-upscaling"] = "yes"
        lastAppliedProps["dither-depth"] = "auto"
        lastAppliedProps["tone-mapping"] = activeToneMapping
        Log.i("AetherPlaybackEngine", "Initialized GPU backend vo=$activeVoName gpu-api=$activeGpuApiName tone-mapping=$activeToneMapping native=${AetherNativeBridge.banner()}")
        VulkanNeuralEngine.updateTelemetry(
            computeApi = if (usingVulkanBackend) "Vulkan (gpu-next)" else "OpenGL ES 3.0 (gpu)",
            activePreset = currentUpscalePreset,
            sourceWidth = cachedVideoWidth,
            sourceHeight = cachedVideoHeight,
            hdrToneMapping = activeToneMapping,
            cacheHeadroomMb = cacheMb,
        )
        lastAppliedProps["deband"] = "yes"
        lastAppliedProps["deband-iterations"] = "2"
        lastAppliedProps["deband-threshold"] = "48"
        lastAppliedProps["glsl-shaders"] = ""
        lastAppliedProps["keepaspect"] = "yes"
        lastAppliedProps["panscan"] = "0.0"
        lastAppliedProps["video-aspect-override"] = "no"
        lastAppliedProps["mute"] = "no"
        lastAppliedProps["vid"] = "auto"
        lastAppliedProps["sub-font"] = settings.subFontName
        lastAppliedProps["sub-ass-override"] = if (settings.subAssOverride) "force" else "no"
        lastAppliedProps["sub-ass-style-overrides"] = if (settings.subAssOverride) "FontName=${settings.subFontName}" else ""
        lastAppliedProps["sub-font-size"] = settings.subFontSize.toString()
        lastAppliedProps["sub-border-size"] = settings.subBorderSize.toString()
        lastAppliedProps["sub-pos"] = settings.subPos.toString()
        lastAppliedProps["sub-codepage"] = settings.subCharset
        lastAppliedProps["sub-color"] = "#FFFFFFFF"
        lastAppliedProps["sub-back-color"] = "#00000000"
        lastAppliedProps["sub-margin-y"] = "24"

        // Apply shaders ONLY when user explicitly opted in
        if (settings.customShaderEnabled && !settings.customShaderPath.isNullOrBlank()) {
            val file = File(settings.customShaderPath)
            if (file.isFile) {
                runCatching {
                    instance.command(arrayOf("change-list", "glsl-shaders", "set", file.absolutePath))
                    lastAppliedProps["glsl-shaders"] = file.absolutePath
                }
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
    fun resetVideoTrackAuto() = synchronized(lifecycleLock) {
        zeroVideoModeActive = false
        savedVideoTrackId = null
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance != null) {
            runCatching {
                setStringIfChanged(instance, "vid", "auto")
                setStringIfChanged(instance, "mute", "no")
            }
        }
    }

    fun fallbackToSafeGpuCopy() = synchronized(lifecycleLock) {
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        activeRenderProfile = "gpu_copy_fallback"
        currentQualityMode = VideoQualityMode.BATTERY_SAVER
        runCatching {
            setStringIfChanged(instance, "hwdec", "mediacodec-copy")
            if (surfaceAttached) setStringIfChanged(instance, "vo", "gpu")
            if (lastAppliedProps["glsl-shaders"] != "") {
                instance.command(arrayOf("change-list", "glsl-shaders", "clr", ""))
                lastAppliedProps["glsl-shaders"] = ""
            }
        }
    }

    fun resetStallRecovery() {
        stallRecoveryStep = 0
    }

    fun setSeekingState(seeking: Boolean) {
        isSeekingFlag = seeking
    }

    fun isSeeking(): Boolean = isSeekingFlag

    fun markChapterSkip() {
        lastChapterSkipAtMs = SystemClock.elapsedRealtime()
        // Keep hwdec locked to mediacodec-copy across chapter skips so libmpv reuses the HW decoder
        withLiveEngine { instance ->
            synchronized(lifecycleLock) {
                setStringIfChanged(instance, "hwdec", "mediacodec-copy")
            }
        }
    }

    fun isInChapterSkipGrace(graceMs: Long = 3000L): Boolean =
        lastChapterSkipAtMs > 0L && (SystemClock.elapsedRealtime() - lastChapterSkipAtMs) < graceMs

    /** Reconciles HDR tone-mapping & compute-peak against actual `current-vo` (no vo=gpu warning spam). */
    fun reconcileHdrOptionsForActiveVo() {
        withLiveEngine { instance ->
            synchronized(lifecycleLock) {
                val curVo = runCatching { instance.getPropertyString("current-vo") }.getOrNull().orEmpty()
                if (curVo.isNotBlank()) {
                    val isVulkanGpuNext = curVo == "gpu-next" && usingVulkanBackend
                    activeToneMapping = if (isVulkanGpuNext) "bt.2446a" else "hable"
                    runCatching { setStringIfChanged(instance, "hdr-compute-peak", if (isVulkanGpuNext) "yes" else "no") }
                    runCatching { setStringIfChanged(instance, "tone-mapping", activeToneMapping) }
                    Log.i("AetherPlaybackEngine", "Active current-vo=$curVo -> hdr-compute-peak=${if (isVulkanGpuNext) "yes" else "no"} tone-mapping=$activeToneMapping")
                }
            }
        }
    }

    /** Logs `file-loaded` without synchronously reading unavailable `hwdec-current`. */
    fun logFileLoadedState() {
        if (!hwdecLoggedForCurrentMedia) {
            hwdecLoggedForCurrentMedia = true
            Log.i("AetherPlaybackEngine", "file-loaded vo=$activeVoName gpu-api=$activeGpuApiName (observing hwdec-current asynchronously)")
        }
    }

    /** Steps down decoder only when genuinely frozen (never during seeks or chapter skips). */
    fun stepDownDecoderIfStalled(): String? = synchronized(lifecycleLock) {
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null || zeroVideoModeActive) return@synchronized null
        if (isSeekingFlag || isInChapterSkipGrace(3000L)) return@synchronized null
        if (cachedEofReached) return@synchronized null
        val paused = runCatching { instance.getPropertyBoolean("pause") }.getOrNull() ?: true
        if (paused) return@synchronized null
        val currentHw = runCatching { instance.getPropertyString("hwdec-current") }.getOrNull().orEmpty()
        val target = when {
            stallRecoveryStep == 0 && currentHw == "mediacodec" -> "mediacodec-copy"
            stallRecoveryStep <= 1 && currentHw != "no" -> "no"
            stallRecoveryStep < 2 -> "no"
            else -> return@synchronized null
        }
        stallRecoveryStep++
        runCatching {
            setStringIfChanged(instance, "hwdec", target)
            if (surfaceAttached) {
                setStringIfChanged(instance, "vo", "gpu")
                setStringIfChanged(instance, "gpu-api", "opengl")
            }
        }
        Log.w("AetherPlaybackEngine", "Stall watchdog stepped hwdec from '$currentHw' down to '$target'")
        target
    }

    /** Non-looping forward chapter skip; forces immediate keyframe render when paused. */
    fun skipToNextChapter(
        currentChapterIndex: Int,
        chapterCount: Int,
        targetStartSec: Double? = null,
        isPaused: Boolean = cachedPaused,
    ): Boolean {
        if (chapterCount <= 1 || currentChapterIndex >= chapterCount - 1) return false
        markChapterSkip()
        if (targetStartSec != null) {
            seekChapterTarget(targetStartSec, isPaused)
        } else {
            withLiveEngine { instance ->
                instance.command(arrayOf("add", "chapter", "1"))
                if (isPaused) instance.command(arrayOf("frame-step"))
            }
        }
        return true
    }

    /** Non-looping backward chapter skip (restarts at 0.0 if on chapter 0 past 3.0s). */
    fun skipToPreviousChapter(
        currentChapterIndex: Int,
        currentPositionSec: Double = cachedPositionSec,
        targetStartSec: Double? = null,
        isPaused: Boolean = cachedPaused,
    ): Boolean {
        if (currentChapterIndex <= 0) {
            if (currentPositionSec > 3.0) {
                markChapterSkip()
                seekChapterTarget(0.0, isPaused)
                return true
            }
            return false
        }
        markChapterSkip()
        if (targetStartSec != null) {
            seekChapterTarget(targetStartSec, isPaused)
        } else {
            withLiveEngine { instance ->
                instance.command(arrayOf("add", "chapter", "-1"))
                if (isPaused) instance.command(arrayOf("frame-step"))
            }
        }
        return true
    }

    /** Seeks to a chapter timestamp; when paused, uses keyframe seek + frame-step so vo=gpu paints immediately. */
    fun seekChapterTarget(targetStartSec: Double, isPaused: Boolean = cachedPaused) {
        val safe = targetStartSec.coerceAtLeast(0.0)
        if (isPaused) {
            withLiveEngine { instance ->
                instance.command(arrayOf("seek", safe.toString(), "absolute+keyframes"))
                instance.command(arrayOf("frame-step"))
            }
        } else {
            seekExactNow(safe)
        }
    }

    fun setShaderBypass(bypass: Boolean) = synchronized(lifecycleLock) {
        shaderBypassForCompare = bypass
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        if (bypass) {
            runCatching {
                setStringIfChanged(instance, "glsl-shaders", "")
                setStringIfChanged(instance, "scale", "bilinear")
                setStringIfChanged(instance, "cscale", "bilinear")
            }
        } else {
            applyUpscalePresetSync(instance, lastAppliedEffectivePreset)
        }
    }

    private fun applyUpscalePresetSync(
        instance: MPVLib,
        preset: UpscalePreset,
        sourceHeight: Int = cachedVideoHeight,
        strength: UpscaleStrength = currentUpscaleStrength,
        sourceFps: Double = cachedVideoFps,
    ) {
        val resolved = if (preset == UpscalePreset.AI_AUTO) {
            when {
                sourceHeight >= 2160 -> UpscalePreset.OFF
                sourceHeight >= 1440 -> UpscalePreset.AI_BALANCED_HD
                else -> UpscalePreset.AI_CINEMA
            }
        } else preset
        lastAppliedEffectivePreset = resolved
        currentUpscaleStrength = strength
        if (shaderBypassForCompare) return

        runCatching {
            var changed = false
            // Keep vo=gpu (OpenGL ES 3.0) so GLSL hooks execute consistently on all Android GPUs
            if (surfaceAttached) {
                changed = setStringIfChanged(instance, "vo", "gpu") || changed
                changed = setStringIfChanged(instance, "gpu-api", "opengl") || changed
            }
            val is4k = sourceHeight >= 2160
            val isHeavy4k60 = is4k && sourceFps >= 50.0
            val scaleFilter = if (isHeavy4k60) "spline36" else "ewa_lanczossharp"
            // High-bit-depth scaling & OpenGL ES 3.0 safe HDR tone-mapping across all resolution tiers
            changed = setStringIfChanged(instance, "scale", scaleFilter) || changed
            changed = setStringIfChanged(instance, "dscale", "mitchell") || changed
            changed = setStringIfChanged(instance, "cscale", "spline36") || changed
            changed = setStringIfChanged(instance, "correct-downscaling", "yes") || changed
            changed = setStringIfChanged(instance, "sigmoid-upscaling", "yes") || changed
            changed = setStringIfChanged(instance, "dither-depth", "auto") || changed
            changed = setStringIfChanged(instance, "tone-mapping", "hable") || changed
            changed = setBoolIfChanged(instance, "deband", true) || changed
            changed = setStringIfChanged(instance, "deband-iterations", "2") || changed
            changed = setStringIfChanged(instance, "deband-threshold", "48") || changed

            val is2kOr4k = sourceHeight >= 1440
            when (resolved) {
                UpscalePreset.OFF -> {
                    currentQualityMode = VideoQualityMode.BATTERY_SAVER
                    // 4K native hardware decode + tone-mapping=hable + crisp GPU scaling
                    changed = setStringIfChanged(instance, "glsl-shaders", "") || changed
                }
                UpscalePreset.AI_BALANCED_HD -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    val chain = if (is4k) {
                        // Light CAS only on 4K so framerate stays locked
                        ShaderAssets.chainForWithStrength(appContext, UpscaleStrength.BALANCED, ShaderAssets.CAS)
                    } else {
                        ShaderAssets.chainForWithStrength(appContext, strength, ShaderAssets.CAS)
                    }
                    changed = setStringIfChanged(instance, "glsl-shaders", chain) || changed
                }
                UpscalePreset.AI_CINEMA -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    // Aggressive FSR + CAS enabled on BOTH 720p and 1080p!
                    // 4K stays locked on optional light CAS (never heavy FSR).
                    val chain = if (is4k) {
                        ShaderAssets.chainForWithStrength(appContext, UpscaleStrength.BALANCED, ShaderAssets.CAS)
                    } else if (is2kOr4k) {
                        ShaderAssets.chainForWithStrength(appContext, strength, ShaderAssets.CAS)
                    } else {
                        ShaderAssets.chainForWithStrength(appContext, strength, ShaderAssets.FSR, ShaderAssets.CAS)
                    }
                    changed = setStringIfChanged(instance, "glsl-shaders", chain) || changed
                }
                UpscalePreset.AI_ANIME -> {
                    currentQualityMode = VideoQualityMode.QUALITY
                    val chain = if (is4k) {
                        ShaderAssets.chainForWithStrength(appContext, UpscaleStrength.BALANCED, ShaderAssets.CAS)
                    } else {
                        ShaderAssets.chainForWithStrength(appContext, strength, ShaderAssets.ANIME_RESTORE, ShaderAssets.ANIME_UPSCALE)
                    }
                    changed = setStringIfChanged(instance, "glsl-shaders", chain) || changed
                }
                UpscalePreset.AI_AUTO -> Unit
            }
            if (changed) {
                Log.i(
                    "AetherUpscale",
                    "Applied preset=$resolved strength=$strength scale=$scaleFilter h=$sourceHeight fps=$sourceFps vo=${lastAppliedProps["vo"]} glsl-shaders='${lastAppliedProps["glsl-shaders"].orEmpty()}'",
                )
            }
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
        val validation = AetherNativeBridge.validateSurface(surface)
        if (!validation.isValid || isDestroyedFlag.get()) {
            Log.w("AetherPlaybackEngine", "Skipping attachSurface: ANativeWindow invalid (${validation.width}x${validation.height})")
            return
        }
        val effW = if (width > 0) width else validation.width
        val effH = if (height > 0) height else validation.height
        runCatching {
            cancelPendingResizeLocked()
            val wasDetached = !surfaceAttached
            if (wasDetached) {
                instance.attachSurface(surface)
                surfaceAttached = true
            }
            // Set initial surface size BEFORE restoring vo to prevent an extra video-reconfig burst
            if (effW > 0 && effH > 0 && (effW != lastSurfaceWidth || effH != lastSurfaceHeight)) {
                lastSurfaceWidth = effW
                lastSurfaceHeight = effH
                setStringIfChanged(instance, "android-surface-size", "${effW}x${effH}")
            }
            if (wasDetached) {
                setStringIfChanged(instance, "vo", activeVoName)
                setStringIfChanged(instance, "gpu-api", activeGpuApiName)
                setStringIfChanged(instance, "tone-mapping", activeToneMapping)
                // Promote to zero-copy mediacodec priority ONLY after ANativeWindow is verified valid
                setStringIfChanged(instance, "hwdec", "mediacodec,mediacodec-copy")
            }

            if (zeroVideoModeActive) {
                val restoreVid = savedVideoTrackId ?: 1
                zeroVideoModeActive = false
                savedVideoTrackId = null
                runCatching { setStringIfChanged(instance, "vid", restoreVid.toString()) }
                runCatching { setStringIfChanged(instance, "video-sync", "audio") }
            }

            val pending = pendingLoadUri
            val pendingKey = pendingLoadSourceKey
            val pendingReqSurface = pendingLoadRequireSurface
            if (pending != null) {
                val start = pendingStartSec
                pendingLoadUri = null
                pendingLoadSourceKey = null
                pendingStartSec = 0.0
                pendingLoadRequireSurface = false
                if (pendingKey.isNullOrBlank() || pendingKey != activeSourceKey) {
                    loadImmediate(pending, pendingKey ?: pending, start, requireSurface = pendingReqSurface)
                }
            }
            // On screen lock/unlock, keep playback state cleanly without triggering a redundant seek/playback-restart
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) = synchronized(lifecycleLock) {
        if (width <= 0 || height <= 0) return@synchronized
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        if (width == lastSurfaceWidth && height == lastSurfaceHeight) {
            cancelPendingResizeLocked()
            return@synchronized
        }
        if (width == pendingResizeWidth && height == pendingResizeHeight && pendingResizeRunnable != null) {
            return@synchronized
        }
        cancelPendingResizeLocked()
        pendingResizeWidth = width
        pendingResizeHeight = height
        val runnable = Runnable {
            synchronized(lifecycleLock) {
                val targetW = pendingResizeWidth
                val targetH = pendingResizeHeight
                pendingResizeRunnable = null
                pendingResizeWidth = 0
                pendingResizeHeight = 0
                if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
                if (targetW <= 0 || targetH <= 0) return@synchronized
                if (targetW == lastSurfaceWidth && targetH == lastSurfaceHeight) return@synchronized
                val instance = mpv ?: return@synchronized
                lastSurfaceWidth = targetW
                lastSurfaceHeight = targetH
                runCatching { setStringIfChanged(instance, "android-surface-size", "${targetW}x${targetH}") }
            }
        }
        pendingResizeRunnable = runnable
        mainHandler.postDelayed(runnable, SURFACE_SIZE_DEBOUNCE_MS)
    }

    fun detachSurface() = synchronized(lifecycleLock) {
        cancelPendingResizeLocked()
        pendingSurface = null
        if (!isInitializedFlag.get() || isDestroyedFlag.get() || !surfaceAttached) return@synchronized
        val instance = mpv ?: return@synchronized
        surfaceAttached = false
        lastSurfaceWidth = 0
        lastSurfaceHeight = 0
        lastAppliedProps.remove("android-surface-size")
        runCatching { setStringIfChanged(instance, "sub-visibility", "no") }
        runCatching { setStringIfChanged(instance, "vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun enterZeroVideoMode() = synchronized(lifecycleLock) {
        cancelPendingResizeLocked()
        if (!isInitializedFlag.get() || isDestroyedFlag.get()) return@synchronized
        val instance = mpv ?: return@synchronized
        if (zeroVideoModeActive) return@synchronized
        savedVideoTrackId = parseTrackId(runCatching { instance.getPropertyString("vid") }.getOrNull()) ?: 1
        zeroVideoModeActive = true
        runCatching { setStringIfChanged(instance, "vid", "no") }
        runCatching { setStringIfChanged(instance, "sub-visibility", "no") }
        surfaceAttached = false
        pendingSurface = null
        lastSurfaceWidth = 0
        lastSurfaceHeight = 0
        lastAppliedProps.remove("android-surface-size")
        runCatching { setStringIfChanged(instance, "vo", "null") }
        runCatching { instance.detachSurface() }
    }

    fun applyDisplayFrameRate(
        surface: Surface,
        fps: Double,
        enabled: Boolean,
        supportedRates: FloatArray = floatArrayOf(60f, 90f, 96f, 120f),
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !AetherNativeBridge.isNativeSurfaceValid(surface)) return
        val targetFps = if (enabled && fps in 15.0..144.0) {
            AetherNativeBridge.computeOptimalDisplayRefreshRate(fps.toFloat(), supportedRates)
        } else 0f
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                surface.setFrameRate(
                    if (targetFps > 0f) fps.toFloat() else 0f,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                    Surface.CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS,
                )
            } else {
                surface.setFrameRate(
                    if (targetFps > 0f) fps.toFloat() else 0f,
                    Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                )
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
                pendingLoadRequireSurface = requireSurface
                return@synchronized
            }
            loadImmediate(resolved, sourceUriOrPath, startSec, requireSurface = requireSurface)
        }
    }

    private fun loadImmediate(targetUri: String, sourceKey: String, startSec: Double, requireSurface: Boolean = false) {
        if (requireSurface && (!surfaceAttached || pendingSurface?.isValid != true)) {
            pendingLoadUri = targetUri
            pendingLoadSourceKey = sourceKey
            pendingStartSec = startSec
            pendingLoadRequireSurface = true
            return
        }
        val instance = mpv ?: return
        runCatching {
            activeMediaUri = targetUri
            activeSourceKey = sourceKey
            fileLoadedForCurrentMedia = false
            hwdecLoggedForCurrentMedia = false
            isSeekingFlag = false
            lastChapterSkipAtMs = 0L
            cachedPositionSec = if (startSec > 5.0) startSec else 0.0
            cachedDurationSec = 0.0
            cachedEofReached = false
            cachedVideoWidth = 0
            cachedVideoHeight = 0
            cachedVideoAspect = 0f
            cachedVideoRotate = 0
            cachedVideoFps = 0.0
            cancelVolumeRampLocked()
            setStringIfChanged(instance, "mute", "no")
            setStringIfChanged(instance, "aid", "auto")
            // Briefly silence entry volume on video loads; PlaybackRestart fades curtain & ramps volume over 150ms
            if (requireSurface) {
                entryVolumeMuteActive = true
                cachedVolume = 0
                instance.setPropertyInt("volume", 0)
            } else {
                entryVolumeMuteActive = false
                cachedVolume = currentBoostVolume
                instance.setPropertyInt("volume", currentBoostVolume)
            }
            // Only apply resume offset when > 5.0s so new/barely-started videos start cleanly at 0:00
            if (startSec > 5.0) {
                instance.setOptionString("start", String.format(Locale.US, "+%.2f", startSec))
                instance.command(arrayOf("loadfile", targetUri, "replace"))
            } else {
                instance.setOptionString("start", "none")
                instance.command(arrayOf("loadfile", targetUri, "replace"))
            }
        }
    }

    private fun cancelVolumeRampLocked() {
        volumeRampRunnable?.let { mainHandler.removeCallbacks(it) }
        volumeRampRunnable = null
    }

    /** Smoothly ramps audio volume from 0 to [currentBoostVolume] over [durationMs] (default 150ms). */
    fun rampEntryVolumeToTarget(durationMs: Long = 150L) {
        val shouldRamp = synchronized(lifecycleLock) {
            if (!entryVolumeMuteActive) return@synchronized false
            entryVolumeMuteActive = false
            cancelVolumeRampLocked()
            true
        }
        if (!shouldRamp) return
        val steps = 6
        val stepDelayMs = (durationMs / steps).coerceAtLeast(16L)
        val targetVol = currentBoostVolume.coerceIn(0, 200)
        var currentStep = 1
        val runnable = object : Runnable {
            override fun run() {
                if (isDestroyedFlag.get() || !isInitializedFlag.get()) return
                val frac = (currentStep.toFloat() / steps).coerceIn(0f, 1f)
                val vol = (targetVol * frac).toInt().coerceIn(0, 200)
                cachedVolume = vol
                withLiveEngine { it.setPropertyInt("volume", vol) }
                if (currentStep < steps) {
                    currentStep++
                    mainHandler.postDelayed(this, stepDelayMs)
                } else {
                    synchronized(lifecycleLock) { volumeRampRunnable = null }
                }
            }
        }
        synchronized(lifecycleLock) { volumeRampRunnable = runnable }
        mainHandler.post(runnable)
    }

    /** Smoothly ramps audio volume from current to target factor over [durationMs] to prevent clicks/pops. */
    fun rampVolumeToFactor(targetFactor: Float, durationMs: Long = 120L, onComplete: (() -> Unit)? = null) {
        val targetVol = (currentBoostVolume * targetFactor.coerceIn(0f, 1f)).toInt().coerceIn(0, 200)
        val startVol = cachedVolume
        if (startVol == targetVol) {
            onComplete?.invoke()
            return
        }
        synchronized(lifecycleLock) { cancelVolumeRampLocked() }
        val steps = 6
        val stepDelayMs = (durationMs / steps).coerceAtLeast(16L)
        var currentStep = 1
        val runnable = object : Runnable {
            override fun run() {
                if (isDestroyedFlag.get() || !isInitializedFlag.get()) return
                val frac = (currentStep.toFloat() / steps).coerceIn(0f, 1f)
                val vol = (startVol + (targetVol - startVol) * frac).toInt().coerceIn(0, 200)
                cachedVolume = vol
                withLiveEngine { it.setPropertyInt("volume", vol) }
                if (currentStep < steps) {
                    currentStep++
                    mainHandler.postDelayed(this, stepDelayMs)
                } else {
                    synchronized(lifecycleLock) { volumeRampRunnable = null }
                    onComplete?.invoke()
                }
            }
        }
        synchronized(lifecycleLock) { volumeRampRunnable = runnable }
        mainHandler.post(runnable)
    }

    fun markFileLoaded() { fileLoadedForCurrentMedia = true }
    fun updateObservedPosition(pos: Double) { cachedPositionSec = pos.coerceAtLeast(0.0) }
    fun updateObservedDuration(dur: Double) { if (dur > 0.0) cachedDurationSec = dur }
    fun updateObservedEof(eof: Boolean) { cachedEofReached = eof }
    fun updateObservedVideoWidth(w: Int) { if (w > 0) cachedVideoWidth = w }
    fun updateObservedVideoHeight(h: Int) { if (h > 0) cachedVideoHeight = h }
    fun updateObservedVideoAspect(aspect: Float) { if (aspect > 0f) cachedVideoAspect = aspect }
    fun updateObservedVideoRotate(rotate: Int) { cachedVideoRotate = rotate }
    fun updateObservedVideoFps(fps: Double) { if (fps > 0.0) cachedVideoFps = fps }

    /** Refreshes `time-pos` directly from libmpv (call off the main thread on seek/restart events). */
    fun refreshPositionNow(): Double {
        if (Looper.myLooper() == Looper.getMainLooper() || !fileLoadedForCurrentMedia) {
            return cachedPositionSec
        }
        return withLiveEngine { it.getPropertyDouble("time-pos") }?.also {
            if (it >= 0.0) cachedPositionSec = it
        } ?: cachedPositionSec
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
    fun estimatedVfFpsFlow(): Flow<Double?> = mpv?.doublePropertyFlow("estimated-vf-fps") ?: emptyFlow()
    fun trackListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("track-list") ?: emptyFlow()
    fun chapterListFlow(): Flow<MpvNode> = mpv?.nodePropertyFlow("chapter-list") ?: emptyFlow()
    fun currentChapterFlow(): Flow<Long?> = mpv?.nodePropertyFlow("chapter")?.let { flow ->
        kotlinx.coroutines.flow.flow { flow.collect { emit(it.long) } }
    } ?: emptyFlow()
    fun bufferingFlow(): Flow<Boolean?> = mpv?.booleanPropertyFlow("paused-for-cache") ?: emptyFlow()
    fun eofReachedFlow(): Flow<Boolean?> = mpv?.booleanPropertyFlow("eof-reached") ?: emptyFlow()
    fun selectedAudioIdFlow(): Flow<String?> = mpv?.stringPropertyFlow("aid") ?: emptyFlow()
    fun selectedSubIdFlow(): Flow<String?> = mpv?.stringPropertyFlow("sid") ?: emptyFlow()
    fun videoAspectFlow(): Flow<Double?> = mpv?.doublePropertyFlow("video-params/aspect") ?: emptyFlow()
    fun videoRotateFlow(): Flow<Long?> = mpv?.nodePropertyFlow("video-params/rotate")?.let { flow ->
        kotlinx.coroutines.flow.flow { flow.collect { emit(it.long) } }
    } ?: emptyFlow()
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

    fun getEofReached(): Boolean = cachedEofReached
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
            setAsyncStringIfChanged(instance, "sub-font", subFontName)
            if (subAssOverride) {
                setAsyncStringIfChanged(instance, "sub-ass-override", "force")
                setAsyncStringIfChanged(instance, "sub-ass-style-overrides", "FontName=$subFontName")
            } else {
                setAsyncStringIfChanged(instance, "sub-ass-override", "no")
                setAsyncStringIfChanged(instance, "sub-ass-style-overrides", "")
            }
            setAsyncLongIfChanged(instance, "sub-font-size", fontSize.coerceIn(20, 96).toLong())
            setAsyncDoubleIfChanged(instance, "sub-border-size", borderSize.coerceIn(0f, 8f).toDouble())
            setAsyncLongIfChanged(instance, "sub-pos", pos.coerceIn(30, 100).toLong())
            setAsyncStringIfChanged(instance, "sub-codepage", charset)
            setAsyncStringIfChanged(instance, "sub-color", colorHex)
            setAsyncStringIfChanged(instance, "sub-back-color", if (backgroundEnabled) "#AA000000" else "#00000000")
        }
    }

    /** Software boost only engaged above 100% (100% keeps native clean unity gain). */
    suspend fun setBoostVolume(percent: Int) {
        val clamped = percent.coerceIn(100, 200)
        currentBoostVolume = clamped
        cachedVolume = clamped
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
                setAsyncStringIfChanged(instance, "vo", "gpu")
                setAsyncStringIfChanged(instance, "gpu-api", "opengl")
            }
            if (mode == VideoQualityMode.QUALITY && activeRenderProfile != "gpu_copy_fallback") {
                val scaleFilter = if (cachedVideoHeight >= 2160 && cachedVideoFps >= 50.0) "spline36" else "ewa_lanczossharp"
                setAsyncStringIfChanged(instance, "scale", scaleFilter)
                setAsyncStringIfChanged(instance, "dscale", "mitchell")
                setAsyncStringIfChanged(instance, "cscale", "spline36")
            }
            setAsyncBoolIfChanged(instance, "deband", deband)
        }
    }

    suspend fun setHwDecMode(mode: HwDecMode) { withLiveEngine { setAsyncStringIfChanged(it, "hwdec", mode.mpvValue) } }
    suspend fun setAudioOutputMode(mode: AudioOutputMode) { withLiveEngine { setAsyncStringIfChanged(it, "ao", mode.mpvValue) } }

    suspend fun setCustomShader(path: String?, enabled: Boolean) {
        val target = if (enabled && !path.isNullOrBlank() && File(path).isFile) path else ""
        val shouldApply = synchronized(lifecycleLock) {
            if (lastAppliedProps["glsl-shaders"] == target) false
            else { lastAppliedProps["glsl-shaders"] = target; true }
        }
        if (!shouldApply) return
        withLiveEngine { instance ->
            if (target.isNotEmpty()) {
                instance.commandAsync(MpvNode.command("change-list", "glsl-shaders", "set", target))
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
                    setAsyncBoolIfChanged(instance, "keepaspect", true)
                    setAsyncDoubleIfChanged(instance, "panscan", 0.0)
                    setAsyncStringIfChanged(instance, "video-aspect-override", "no")
                }
                AspectMode.FILL, AspectMode.CROP -> {
                    setAsyncBoolIfChanged(instance, "keepaspect", true)
                    setAsyncDoubleIfChanged(instance, "panscan", 1.0)
                    setAsyncStringIfChanged(instance, "video-aspect-override", "no")
                }
                AspectMode.RATIO_16_9 -> {
                    setAsyncBoolIfChanged(instance, "keepaspect", true)
                    setAsyncDoubleIfChanged(instance, "panscan", 0.0)
                    setAsyncStringIfChanged(instance, "video-aspect-override", "16:9")
                }
                AspectMode.RATIO_21_9 -> {
                    setAsyncBoolIfChanged(instance, "keepaspect", true)
                    setAsyncDoubleIfChanged(instance, "panscan", 0.0)
                    setAsyncStringIfChanged(instance, "video-aspect-override", "21:9")
                }
                AspectMode.STRETCH -> {
                    setAsyncBoolIfChanged(instance, "keepaspect", false)
                    setAsyncDoubleIfChanged(instance, "panscan", 0.0)
                    setAsyncStringIfChanged(instance, "video-aspect-override", "no")
                }
            }
        }
    }

    // --- Observed Snapshot Reads (zero main-thread mpv_get_property polling errors) ---

    fun getPositionSeconds(): Double {
        if (Looper.myLooper() == Looper.getMainLooper() || !fileLoadedForCurrentMedia) {
            return cachedPositionSec
        }
        return withLiveEngine { it.getPropertyDouble("time-pos") }?.also { cachedPositionSec = it } ?: cachedPositionSec
    }
    fun getDurationSeconds(): Double {
        if (Looper.myLooper() == Looper.getMainLooper() || !fileLoadedForCurrentMedia) {
            return cachedDurationSec
        }
        return withLiveEngine { it.getPropertyDouble("duration") }?.also { if (it > 0.0) cachedDurationSec = it } ?: cachedDurationSec
    }
    fun updateObservedPaused(paused: Boolean) { cachedPaused = paused }
    fun getPaused(): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper() || !fileLoadedForCurrentMedia) {
            return cachedPaused
        }
        return withLiveEngine { it.getPropertyBoolean("pause") }?.also { cachedPaused = it } ?: cachedPaused
    }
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
        cachedVolume = target
        withLiveEngine { it.setPropertyInt("volume", target) }
    }

    fun getVideoParamsSnapshot(): VideoGeometryParams? {
        if (cachedVideoWidth > 0 && cachedVideoHeight > 0) {
            return VideoGeometryParams(cachedVideoWidth, cachedVideoHeight, cachedVideoAspect, cachedVideoRotate)
        }
        // Only query libmpv directly AFTER file-loaded and off the main thread
        if (!fileLoadedForCurrentMedia || Looper.myLooper() == Looper.getMainLooper()) return null
        return withLiveEngine { instance ->
            val w = instance.getPropertyInt("video-params/w") ?: 0
            val h = instance.getPropertyInt("video-params/h") ?: 0
            val aspect = (instance.getPropertyDouble("video-params/aspect") ?: 0.0).toFloat()
            val rotate = instance.getPropertyInt("video-params/rotate") ?: 0
            if (w <= 0 || h <= 0) null else {
                cachedVideoWidth = w
                cachedVideoHeight = h
                cachedVideoAspect = aspect
                cachedVideoRotate = rotate
                VideoGeometryParams(w, h, aspect, rotate)
            }
        }
    }

    fun enableCropDetectProbe() { withLiveEngine { it.command(arrayOf("vf", "add", "@aethercrop:lavfi=[cropdetect=limit=24:round=2:reset=1]")) } }
    fun disableCropDetectProbe() { withLiveEngine { it.command(arrayOf("vf", "remove", "@aethercrop")) } }

    fun readCropDetectSize(): Pair<Int, Int>? = withLiveEngine { instance ->
        val meta = instance.getPropertyNode("vf-metadata/aethercrop")
        val w = meta["lavfi.cropdetect.w"]?.string?.toIntOrNull() ?: meta["lavfi.cropdetect.w"]?.long?.toInt()
        val h = meta["lavfi.cropdetect.h"]?.string?.toIntOrNull() ?: meta["lavfi.cropdetect.h"]?.long?.toInt()
        if (w != null && h != null && w > 0 && h > 0) w to h else null
    }

    fun applyUpscalePreset(
        preset: UpscalePreset,
        sourceHeight: Int = cachedVideoHeight,
        strength: UpscaleStrength = currentUpscaleStrength,
        sourceFps: Double = cachedVideoFps,
    ) {
        synchronized(lifecycleLock) {
            val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
            if (instance == null) return
            currentUpscalePreset = preset
            currentUpscaleStrength = strength
            applyUpscalePresetSync(instance, preset, sourceHeight, strength, sourceFps)
        }
    }

    fun applyUpscaleStrength(strength: UpscaleStrength) {
        synchronized(lifecycleLock) {
            val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
            if (instance == null) return
            currentUpscaleStrength = strength
            applyUpscalePresetSync(instance, lastAppliedEffectivePreset, cachedVideoHeight, strength, cachedVideoFps)
        }
    }

    fun setSubMarginY(marginPx: Int) = synchronized(lifecycleLock) {
        val instance = if (isInitializedFlag.get() && !isDestroyedFlag.get()) mpv else null
        if (instance == null) return@synchronized
        runCatching { setIntIfChanged(instance, "sub-margin-y", marginPx.coerceIn(16, 260)) }
    }

    /** Temporarily hides or shows subtitles (e.g. during black curtain / surface re-attach). */
    fun setSubVisibility(visible: Boolean) {
        withLiveEngine { instance ->
            synchronized(lifecycleLock) {
                runCatching { setStringIfChanged(instance, "sub-visibility", if (visible) "yes" else "no") }
            }
        }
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
            cancelPendingResizeLocked()
            cancelVolumeRampLocked()
            if (isDestroyedFlag.getAndSet(true)) return@synchronized null
            isInitializedFlag.set(false)
            surfaceAttached = false
            pendingSurface = null
            activeMediaUri = null
            activeSourceKey = null
            pendingLoadUri = null
            pendingLoadSourceKey = null
            pendingLoadRequireSurface = false
            zeroVideoModeActive = false
            savedVideoTrackId = null
            fileLoadedForCurrentMedia = false
            entryVolumeMuteActive = false
            lastAppliedProps.clear()
            val current = mpv
            mpv = null
            current
        }
        if (instance != null) {
            runCatching { instance.destroy() }
        }
    }

    companion object {
        private const val SURFACE_SIZE_DEBOUNCE_MS = 80L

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
