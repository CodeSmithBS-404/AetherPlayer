package com.aether.player.player

import android.content.Context
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.LrcParser
import com.aether.player.core.util.LyricLine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AudioPlayerUiState(
    val queue: List<VideoItem> = emptyList(),
    val currentIndex: Int = -1,
    val isExpanded: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
) {
    val currentTrack: VideoItem? get() = queue.getOrNull(currentIndex)
    val hasNext: Boolean get() = currentIndex in 0 until queue.lastIndex
    val hasPrevious: Boolean get() = currentIndex > 0
}

/**
 * Shared Audio Queue manager powering the persistent Music Mini-Player bar,
 * full-screen Audio interface with synced `.lrc` lyrics, and reorderable Up Next queue.
 */
object AudioQueueManager {

    private val _state = MutableStateFlow(AudioPlayerUiState())
    val state: StateFlow<AudioPlayerUiState> = _state.asStateFlow()

    /** Also tracks the active video playlist (folder/series) for Smart Auto-Play Next! */
    @Volatile
    private var videoPlaylist: List<VideoItem> = emptyList()

    fun setVideoPlaylist(items: List<VideoItem>) {
        videoPlaylist = items
    }

    fun getNextVideoAfter(mediaKey: String): VideoItem? {
        val list = videoPlaylist
        val idx = list.indexOfFirst { it.mediaKey == mediaKey }
        if (idx < 0 || idx + 1 >= list.size) return null
        return list[idx + 1]
    }

    fun playMusicQueue(context: Context, tracks: List<VideoItem>, startIndex: Int, expand: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[safeIdx]
        val lyrics = LrcParser.loadForAudioFile(track.filePath)
        _state.value = AudioPlayerUiState(
            queue = tracks,
            currentIndex = safeIdx,
            isExpanded = expand,
            lyrics = lyrics,
        )
        PlayerSessionHolder.backgroundController.onNewSession(audioOnly = true)
        PlayerSessionHolder.updateMetadata(track.mediaKey, track.cleanTitle.ifBlank { track.title }, audioOnly = true)
        PlayerSessionHolder.setBackgroundMode(true)
        PlayerSessionHolder.updatePlaying(true)
        val engine = PlayerSessionHolder.getOrCreateEngine(context)
        if (!engine.isReady) engine.initialize((context.applicationContext as com.aether.player.AetherApplication).latestSettings)
        engine.loadFile(track.contentUri, track.filePath, 0.0)
        AetherPlaybackService.startBackgroundPlay(context)
    }

    fun expandFullPlayer() { _state.update { it.copy(isExpanded = true) } }
    fun collapseFullPlayer() { _state.update { it.copy(isExpanded = false) } }

    fun playAt(context: Context, index: Int) {
        val current = _state.value
        if (index !in current.queue.indices) return
        playMusicQueue(context, current.queue, index, expand = current.isExpanded)
    }

    fun playNext(context: Context) {
        val current = _state.value
        if (current.hasNext) playAt(context, current.currentIndex + 1)
    }

    fun playPrevious(context: Context) {
        val current = _state.value
        if (current.hasPrevious) playAt(context, current.currentIndex - 1)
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
}
