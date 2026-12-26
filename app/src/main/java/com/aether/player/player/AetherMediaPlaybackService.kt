package com.aether.player.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.PowerManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.aether.player.MainActivity
import com.aether.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

/**
 * The **ONLY** playback foreground service, Media3 `MediaSession`, notification channel,
 * and `NOTIFICATION_ID` in AetherPlayer (`v4.1.0` — AndroidX Media3 `1.11.2`).
 *
 * Uses [AetherMedia3Player] ([androidx.media3.common.SimpleBasePlayer]) and
 * [DefaultMediaNotificationProvider] so SystemUI / Control Center / Lock Screen /
 * Bluetooth render strictly ONE unified media card with zero legacy `MediaSessionCompat`.
 */
@OptIn(UnstableApi::class)
class AetherMediaPlaybackService : MediaSessionService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var notificationManager: NotificationManager
    private lateinit var media3Player: AetherMedia3Player
    private var mediaSession: MediaSession? = null

    private var wakeLock: PowerManager.WakeLock? = null
    private var noisyReceiverRegistered = false
    private var artworkJob: Job? = null
    private var lastArtworkKey: String = ""
    private var lastArtworkGenId: Int = -1
    private var lastPushedRevision: Long = -1L

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Log.i(TAG, "ACTION_AUDIO_BECOMING_NOISY — auto-pausing playback")
                AetherEngineHost.pause(this@AetherMediaPlaybackService)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        cleanupLegacyNotifications()
        createNotificationChannel()

        // Single canonical Media3 NotificationProvider matching channel aether_media_playback
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setNotificationId(NOTIFICATION_ID)
            .setChannelName(R.string.app_name)
            .build().apply {
                setSmallIcon(R.drawable.ic_launcher_monochrome)
            }
        setMediaNotificationProvider(provider)

        media3Player = AetherMedia3Player(
            context = this,
            onStopRequested = { shutdownServiceAndCancel() },
        )

        mediaSession = MediaSession.Builder(this, media3Player)
            .setId(SESSION_ID)
            .setSessionActivity(buildOpenActivePlayerIntent())
            .build()

        // Observe single source of truth; invalidate Media3 strictly on discrete stateRevision bumps
        serviceScope.launch {
            AetherEngineHost.mediaSnapshot
                .distinctUntilChangedBy { it.stateRevision }
                .collect { snap ->
                    handleSnapshot(snap)
                }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val snap = AetherEngineHost.mediaSnapshot.value
        if (!snap.isPlaying) {
            shutdownServiceAndCancel()
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun handleSnapshot(snap: AetherMediaSnapshot) {
        if (!snap.isActive || snap.mediaKey.isBlank()) {
            unregisterNoisyReceiver()
            releaseWakeLock()
            media3Player.setArtworkBytes(null)
            if (snap.stateRevision != lastPushedRevision) {
                lastPushedRevision = snap.stateRevision
                media3Player.refreshState()
            }
            return
        }

        // Playing-only wake lock and headphone-unplug receiver
        if (snap.isPlaying) {
            registerNoisyReceiver()
            acquireWakeLock()
        } else {
            unregisterNoisyReceiver()
            releaseWakeLock()
        }

        // Compress or resolve artwork strictly on Dispatchers.IO (<= 512px)
        val snapArt = snap.artworkBitmap
        if (snap.mediaKey != lastArtworkKey) {
            lastArtworkKey = snap.mediaKey
            lastArtworkGenId = snapArt?.generationId ?: -1
            if (snapArt != null) {
                compressAndPublishArtwork(snap.mediaKey, snapArt)
            } else if (!snap.isVault && snap.uri.isNotBlank()) {
                media3Player.setArtworkBytes(null)
                fetchArtworkAsync(snap)
            } else {
                media3Player.setArtworkBytes(null)
            }
        } else if (snapArt != null && snapArt.generationId != lastArtworkGenId) {
            lastArtworkGenId = snapArt.generationId
            compressAndPublishArtwork(snap.mediaKey, snapArt)
        }

        if (snap.stateRevision != lastPushedRevision) {
            lastPushedRevision = snap.stateRevision
            media3Player.refreshState()
        }
    }

    private fun compressAndPublishArtwork(targetKey: String, bitmap: Bitmap) {
        artworkJob?.cancel()
        artworkJob = serviceScope.launch(Dispatchers.IO) {
            val bytes = encodeMax512Jpeg(bitmap)
            if (lastArtworkKey == targetKey) {
                media3Player.setArtworkBytes(bytes)
                serviceScope.launch { media3Player.refreshState() }
            }
        }
    }

    private fun fetchArtworkAsync(snap: AetherMediaSnapshot) {
        val targetKey = snap.mediaKey
        artworkJob?.cancel()
        artworkJob = serviceScope.launch(Dispatchers.IO) {
            val bmp: Bitmap? = if (snap.isAudioOnly) {
                val meta = AudioArtworkExtractor.extractAudioMetadata(
                    context = this@AetherMediaPlaybackService,
                    uriString = snap.uri,
                    filePathHint = snap.filePathHint,
                    fallbackTitle = snap.title,
                )
                AetherEngineHost.onArtworkResolved(
                    mediaKey = targetKey,
                    artwork = meta.artwork,
                    artist = meta.artist,
                    album = meta.album,
                )
                meta.artwork
            } else {
                AudioArtworkExtractor.extractVideoPoster(
                    context = this@AetherMediaPlaybackService,
                    uriString = snap.uri,
                    filePathHint = snap.filePathHint,
                )?.also { poster ->
                    AetherEngineHost.onArtworkResolved(mediaKey = targetKey, artwork = poster)
                }
            }
            if (bmp != null && lastArtworkKey == targetKey) {
                val bytes = encodeMax512Jpeg(bmp)
                media3Player.setArtworkBytes(bytes)
                serviceScope.launch { media3Player.refreshState() }
            }
        }
    }

    private fun encodeMax512Jpeg(src: Bitmap): ByteArray? = runCatching {
        val maxDim = maxOf(src.width, src.height)
        val scaled = if (maxDim > 512) {
            val ratio = 512f / maxDim.toFloat()
            Bitmap.createScaledBitmap(
                src,
                (src.width * ratio).toInt().coerceAtLeast(1),
                (src.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            src
        }
        // Step JPEG quality down to stay strictly under 200 KB (avoids Binder TransactionTooLargeException)
        var bytes: ByteArray = ByteArray(0)
        for (q in intArrayOf(85, 70, 55, 40)) {
            bytes = ByteArrayOutputStream().use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                out.toByteArray()
            }
            if (bytes.size <= 200 * 1024) break
        }
        if (scaled !== src && !scaled.isRecycled) scaled.recycle()
        bytes.takeIf { it.isNotEmpty() && it.size <= 200 * 1024 }
    }.getOrNull()

    private fun buildOpenActivePlayerIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_ACTIVE_PLAYER, true)
        }
        return PendingIntent.getActivity(
            this,
            201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        runCatching {
            ContextCompat.registerReceiver(this, becomingNoisyReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun acquireWakeLock() {
        val current = wakeLock
        if (current != null && current.isHeld) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val wl = current ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AetherPlayer:MediaPlayback").apply {
            setReferenceCounted(false)
            wakeLock = this
        }
        runCatching { wl.acquire(WAKE_LOCK_TIMEOUT_MS) }
    }

    private fun releaseWakeLock() {
        val wl = wakeLock ?: return
        if (wl.isHeld) {
            runCatching { wl.release() }
        }
    }

    private fun shutdownServiceAndCancel() {
        unregisterNoisyReceiver()
        releaseWakeLock()
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
        stopSelf()
    }

    private fun cleanupLegacyNotifications() {
        runCatching {
            notificationManager.cancel(LEGACY_NOTIFICATION_ID)
            notificationManager.deleteNotificationChannel(LEGACY_CHANNEL_ID)
        }
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Media Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent controls for video and audio playback"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        notificationManager.createNotificationChannel(channel)
    }

    override fun onDestroy() {
        artworkJob?.cancel()
        unregisterNoisyReceiver()
        releaseWakeLock()
        serviceScope.cancel()
        mediaSession?.run {
            release()
            mediaSession = null
        }
        runCatching { notificationManager.cancel(NOTIFICATION_ID) }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "AetherPlaybackEngine"
        private const val SESSION_ID = "aether_media_session"
        const val CHANNEL_ID = "aether_media_playback"
        const val NOTIFICATION_ID = 4201
        private const val LEGACY_CHANNEL_ID = "aether_bg_playback_v2"
        private const val LEGACY_NOTIFICATION_ID = 4102
        private const val WAKE_LOCK_TIMEOUT_MS = 4L * 60L * 60L * 1000L

        const val EXTRA_OPEN_ACTIVE_PLAYER = "extra_open_active_player"

        fun ensureRunning(context: Context) {
            val intent = Intent(context, AetherMediaPlaybackService::class.java)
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
