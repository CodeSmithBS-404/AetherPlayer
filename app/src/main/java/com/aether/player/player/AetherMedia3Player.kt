package com.aether.player.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * AndroidX Media3 `1.11.2` [SimpleBasePlayer] backed directly by the persistent
 * singleton [AetherEngineHost].
 *
 * - Maps [AetherEngineHost.mediaSnapshot] into [SimpleBasePlayer.State].
 * - Drives [AetherEngineHost] directly for play/pause, seek, skip, speed, and stop.
 * - [refreshState] calls [invalidateState] ONLY on discrete state transitions
 *   (`stateRevision` changes), never on 250ms UI progress ticks.
 */
@OptIn(UnstableApi::class)
class AetherMedia3Player(
    private val context: Context,
    looper: Looper = Looper.getMainLooper(),
    private val onStopRequested: () -> Unit = {},
) : SimpleBasePlayer(looper) {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var isReleasedFlag: Boolean = false

    @Volatile
    private var cachedArtworkBytes: ByteArray? = null

    fun setArtworkBytes(bytes: ByteArray?) {
        // Guard Binder IPC size limit (< 200 KB) to prevent TransactionTooLargeException
        cachedArtworkBytes = bytes?.takeIf { it.isNotEmpty() && it.size <= MAX_ARTWORK_BYTES }
    }

    /** Triggers a Media3 state push strictly on the main Looper (never from JNI or Dispatchers.IO). */
    fun refreshState() {
        if (isReleasedFlag) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!isReleasedFlag) runCatching { invalidateState() }
        } else {
            mainHandler.post {
                if (!isReleasedFlag) runCatching { invalidateState() }
            }
        }
    }

    override fun handleRelease(): ListenableFuture<*> {
        isReleasedFlag = true
        mainHandler.removeCallbacksAndMessages(null)
        return Futures.immediateVoidFuture()
    }

    override fun getState(): State {
        val snap = AetherEngineHost.mediaSnapshot.value
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(snap.title.ifBlank { "AetherPlayer" })
            .setDisplayTitle(snap.title.ifBlank { "AetherPlayer" })
            .setArtist(
                snap.artist.ifBlank {
                    if (snap.isAudioOnly) "Aether Music" else "Aether Video"
                },
            )
            .setAlbumTitle(snap.album)
        cachedArtworkBytes?.let { bytes ->
            metadataBuilder.setArtworkData(bytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        }

        val hasActiveMedia = snap.isActive && snap.mediaKey.isNotBlank()
        val safeDurationUs = if (snap.durationMs > 0L) snap.durationMs * 1000L else C.TIME_UNSET
        val safePositionMs = snap.positionMs.coerceAtLeast(0L)

        val commandsBuilder = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_SEEK_BACK,
                Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SET_SPEED_AND_PITCH,
                Player.COMMAND_STOP,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE,
            )
        if (hasActiveMedia && snap.hasNext) {
            commandsBuilder.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (hasActiveMedia && snap.hasPrevious) {
            commandsBuilder.addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }

        if (!hasActiveMedia) {
            return State.Builder()
                .setAvailableCommands(commandsBuilder.build())
                .setPlaylist(emptyList())
                .setCurrentMediaItemIndex(C.INDEX_UNSET)
                .setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setPlaybackState(Player.STATE_IDLE)
                .setContentPositionMs(0L)
                .build()
        }

        val item = MediaItemData.Builder(snap.mediaKey)
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId(snap.mediaKey)
                    .setMediaMetadata(metadataBuilder.build())
                    .build(),
            )
            .setDurationUs(safeDurationUs)
            .setIsSeekable(snap.durationMs > 0L)
            .build()

        val playbackState = if (snap.isBuffering) Player.STATE_BUFFERING else Player.STATE_READY

        return State.Builder()
            .setAvailableCommands(commandsBuilder.build())
            .setPlaylist(listOf(item))
            .setCurrentMediaItemIndex(0)
            .setPlayWhenReady(snap.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setPlaybackParameters(PlaybackParameters(snap.playbackSpeed.coerceIn(0.25f, 4.0f)))
            .setContentPositionMs(safePositionMs)
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
    }

    companion object {
        private const val MAX_ARTWORK_BYTES = 200 * 1024
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            AetherEngineHost.play(context)
        } else {
            AetherEngineHost.pause(context)
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        val snap = AetherEngineHost.mediaSnapshot.value
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> AetherEngineHost.skipNext(context)

            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> AetherEngineHost.skipPrevious(context)

            Player.COMMAND_SEEK_BACK -> {
                val target = (snap.positionMs - 10_000L).coerceAtLeast(0L)
                AetherEngineHost.seekToMs(target)
            }

            Player.COMMAND_SEEK_FORWARD -> {
                val maxDur = if (snap.durationMs > 0L) snap.durationMs else Long.MAX_VALUE
                val target = (snap.positionMs + 10_000L).coerceAtMost(maxDur)
                AetherEngineHost.seekToMs(target)
            }

            else -> {
                if (positionMs != C.TIME_UNSET) {
                    AetherEngineHost.seekToMs(positionMs.coerceAtLeast(0L))
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters): ListenableFuture<*> {
        val clamped = playbackParameters.speed.coerceIn(0.25f, 4.0f)
        AetherEngineHost.setSpeed(clamped)
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        AetherEngineHost.pause(context)
        onStopRequested()
        return Futures.immediateVoidFuture()
    }
}
