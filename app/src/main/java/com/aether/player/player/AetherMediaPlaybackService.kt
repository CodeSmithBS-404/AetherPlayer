package com.aether.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.app.NotificationCompat.MediaStyle
import com.aether.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Persistent foreground service hosting an active [MediaSessionCompat] + [MediaStyle]
 * notification card for **BOTH** video and audio playback so AetherPlayer appears natively
 * in the Notification Shade, Control Center / Quick Settings, and Lock Screen.
 */
class AetherMediaPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSessionCompat
    private var artworkJob: Job? = null
    private var lastArtworkKey: String = ""
    private var cachedArtwork: Bitmap? = null

    private var currentTitle: String = "AetherPlayer"
    private var currentArtist: String = ""
    private var currentAlbum: String = ""
    private var currentDurationMs: Long = 0L
    private var currentPositionMs: Long = 0L
    private var currentSpeed: Float = 1f
    private var currentPlaying: Boolean = false
    private var currentIsAudioOnly: Boolean = false
    private var currentMediaKey: String = ""
    private var currentUri: String = ""
    private var currentFilePath: String? = null
    private var currentIsVault: Boolean = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        mediaSession = MediaSessionCompat(this, "AetherMediaSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    serviceScope.launch {
                        PlayerSessionHolder.getEngineOrNull()?.setPaused(false)
                        PlayerSessionHolder.updatePlaying(true)
                        currentPlaying = true
                        pushSessionAndNotification()
                    }
                }

                override fun onPause() {
                    serviceScope.launch {
                        PlayerSessionHolder.getEngineOrNull()?.setPaused(true)
                        PlayerSessionHolder.updatePlaying(false)
                        currentPlaying = false
                        pushSessionAndNotification()
                    }
                }

                override fun onSkipToNext() {
                    AudioQueueManager.playNext(this@AetherMediaPlaybackService)
                }

                override fun onSkipToPrevious() {
                    AudioQueueManager.playPrevious(this@AetherMediaPlaybackService)
                }

                override fun onSeekTo(pos: Long) {
                    val sec = (pos.coerceAtLeast(0L)) / 1000.0
                    currentPositionMs = pos.coerceAtLeast(0L)
                    serviceScope.launch(Dispatchers.IO) {
                        PlayerSessionHolder.getEngineOrNull()?.seekExactNow(sec)
                    }
                    pushPlaybackState()
                }

                override fun onStop() {
                    serviceScope.launch {
                        PlayerSessionHolder.getEngineOrNull()?.setPaused(true)
                        PlayerSessionHolder.updatePlaying(false)
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                mediaSession.isActive = false
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_PREV -> AudioQueueManager.playPrevious(this)
            ACTION_NEXT -> AudioQueueManager.playNext(this)
            ACTION_TOGGLE_PLAY -> {
                val engine = PlayerSessionHolder.getEngineOrNull()
                if (engine != null) {
                    serviceScope.launch {
                        val nextPlaying = !currentPlaying
                        engine.setPaused(!nextPlaying)
                        PlayerSessionHolder.updatePlaying(nextPlaying)
                        currentPlaying = nextPlaying
                        pushSessionAndNotification()
                    }
                }
            }
            ACTION_UPDATE -> {
                currentTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { currentTitle }
                currentArtist = intent.getStringExtra(EXTRA_ARTIST).orEmpty()
                currentAlbum = intent.getStringExtra(EXTRA_ALBUM).orEmpty()
                currentDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, currentDurationMs)
                currentPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, currentPositionMs)
                currentSpeed = intent.getFloatExtra(EXTRA_SPEED, currentSpeed).coerceAtLeast(0.25f)
                currentPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, currentPlaying)
                currentIsAudioOnly = intent.getBooleanExtra(EXTRA_IS_AUDIO_ONLY, currentIsAudioOnly)
                val newKey = intent.getStringExtra(EXTRA_MEDIA_KEY).orEmpty()
                currentUri = intent.getStringExtra(EXTRA_URI).orEmpty().ifBlank { currentUri }
                currentFilePath = intent.getStringExtra(EXTRA_FILE_PATH) ?: currentFilePath
                currentIsVault = intent.getBooleanExtra(EXTRA_IS_VAULT, currentIsVault)

                if (newKey.isNotBlank() && newKey != currentMediaKey) {
                    currentMediaKey = newKey
                    refreshArtworkAsync()
                }
                mediaSession.isActive = true
                pushSessionAndNotification()
            }
        }
        return START_NOT_STICKY
    }

    private fun refreshArtworkAsync() {
        val key = currentMediaKey
        if (key == lastArtworkKey || currentIsVault) return
        lastArtworkKey = key
        artworkJob?.cancel()
        val uri = currentUri
        val path = currentFilePath
        val isAudio = currentIsAudioOnly
        artworkJob = serviceScope.launch {
            val bmp = if (isAudio) {
                AudioArtworkExtractor.extractAudioMetadata(this@AetherMediaPlaybackService, uri, path, currentTitle).also { meta ->
                    if (currentArtist.isBlank() && meta.artist.isNotBlank()) currentArtist = meta.artist
                    if (currentAlbum.isBlank() && meta.album.isNotBlank()) currentAlbum = meta.album
                }.artwork
            } else {
                AudioArtworkExtractor.extractVideoPoster(this@AetherMediaPlaybackService, uri, path)
            }
            if (currentMediaKey == key) {
                cachedArtwork = bmp
                pushSessionAndNotification()
            }
        }
    }

    private fun pushSessionAndNotification() {
        pushMetadata()
        pushPlaybackState()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground guarded: ${t.message}")
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            runCatching { nm?.notify(NOTIFICATION_ID, notification) }
        }
    }

    private fun pushMetadata() {
        val meta = MediaMetadataCompat.Builder()
            .putString(MediaMetadataCompat.METADATA_KEY_TITLE, currentTitle)
            .putString(
                MediaMetadataCompat.METADATA_KEY_ARTIST,
                currentArtist.ifBlank { if (currentIsAudioOnly) "Aether Music" else "Aether Video" },
            )
            .putString(MediaMetadataCompat.METADATA_KEY_ALBUM, currentAlbum)
            .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, currentDurationMs.coerceAtLeast(0L))
            .apply {
                cachedArtwork?.let { bmp ->
                    putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bmp)
                    putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, bmp)
                }
            }
            .build()
        mediaSession.setMetadata(meta)
    }

    private fun pushPlaybackState() {
        val actions = PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_STOP
        val state = if (currentPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val pb = PlaybackStateCompat.Builder()
            .setActions(actions)
            .setState(state, currentPositionMs.coerceAtLeast(0L), if (currentPlaying) currentSpeed else 0f)
            .build()
        mediaSession.setPlaybackState(pb)
    }

    private fun buildContentIntent(): PendingIntent {
        val reopen = Intent(this, PlayerActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            putExtra(PlayerActivity.EXTRA_MEDIA_KEY, currentMediaKey)
            putExtra(PlayerActivity.EXTRA_URI, currentUri)
            putExtra(PlayerActivity.EXTRA_TITLE, currentTitle)
            putExtra(PlayerActivity.EXTRA_IS_VAULT, currentIsVault)
            putExtra(PlayerActivity.EXTRA_IS_AUDIO_ONLY, currentIsAudioOnly)
        }
        return PendingIntent.getActivity(
            this,
            201,
            reopen,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun actionIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, AetherMediaPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildNotification(): Notification {
        val subtitle = when {
            currentArtist.isNotBlank() && currentAlbum.isNotBlank() -> "$currentArtist · $currentAlbum"
            currentArtist.isNotBlank() -> currentArtist
            currentIsAudioOnly -> "Aether Music"
            else -> "Now Playing"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(currentTitle)
            .setContentText(subtitle)
            .setLargeIcon(cachedArtwork)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(currentPlaying)
            .setContentIntent(buildContentIntent())
            .setDeleteIntent(actionIntent(ACTION_STOP, 299))
            .addAction(android.R.drawable.ic_media_previous, "Previous", actionIntent(ACTION_PREV, 202))
            .addAction(
                if (currentPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (currentPlaying) "Pause" else "Play",
                actionIntent(ACTION_TOGGLE_PLAY, 203),
            )
            .addAction(android.R.drawable.ic_media_next, "Next", actionIntent(ACTION_NEXT, 204))
            .setStyle(
                MediaStyle()
                    .setMediaSession(mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent controls for video and audio playback"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        nm.createNotificationChannel(channel)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        artworkJob?.cancel()
        serviceScope.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AetherPlaybackEngine"
        private const val CHANNEL_ID = "aether_media_playback"
        private const val NOTIFICATION_ID = 4201

        private const val ACTION_UPDATE = "com.aether.player.media.UPDATE"
        private const val ACTION_PREV = "com.aether.player.media.PREV"
        private const val ACTION_TOGGLE_PLAY = "com.aether.player.media.TOGGLE_PLAY"
        private const val ACTION_NEXT = "com.aether.player.media.NEXT"
        private const val ACTION_STOP = "com.aether.player.media.STOP"

        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_ALBUM = "album"
        private const val EXTRA_DURATION_MS = "duration_ms"
        private const val EXTRA_POSITION_MS = "position_ms"
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_IS_PLAYING = "is_playing"
        private const val EXTRA_IS_AUDIO_ONLY = "is_audio_only"
        private const val EXTRA_MEDIA_KEY = "media_key"
        private const val EXTRA_URI = "uri"
        private const val EXTRA_FILE_PATH = "file_path"
        private const val EXTRA_IS_VAULT = "is_vault"

        fun startOrUpdate(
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
            isAudioOnly: Boolean,
            isVault: Boolean = false,
        ) {
            val intent = Intent(context, AetherMediaPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_MEDIA_KEY, mediaKey)
                putExtra(EXTRA_URI, uri)
                putExtra(EXTRA_FILE_PATH, filePathHint)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_DURATION_MS, durationMs)
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_SPEED, speed)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_IS_AUDIO_ONLY, isAudioOnly)
                putExtra(EXTRA_IS_VAULT, isVault)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
                .onFailure { Log.w(TAG, "Unable to start AetherMediaPlaybackService: ${it.message}") }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, AetherMediaPlaybackService::class.java))
            }
        }
    }
}
