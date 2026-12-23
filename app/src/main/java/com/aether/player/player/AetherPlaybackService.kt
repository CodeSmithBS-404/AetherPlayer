package com.aether.player.player

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.aether.player.AetherApplication
import com.aether.player.MainActivity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Compliant Foreground [MediaSessionService] respecting strict media classification:
 * - **Video (`isAudioOnly == false`):** Only runs in background when explicitly armed via the
 *   player HUD Background Play button (`isManualBgPlayArmed == true`). If the screen turns off
 *   or app goes to background without manual arming, playback pauses immediately.
 * - **Music / Audio (`isAudioOnly == true`):** Auto-continues cleanly with lock-screen and
 *   Bluetooth AVRCP controls.
 */
class AetherPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaSession: MediaSession? = null
    private var playerBridge: MpvSessionPlayerBridge? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var idleStopJob: Job? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var receiversRegistered = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val engine = PlayerSessionHolder.getEngineOrNull() ?: return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                serviceScope.launch { engine.setPaused(true) }
                PlayerSessionHolder.updatePlaying(false)
                releaseWakeLock()
                playerBridge?.invalidate()
                scheduleIdleShutdown()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> engine.setVolumeDuckScale(0.25f)
            AudioManager.AUDIOFOCUS_GAIN -> engine.setVolumeDuckScale(1.0f)
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    serviceScope.launch {
                        PlayerSessionHolder.getEngineOrNull()?.setPaused(true)
                        PlayerSessionHolder.updatePlaying(false)
                        releaseWakeLock()
                        playerBridge?.invalidate()
                        scheduleIdleShutdown()
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    serviceScope.launch {
                        val prefs = (application as AetherApplication).userPreferences
                        val mode = runCatching { prefs.settings.first().backgroundPlayMode }
                            .getOrDefault(com.aether.player.core.model.BackgroundPlayMode.ALWAYS)
                        val action = PlayerSessionHolder.backgroundController.onScreenOff(
                            isPlaying = PlayerSessionHolder.isPlaying.value,
                            mode = mode,
                        )
                        if (action == BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO) {
                            PlayerSessionHolder.setBackgroundMode(true)
                            if (!PlayerSessionHolder.isAudioOnly.value) {
                                PlayerSessionHolder.getEngineOrNull()?.enterZeroVideoMode()
                            }
                            requestAudioFocus()
                            acquireWakeLock()
                        } else {
                            PlayerSessionHolder.getEngineOrNull()?.setPaused(true)
                            PlayerSessionHolder.updatePlaying(false)
                            releaseWakeLock()
                            stopSelf()
                        }
                        playerBridge?.invalidate()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AetherPlayer::BackgroundAudioWakeLock",
        ).apply { setReferenceCounted(false) }

        val bridge = MpvSessionPlayerBridge()
        playerBridge = bridge

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, bridge)
            .setSessionActivity(sessionActivity)
            .build()

        registerReceivers()
        observeSessionState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ENTER_BG -> {
                val allowed = PlayerSessionHolder.isAudioOnly.value ||
                    PlayerSessionHolder.backgroundController.isManualBgPlayArmed
                if (!allowed) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                PlayerSessionHolder.setBackgroundMode(true)
                if (!PlayerSessionHolder.isAudioOnly.value) {
                    PlayerSessionHolder.getEngineOrNull()?.enterZeroVideoMode()
                }
                if (PlayerSessionHolder.isPlaying.value) {
                    requestAudioFocus()
                    acquireWakeLock()
                    idleStopJob?.cancel()
                } else {
                    scheduleIdleShutdown()
                }
                playerBridge?.invalidate()
            }
            ACTION_STOP_SERVICE -> stopAndRelease()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun observeSessionState() {
        serviceScope.launch {
            PlayerSessionHolder.isPlaying.collect { playing ->
                if (playing && PlayerSessionHolder.isBackgroundMode.value) {
                    requestAudioFocus()
                    acquireWakeLock()
                    idleStopJob?.cancel()
                } else {
                    releaseWakeLock()
                    if (PlayerSessionHolder.isBackgroundMode.value) {
                        scheduleIdleShutdown()
                    }
                }
                playerBridge?.invalidate()
            }
        }
        serviceScope.launch {
            PlayerSessionHolder.activeTitle.collect { playerBridge?.invalidate() }
        }
    }

    private fun scheduleIdleShutdown() {
        idleStopJob?.cancel()
        idleStopJob = serviceScope.launch {
            val prefs = (application as AetherApplication).userPreferences
            val idleMinutes = runCatching { prefs.settings.first().idleStopMinutes }.getOrDefault(3)
            if (idleMinutes <= 0) return@launch
            delay(idleMinutes * 60_000L)
            if (!PlayerSessionHolder.isPlaying.value && PlayerSessionHolder.isBackgroundMode.value) {
                stopAndRelease()
            }
        }
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(
                if (PlayerSessionHolder.isAudioOnly.value) AudioAttributes.CONTENT_TYPE_MUSIC
                else AudioAttributes.CONTENT_TYPE_MOVIE,
            )
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .setWillPauseWhenDucked(false)
            .build()
        audioFocusRequest = request
        manager.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun acquireWakeLock() {
        wakeLock?.takeIf { !it.isHeld }?.acquire(4 * 60 * 60 * 1000L)
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun registerReceivers() {
        if (receiversRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.registerReceiver(this, systemReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(systemReceiver, filter)
        }
        receiversRegistered = true
    }

    private fun stopAndRelease() {
        idleStopJob?.cancel()
        releaseWakeLock()
        abandonAudioFocus()
        PlayerSessionHolder.releaseEngine()
        stopSelf()
    }

    override fun onDestroy() {
        idleStopJob?.cancel()
        releaseWakeLock()
        abandonAudioFocus()
        if (receiversRegistered) {
            runCatching { unregisterReceiver(systemReceiver) }
            receiversRegistered = false
        }
        mediaSession?.release()
        mediaSession = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private inner class MpvSessionPlayerBridge : SimpleBasePlayer(android.os.Looper.getMainLooper()) {

        fun invalidate() { invalidateState() }

        override fun getState(): State {
            val engine = PlayerSessionHolder.getEngineOrNull()
            val title = PlayerSessionHolder.activeTitle.value
            val isMusic = PlayerSessionHolder.isAudioOnly.value
            val playing = engine != null && !engine.getPaused()
            val durationMs = ((engine?.getDurationSeconds() ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)
            val positionMs = ((engine?.getPositionSeconds() ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)

            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(if (isMusic) "AetherPlayer Music" else "AetherPlayer Background Audio")
                .build()
            val item = MediaItemData.Builder(PlayerSessionHolder.activeMediaKey.value.ifBlank { "aether_media" })
                .setMediaItem(MediaItem.Builder().setMediaMetadata(metadata).build())
                .setDurationUs(if (durationMs > 0L) durationMs * 1000L else androidx.media3.common.C.TIME_UNSET)
                .build()

            val commands = Player.Commands.Builder()
                .addAll(
                    Player.COMMAND_PLAY_PAUSE,
                    Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_BACK,
                    Player.COMMAND_SEEK_FORWARD,
                    Player.COMMAND_STOP,
                )
                .build()

            return State.Builder()
                .setAvailableCommands(commands)
                .setPlaylist(listOf(item))
                .setCurrentMediaItemIndex(0)
                .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(if (engine != null) Player.STATE_READY else Player.STATE_IDLE)
                .setContentPositionMs(positionMs)
                .build()
        }

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            val engine = PlayerSessionHolder.getEngineOrNull()
            serviceScope.launch {
                engine?.setPaused(!playWhenReady)
                PlayerSessionHolder.updatePlaying(playWhenReady && engine != null)
                invalidateState()
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            val engine = PlayerSessionHolder.getEngineOrNull()
            serviceScope.launch {
                when (seekCommand) {
                    Player.COMMAND_SEEK_BACK -> engine?.seekRelative(-10.0)
                    Player.COMMAND_SEEK_FORWARD -> engine?.seekRelative(10.0)
                    else -> engine?.seekAbsolute(positionMs / 1000.0)
                }
                invalidateState()
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            stopAndRelease()
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        const val ACTION_ENTER_BG = "com.aether.player.action.ENTER_BACKGROUND_PLAY"
        const val ACTION_STOP_SERVICE = "com.aether.player.action.STOP_SERVICE"

        fun startBackgroundPlay(context: Context) {
            if (!PlayerSessionHolder.isAudioOnly.value &&
                !PlayerSessionHolder.backgroundController.isManualBgPlayArmed
            ) {
                return
            }
            val intent = Intent(context, AetherPlaybackService::class.java).apply {
                action = ACTION_ENTER_BG
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully avoid ForegroundServiceStartNotAllowedException on Android 12–15
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AetherPlaybackService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
