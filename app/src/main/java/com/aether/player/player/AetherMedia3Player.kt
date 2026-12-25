package com.aether.player.player

import android.content.Context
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

    @Volatile
    private var cachedArtworkBytes: ByteArray? = null

    fun setArtworkBytes(bytes: ByteArray?) {
        cachedArtworkBytes = bytes
    }

    /** Triggers a Media3 state push strictly on discrete state transitions. */
    fun refreshState() {
        invalidateState()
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

        val item = MediaItemData.Builder(snap.mediaKey.ifBlank { "aether_media" })
            .setMediaItem(
                MediaItem.Builder()
                    .setMediaId(snap.mediaKey.ifBlank { "aether_media" })
                    .setMediaMetadata(metadataBuilder.build())
                    .build(),
            )
            .setDurationUs(if (snap.durationMs > 0L) snap.durationMs * 1000L else C.TIME_UNSET)
            .setIsSeekable(snap.durationMs > 0L)
            .build()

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
        if (snap.hasNext) {
            commandsBuilder.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
        }
        if (snap.hasPrevious) {
            commandsBuilder.addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        }

        val playbackState = when {
            !snap.isActive -> Player.STATE_IDLE
            snap.isBuffering -> Player.STATE_BUFFERING
            else -> Player.STATE_READY
        }

        return State.Builder()
            .setAvailableCommands(commandsBuilder.build())
            .setPlaylist(if (snap.isActive) listOf(item) else emptyList())
            .setCurrentMediaItemIndex(if (snap.isActive) 0 else C.INDEX_UNSET)
            .setPlayWhenReady(snap.isPlaying, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setPlaybackParameters(PlaybackParameters(snap.playbackSpeed.coerceIn(0.25f, 4.0f)))
            .setContentPositionMs(snap.positionMs.coerceAtLeast(0L))
            .setSeekBackIncrementMs(10_000L)
            .setSeekForwardIncrementMs(10_000L)
            .build()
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
