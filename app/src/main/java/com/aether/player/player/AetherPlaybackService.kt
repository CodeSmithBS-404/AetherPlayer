package com.aether.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.aether.player.AetherApplication
import com.aether.player.MainActivity
import com.aether.player.R
import com.aether.player.core.model.BackgroundPlayMode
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
 * MX Player–style Foreground [MediaSessionService] owning background playback lifetime:
 * - Explicitly calls `startForeground(..., FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)` immediately
 *   when entering background so Android 14–17 NEVER kills or stops background audio.
 * - Rich notification controls: Previous, Rewind 10s, Play/Pause, Forward 10s, Next, Close (X).
 * - Tapping the notification re-opens `PlayerActivity` for background video OR `MainActivity` for music.
 * - Cleanly releases `PARTIAL_WAKE_LOCK` on pause, pauses on calls & headphone unplug, and auto-stops after idle.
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
    private var isForegroundPosted = false

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val engine = PlayerSessionHolder.getEngineOrNull() ?: return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                serviceScope.launch { engine.setPaused(true) }
                PlayerSessionHolder.updatePlaying(false)
                releaseWakeLock()
                abandonAudioFocus()
                updateNotificationIfForeground()
                playerBridge?.invalidate()
                scheduleIdleShutdown()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                serviceScope.launch { engine.setPaused(true) }
                PlayerSessionHolder.updatePlaying(false)
                releaseWakeLock()
                updateNotificationIfForeground()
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
                        abandonAudioFocus()
                        updateNotificationIfForeground()
                        playerBridge?.invalidate()
                        scheduleIdleShutdown()
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    serviceScope.launch {
                        val prefs = (application as AetherApplication).userPreferences
                        val mode = runCatching { prefs.settings.first().backgroundPlayMode }
                            .getOrDefault(BackgroundPlayMode.ALWAYS)
                        val action = PlayerSessionHolder.backgroundController.onScreenOff(
                            isPlaying = PlayerSessionHolder.isPlaying.value,
                            mode = mode,
                        )
                        if (action == BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO) {
                            PlayerSessionHolder.setBackgroundMode(true)
                            if (!PlayerSessionHolder.isAudioOnly.value) {
                                PlayerSessionHolder.getEngineOrNull()?.enterZeroVideoMode()
                            }
                            promoteToForeground()
                            requestAudioFocus()
                            acquireWakeLock()
                        } else {
                            PlayerSessionHolder.getEngineOrNull()?.setPaused(true)
                            PlayerSessionHolder.updatePlaying(false)
                            releaseWakeLock()
                            if (isForegroundPosted) stopForeground(STOP_FOREGROUND_REMOVE)
                            isForegroundPosted = false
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
        createNotificationChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AetherPlayer::BackgroundAudioWakeLock",
        ).apply { setReferenceCounted(false) }

        val bridge = MpvSessionPlayerBridge()
        playerBridge = bridge

        mediaSession = MediaSession.Builder(this, bridge)
            .setSessionActivity(buildContentPendingIntent())
            .build()

        registerReceivers()
        observeSessionState()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_ENTER_BG -> {
                val allowed = PlayerSessionHolder.isAudioOnly.value ||
                    PlayerSessionHolder.backgroundController.isManualBgPlayArmed ||
                    PlayerSessionHolder.backgroundController.autoBgForSession
                if (!allowed) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                PlayerSessionHolder.setBackgroundMode(true)
                // Release engine's direct AudioFocus before service acquires its own so Android never fires self-inflicted AUDIOFOCUS_LOSS!
                PlayerSessionHolder.getEngineOrNull()?.abandonDirectAudioFocus()
                // CRITICAL: Always promote to foreground immediately for Android 14–17 compliance!
                promoteToForeground()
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
            ACTION_TOGGLE_PLAY -> {
                serviceScope.launch {
                    val engine = PlayerSessionHolder.getEngineOrNull() ?: return@launch
                    engine.togglePlayPause()
                    val nowPlaying = !engine.getPaused()
                    PlayerSessionHolder.updatePlaying(nowPlaying)
                    updateNotificationIfForeground()
                    playerBridge?.invalidate()
                }
            }
            ACTION_REWIND_10 -> {
                serviceScope.launch { PlayerSessionHolder.getEngineOrNull()?.seekRelative(-10.0) }
            }
            ACTION_FORWARD_10 -> {
                serviceScope.launch { PlayerSessionHolder.getEngineOrNull()?.seekRelative(10.0) }
            }
            ACTION_PREV -> {
                AudioQueueManager.playPrevious(this)
                updateNotificationIfForeground()
            }
            ACTION_NEXT -> {
                AudioQueueManager.playNext(this)
                updateNotificationIfForeground()
            }
            ACTION_PAUSE_DETACH -> {
                idleStopJob?.cancel()
                releaseWakeLock()
                abandonAudioFocus()
                if (isForegroundPosted) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    isForegroundPosted = false
                }
                stopSelf()
            }
            ACTION_STOP_SERVICE -> stopAndRelease()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    private fun promoteToForeground() {
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundPosted = true
        }
    }

    private fun updateNotificationIfForeground() {
        if (!isForegroundPosted) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildContentPendingIntent(): PendingIntent {
        val isVideoBg = !PlayerSessionHolder.isAudioOnly.value && PlayerSessionHolder.activeMediaKey.value.isNotBlank()
        val targetIntent = if (isVideoBg) {
            Intent(this, PlayerActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(PlayerActivity.EXTRA_MEDIA_KEY, PlayerSessionHolder.activeMediaKey.value)
                putExtra(PlayerActivity.EXTRA_URI, PlayerSessionHolder.activeUri.value)
                putExtra(PlayerActivity.EXTRA_TITLE, PlayerSessionHolder.activeTitle.value)
                putExtra(PlayerActivity.EXTRA_IS_VAULT, PlayerSessionHolder.isActiveVault.value)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_EXPAND_AUDIO, true)
            }
        }
        return PendingIntent.getActivity(
            this,
            100,
            targetIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, AetherPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(): Notification {
        val playing = PlayerSessionHolder.isPlaying.value
        val title = PlayerSessionHolder.activeTitle.value.ifBlank { "AetherPlayer" }
        val isMusic = PlayerSessionHolder.isAudioOnly.value

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(if (isMusic) "AetherPlayer Music" else "Background Audio · Video off")
            .setContentIntent(buildContentPendingIntent())
            .setDeleteIntent(actionPendingIntent(ACTION_STOP_SERVICE, 99))
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(android.R.drawable.ic_media_previous, "Previous", actionPendingIntent(ACTION_PREV, 1))
            .addAction(android.R.drawable.ic_media_rew, "Rewind 10s", actionPendingIntent(ACTION_REWIND_10, 2))
            .addAction(
                if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (playing) "Pause" else "Play",
                actionPendingIntent(ACTION_TOGGLE_PLAY, 3),
            )
            .addAction(android.R.drawable.ic_media_ff, "Forward 10s", actionPendingIntent(ACTION_FORWARD_10, 4))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", actionPendingIntent(ACTION_STOP_SERVICE, 5))
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Background Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Controls for background video audio & music playback"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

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
                updateNotificationIfForeground()
                playerBridge?.invalidate()
            }
        }
        serviceScope.launch {
            PlayerSessionHolder.activeTitle.collect {
                updateNotificationIfForeground()
                playerBridge?.invalidate()
            }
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
        abandonAudioFocus()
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
        PlayerSessionHolder.backgroundController.onExplicitStop()
        PlayerSessionHolder.releaseEngine()
        AudioQueueManager.clear()
        if (isForegroundPosted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            isForegroundPosted = false
        }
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

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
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
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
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
                updateNotificationIfForeground()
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
        private const val CHANNEL_ID = "aether_bg_playback_v2"
        private const val NOTIFICATION_ID = 4102

        const val EXTRA_EXPAND_AUDIO = "extra_expand_audio"
        const val ACTION_ENTER_BG = "com.aether.player.action.ENTER_BACKGROUND_PLAY"
        const val ACTION_TOGGLE_PLAY = "com.aether.player.action.TOGGLE_PLAY"
        const val ACTION_REWIND_10 = "com.aether.player.action.REWIND_10"
        const val ACTION_FORWARD_10 = "com.aether.player.action.FORWARD_10"
        const val ACTION_PREV = "com.aether.player.action.PREV"
        const val ACTION_NEXT = "com.aether.player.action.NEXT"
        const val ACTION_PAUSE_DETACH = "com.aether.player.action.PAUSE_DETACH"
        const val ACTION_STOP_SERVICE = "com.aether.player.action.STOP_SERVICE"

        fun startBackgroundPlay(context: Context) {
            if (!PlayerSessionHolder.isAudioOnly.value &&
                !PlayerSessionHolder.backgroundController.isManualBgPlayArmed &&
                !PlayerSessionHolder.backgroundController.autoBgForSession
            ) {
                return
            }
            val intent = Intent(context, AetherPlaybackService::class.java).apply {
                action = ACTION_ENTER_BG
            }
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully avoid ForegroundServiceStartNotAllowedException on Android 12–17
            }
        }

        /** Stops notification only without destroying the live `MpvPlayerEngine` (safe for screen lock!). */
        fun pauseNotificationOnly(context: Context) {
            val intent = Intent(context, AetherPlaybackService::class.java).apply {
                action = ACTION_PAUSE_DETACH
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, AetherPlaybackService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
