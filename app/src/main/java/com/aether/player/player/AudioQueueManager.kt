package com.aether.player.player

import android.content.Context
import com.aether.player.AetherApplication
import com.aether.player.core.model.QueueRepeatMode
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.LrcParser
import com.aether.player.core.util.LyricLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.random.Random

data class AudioPlayerUiState(
    val queue: List<VideoItem> = emptyList(),
    val currentIndex: Int = -1,
    val isExpanded: Boolean = false,
    val repeatMode: QueueRepeatMode = QueueRepeatMode.NONE,
    val shuffleEnabled: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
) {
    val currentTrack: VideoItem? get() = queue.getOrNull(currentIndex)
    val hasNext: Boolean
        get() = when {
            queue.isEmpty() -> false
            repeatMode != QueueRepeatMode.NONE || shuffleEnabled -> queue.size > 1 || repeatMode == QueueRepeatMode.LOOP_ONE
            else -> currentIndex in 0 until queue.lastIndex
        }
    val hasPrevious: Boolean get() = currentIndex > 0 || (repeatMode == QueueRepeatMode.LOOP_ALL && queue.size > 1)
}

/**
 * Shared Queue manager powering BOTH the Music Mini-Player / Full Audio UI
 * (with `.lrc` lyrics, reorderable queue, Shuffle, Loop One / Loop All)
 * AND the Binge-Watch Video Queue (`Up Next` drawer + Auto-Play Next).
 */
object AudioQueueManager {

    private val _state = MutableStateFlow(AudioPlayerUiState())
    val state: StateFlow<AudioPlayerUiState> = _state.asStateFlow()

    private val _videoQueue = MutableStateFlow<List<VideoItem>>(emptyList())
    val videoQueue: StateFlow<List<VideoItem>> = _videoQueue.asStateFlow()

    fun setVideoPlaylist(items: List<VideoItem>) {
        _videoQueue.value = items
    }

    fun appendToQueue(item: VideoItem) {
        if (item.isAudioOnly) {
            _state.update { s ->
                if (s.queue.any { it.mediaKey == item.mediaKey }) s
                else s.copy(queue = s.queue + item, currentIndex = if (s.currentIndex < 0) 0 else s.currentIndex)
            }
        } else {
            _videoQueue.update { list ->
                if (list.any { it.mediaKey == item.mediaKey }) list else list + item
            }
        }
    }

    fun moveVideoQueueItem(from: Int, to: Int) {
        _videoQueue.update { list ->
            if (from !in list.indices || to !in list.indices || from == to) return@update list
            val m = list.toMutableList()
            val item = m.removeAt(from)
            m.add(to, item)
            m
        }
    }

    fun removeVideoQueueItem(index: Int) {
        _videoQueue.update { list ->
            if (index !in list.indices) list else list.toMutableList().apply { removeAt(index) }
        }
    }

    fun getNextVideoAfter(mediaKey: String): VideoItem? {
        val list = _videoQueue.value
        val idx = list.indexOfFirst { it.mediaKey == mediaKey }
        if (idx < 0 || idx + 1 >= list.size) return null
        return list[idx + 1]
    }

    fun playMusicQueue(context: Context, tracks: List<VideoItem>, startIndex: Int, expand: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[safeIdx]
        val lyrics = LrcParser.loadForAudioFile(track.filePath)
        _state.update { s ->
            s.copy(
                queue = tracks,
                currentIndex = safeIdx,
                isExpanded = expand,
                lyrics = lyrics,
            )
        }
        PlayerSessionHolder.backgroundController.onNewSession(audioOnly = true)
        PlayerSessionHolder.updateMetadata(
            mediaKey = track.mediaKey,
            title = track.cleanTitle.ifBlank { track.title },
            audioOnly = true,
            uri = track.contentUri,
            isVault = false,
            thumbUri = track.contentUri,
        )
        PlayerSessionHolder.setBackgroundMode(true)
        PlayerSessionHolder.updatePlaying(true)
        val engine = AetherEngineHost.engine(context)
        if (!engine.isReady) engine.initialize((context.applicationContext as AetherApplication).latestSettings)
        engine.resetVideoTrackAuto()
        AetherEngineHost.requestAudioFocus(context, isMusic = true)
        engine.loadFile(track.contentUri, track.filePath, 0.0, requireSurface = false)
        AetherEngineHost.publishMediaState(
            context = context,
            mediaKey = track.mediaKey,
            uri = track.contentUri,
            filePathHint = track.filePath,
            title = track.cleanTitle.ifBlank { track.title },
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            positionMs = 0L,
            speed = 1f,
            isPlaying = true,
            isAudioOnly = true,
            isVault = false,
            hasNext = _state.value.hasNext,
            hasPrevious = _state.value.hasPrevious,
        )
    }

    fun expandFullPlayer() { _state.update { it.copy(isExpanded = true) } }
    fun collapseFullPlayer() { _state.update { it.copy(isExpanded = false) } }

    fun cycleRepeatMode() { _state.update { it.copy(repeatMode = it.repeatMode.next()) } }
    fun toggleShuffle() { _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) } }

    fun playAt(context: Context, index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        playMusicQueue(context, current.queue, index, expand = current.isExpanded)
    }

    fun playNext(context: Context) {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val nextIdx = when {
            current.repeatMode == QueueRepeatMode.LOOP_ONE -> current.currentIndex
            current.shuffleEnabled && current.queue.size > 1 -> {
                var pick = Random.nextInt(current.queue.size)
                if (pick == current.currentIndex) pick = (pick + 1) % current.queue.size
                pick
            }
            current.currentIndex + 1 < current.queue.size -> current.currentIndex + 1
            current.repeatMode == QueueRepeatMode.LOOP_ALL -> 0
            else -> return
        }
        playAt(context, nextIdx)
    }

    fun playPrevious(context: Context) {
        val current = _state.value
        if (current.queue.isEmpty()) return
        val prevIdx = when {
            current.currentIndex > 0 -> current.currentIndex - 1
            current.repeatMode == QueueRepeatMode.LOOP_ALL -> current.queue.lastIndex
            else -> return
        }
        playAt(context, prevIdx)
    }

    fun moveUp(index: Int) {
        _state.update { s ->
            if (index <= 0 || index >= s.queue.size) return@update s
            val mutable = s.queue.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index - 1, item)
            val newCurrent = when (s.currentIndex) {
                index -> index - 1
                index - 1 -> index
                else -> s.currentIndex
            }
            s.copy(queue = mutable, currentIndex = newCurrent)
        }
    }

    fun moveDown(index: Int) {
        _state.update { s ->
            if (index < 0 || index >= s.queue.lastIndex) return@update s
            val mutable = s.queue.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(index + 1, item)
            val newCurrent = when (s.currentIndex) {
                index -> index + 1
                index + 1 -> index
                else -> s.currentIndex
            }
            s.copy(queue = mutable, currentIndex = newCurrent)
        }
    }

    fun removeAt(index: Int) {
        _state.update { s ->
            if (index !in s.queue.indices) return@update s
            val mutable = s.queue.toMutableList().apply { removeAt(index) }
            val newIdx = when {
                mutable.isEmpty() -> -1
                index < s.currentIndex -> s.currentIndex - 1
                index == s.currentIndex -> s.currentIndex.coerceAtMost(mutable.lastIndex)
                else -> s.currentIndex
            }
            s.copy(queue = mutable, currentIndex = newIdx, isExpanded = s.isExpanded && mutable.isNotEmpty())
        }
    }

    fun clear() {
        _state.value = AudioPlayerUiState()
    }
}
