package com.aether.player.player

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import com.aether.player.core.model.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Single source of truth snapshot observed by [AetherMediaPlaybackService]
 * for Notification Shade, Control Center, Lock Screen, and Bluetooth state.
 *
 * [stateRevision] increments **only** on discrete state/seek/speed/track transitions
 * (never on periodic 250ms UI progress ticks), preventing redundant SystemUI binder churn.
 */
data class AetherMediaSnapshot(
    val isActive: Boolean = false,
    val mediaKey: String = "",
    val uri: String = "",
    val filePathHint: String? = null,
    val title: String = "AetherPlayer",
    val artist: String = "",
    val album: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1f,
    val artworkBitmap: Bitmap? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val isAudioOnly: Boolean = false,
    val isVault: Boolean = false,
    val stateRevision: Long = 0L,
)

/**
 * Application-scoped persistent singleton playback engine host (`v4.0.1`).
 * - Pre-warms `libmpv`, GPU shader cache, and Oboe audio profile lazily ONCE on background IO.
 * - Owns the single centralized `AudioFocusRequest` (`USAGE_MEDIA`) for the entire app.
 * - Publishes [mediaSnapshot] consumed by the single [AetherMediaPlaybackService].
 * - Never destroys playback on Back/Minimize for Audio or Background Video sessions; only tears down
 *   on explicit user Close (X), non-background video exit, or notification `onStop`.
 */
object AetherEngineHost {

    private const val TAG = "AetherPlaybackEngine"
    private val prewarmScheduled = AtomicBoolean(false)
    private val hostScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _mediaSnapshot = MutableStateFlow(AetherMediaSnapshot())
    val mediaSnapshot: StateFlow<AetherMediaSnapshot> = _mediaSnapshot.asStateFlow()

    // --- Centralized single AudioFocusRequest for the entire app ---
    private val focusGeneration = AtomicLong(0L)
    @Volatile private var activeFocusToken: Long = 0L
    @Volatile private var focusRequest: AudioFocusRequest? = null
    @Volatile private var focusRequestedAtMs: Long = 0L
    @Volatile private var resumeOnFocusGain: Boolean = false
    @Volatile private var appContextRef: Context? = null

    private fun buildFocusListener(token: Long) = AudioManager.OnAudioFocusChangeListener { focusChange ->
        // Ignore stale callbacks from an abandoned AudioFocusRequest or previous teardown
        if (token != activeFocusToken) return@OnAudioFocusChangeListener
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            focusChange == AudioManager.AUDIOFOCUS_LOSS
        ) {
            if (SystemClock.elapsedRealtime() - focusRequestedAtMs < 500L) {
                return@OnAudioFocusChangeListener
            }
        }
        val eng = PlayerSessionHolder.getEngineOrNull() ?: return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val wasPlaying = !eng.getPaused() || _mediaSnapshot.value.isPlaying
                if (wasPlaying) {
                    resumeOnFocusGain = true
                    eng.setPausedImmediate(true)
                    onPlayingChanged(false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                eng.setVolumeDuckScale(0.30f)
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                eng.setVolumeDuckScale(1.0f)
                eng.setPausedImmediate(true)
                onPlayingChanged(false)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                eng.setVolumeDuckScale(1.0f)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    eng.setPausedImmediate(false)
                    onPlayingChanged(true)
                }
            }
        }
    }

    fun requestAudioFocus(context: Context, isMusic: Boolean): Boolean {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val mgr = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching {
            val old = focusRequest
            val newToken = focusGeneration.incrementAndGet()
            activeFocusToken = newToken
            resumeOnFocusGain = false
            old?.let { mgr.abandonAudioFocusRequest(it) }
            focusRequestedAtMs = SystemClock.elapsedRealtime()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (isMusic) AudioAttributes.CONTENT_TYPE_MUSIC else AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(buildFocusListener(newToken))
                .setWillPauseWhenDucked(false)
                .build()
            focusRequest = req
            val result = mgr.requestAudioFocus(req)
            result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    fun abandonAudioFocus(context: Context? = appContextRef) {
        activeFocusToken = -1L
        resumeOnFocusGain = false
        val req = focusRequest ?: return
        focusRequest = null
        val ctx = context?.applicationContext ?: appContextRef ?: return
        val mgr = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { mgr.abandonAudioFocusRequest(req) }
    }

    fun engine(context: Context): MpvPlayerEngine {
        appContextRef = context.applicationContext
        return PlayerSessionHolder.getOrCreateEngine(context.applicationContext)
    }

    fun engineOrNull(): MpvPlayerEngine? = PlayerSessionHolder.getEngineOrNull()

    /** Lazily pre-warms libmpv after Frame 1 settles so cold app start remains instant (<100ms). */
    fun prewarmAsync(context: Context, scope: CoroutineScope, settingsProvider: () -> AppSettings) {
        appContextRef = context.applicationContext
        if (!prewarmScheduled.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        scope.launch(Dispatchers.IO) {
            delay(450L)
            val eng = PlayerSessionHolder.getOrCreateEngine(appCtx)
            if (!eng.isReady) {
                val ok = runCatching { eng.initialize(settingsProvider()) }.getOrDefault(false)
                Log.i(TAG, "AetherEngineHost pre-warm complete (ready=$ok)")
            }
        }
    }

    // --- Single Source of Truth State Publishers ---

    fun publishMediaState(
        context: Context,
        mediaKey: String,
        uri: String,
        filePathHint: String?,
        title: String,
        artist: String = "",
        album: String = "",
        durationMs: Long = 0L,
        positionMs: Long = 0L,
        speed: Float = 1f,
        isPlaying: Boolean,
        isBuffering: Boolean = false,
        isAudioOnly: Boolean,
        isVault: Boolean = false,
        artworkBitmap: Bitmap? = null,
        hasNext: Boolean? = null,
        hasPrevious: Boolean? = null,
    ) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        val qState = AudioQueueManager.state.value
        val resolvedHasNext = hasNext ?: if (isAudioOnly) {
            qState.hasNext
        } else {
            AudioQueueManager.getNextVideoAfter(mediaKey) != null
        }
        val resolvedHasPrev = hasPrevious ?: if (isAudioOnly) {
            qState.hasPrevious
        } else {
            val vq = AudioQueueManager.videoQueue.value
            vq.indexOfFirst { it.mediaKey == mediaKey } > 0
        }

        val current = _mediaSnapshot.value
        val sameMedia = current.mediaKey == mediaKey && mediaKey.isNotBlank()
        val finalArt = artworkBitmap ?: if (sameMedia) current.artworkBitmap else null
        val finalArtist = artist.ifBlank { if (sameMedia) current.artist else "" }
        val finalAlbum = album.ifBlank { if (sameMedia) current.album else "" }
        val finalDuration = if (durationMs > 0L) durationMs else if (sameMedia) current.durationMs else 0L

        val changed = !current.isActive ||
            current.mediaKey != mediaKey ||
            current.isPlaying != isPlaying ||
            current.isBuffering != isBuffering ||
            current.playbackSpeed != speed.coerceAtLeast(0.25f) ||
            current.durationMs != finalDuration ||
            current.title != title ||
            current.artist != finalArtist ||
            current.album != finalAlbum ||
            current.hasNext != resolvedHasNext ||
            current.hasPrevious != resolvedHasPrev ||
            current.isAudioOnly != isAudioOnly ||
            current.artworkBitmap !== finalArt

        _mediaSnapshot.update { prev ->
            prev.copy(
                isActive = true,
                mediaKey = mediaKey,
                uri = uri,
                filePathHint = filePathHint ?: if (sameMedia) prev.filePathHint else null,
                title = title.ifBlank { prev.title },
                artist = finalArtist,
                album = finalAlbum,
                isPlaying = isPlaying,
                isBuffering = isBuffering,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = finalDuration.coerceAtLeast(0L),
                playbackSpeed = speed.coerceAtLeast(0.25f),
                artworkBitmap = finalArt,
                hasNext = resolvedHasNext,
                hasPrevious = resolvedHasPrev,
                isAudioOnly = isAudioOnly,
                isVault = isVault,
                stateRevision = if (changed) prev.stateRevision + 1L else prev.stateRevision,
            )
        }
        PlayerSessionHolder.updatePlaying(isPlaying)
        PlayerSessionHolder.getEngineOrNull()?.setAudioOnlyBufferTuning(isAudioOnly)
        AetherMediaPlaybackService.ensureRunning(appCtx)
    }

    /** Updates position silently without incrementing [AetherMediaSnapshot.stateRevision]. */
    fun updatePositionOnly(positionMs: Long) {
        _mediaSnapshot.update { prev ->
            if (!prev.isActive) prev else prev.copy(positionMs = positionMs.coerceAtLeast(0L))
        }
    }

    fun onPlayingChanged(isPlaying: Boolean, positionMs: Long? = null) {
        val eng = PlayerSessionHolder.getEngineOrNull()
        val pos = positionMs ?: ((eng?.getPositionSeconds() ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
        PlayerSessionHolder.updatePlaying(isPlaying)
        _mediaSnapshot.update { prev ->
            if (!prev.isActive) prev
            else prev.copy(
                isPlaying = isPlaying,
                isBuffering = false,
                positionMs = pos,
                stateRevision = prev.stateRevision + 1L,
            )
        }
    }

    fun onSeekCompleted(positionMs: Long, isPlaying: Boolean? = null) {
        _mediaSnapshot.update { prev ->
            if (!prev.isActive) prev
            else prev.copy(
                positionMs = positionMs.coerceAtLeast(0L),
                isPlaying = isPlaying ?: prev.isPlaying,
                stateRevision = prev.stateRevision + 1L,
            )
        }
    }

    fun onSpeedChanged(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        _mediaSnapshot.update { prev ->
            if (!prev.isActive) prev
            else prev.copy(playbackSpeed = clamped, stateRevision = prev.stateRevision + 1L)
        }
    }

    fun onArtworkResolved(mediaKey: String, artwork: Bitmap?, artist: String? = null, album: String? = null) {
        _mediaSnapshot.update { prev ->
            if (!prev.isActive || prev.mediaKey != mediaKey) prev
            else prev.copy(
                artworkBitmap = artwork ?: prev.artworkBitmap,
                artist = if (!artist.isNullOrBlank() && prev.artist.isBlank()) artist else prev.artist,
                album = if (!album.isNullOrBlank() && prev.album.isBlank()) album else prev.album,
                stateRevision = prev.stateRevision + 1L,
            )
        }
    }

    // --- Unified Playback Commands (used by MediaSessionCompat, Notification, UI) ---

    fun play(context: Context) {
        val appCtx = context.applicationContext
        val snap = _mediaSnapshot.value
        requestAudioFocus(appCtx, isMusic = snap.isAudioOnly)
        val eng = PlayerSessionHolder.getEngineOrNull() ?: return
        hostScope.launch {
            eng.setPaused(false)
            onPlayingChanged(true)
        }
    }

    fun pause(context: Context? = null, clearResumeFlag: Boolean = true) {
        if (clearResumeFlag) resumeOnFocusGain = false
        val eng = PlayerSessionHolder.getEngineOrNull() ?: return
        hostScope.launch {
            eng.setPaused(true)
            onPlayingChanged(false)
        }
    }

    fun togglePlayPause(context: Context) {
        if (_mediaSnapshot.value.isPlaying) pause(context) else play(context)
    }

    fun seekToMs(positionMs: Long) {
        val safeMs = positionMs.coerceAtLeast(0L)
        val sec = safeMs / 1000.0
        onSeekCompleted(safeMs)
        hostScope.launch(Dispatchers.IO) {
            PlayerSessionHolder.getEngineOrNull()?.seekExactNow(sec)
        }
    }

    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 4.0f)
        onSpeedChanged(clamped)
        hostScope.launch {
            PlayerSessionHolder.getEngineOrNull()?.setSpeed(clamped.toDouble())
        }
    }

    fun skipNext(context: Context) {
        val snap = _mediaSnapshot.value
        if (snap.isAudioOnly) {
            AudioQueueManager.playNext(context)
        } else {
            val next = AudioQueueManager.getNextVideoAfter(snap.mediaKey) ?: return
            PlayerActivity.launchVideo(context.applicationContext, next)
        }
    }

    fun skipPrevious(context: Context) {
        val snap = _mediaSnapshot.value
        if (snap.isAudioOnly) {
            AudioQueueManager.playPrevious(context)
        } else {
            val vq = AudioQueueManager.videoQueue.value
            val idx = vq.indexOfFirst { it.mediaKey == snap.mediaKey }
            if (idx > 0) {
                PlayerActivity.launchVideo(context.applicationContext, vq[idx - 1])
            } else {
                seekToMs(0L)
            }
        }
    }

    /** Explicit full stop invoked only on mini-player Close (X), notification Stop/dismiss, or non-BG video exit. */
    fun stopAndRelease(context: Context) {
        val appCtx = context.applicationContext
        abandonAudioFocus(appCtx)
        _mediaSnapshot.value = AetherMediaSnapshot(isActive = false, stateRevision = _mediaSnapshot.value.stateRevision + 1L)
        AudioQueueManager.clear()
        AetherMediaPlaybackService.stop(appCtx)
        PlayerSessionHolder.releaseEngine()
    }
}
