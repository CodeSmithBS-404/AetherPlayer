package com.aether.player.player

import android.app.Application
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.player.AetherApplication
import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.TrackInfo
import dev.jdtech.mpv.MpvPlayerEvent
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PlayerUiState(
    val mediaKey: String = "",
    val title: String = "Loading…",
    val isPaused: Boolean = false,
    val isBuffering: Boolean = false,
    val isHudVisible: Boolean = true,
    val isLandscapeForced: Boolean = false,
    val durationSec: Double = 0.0,
    val hwdecLabel: String = "SW",
    val fps: Double = 0.0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val aspectMode: AspectMode = AspectMode.FIT,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val chapters: List<ChapterInfo> = emptyList(),
    val errorMessage: String? = null,
    val activeSheet: PlayerSheet? = null,
) {
    val selectedAudioId: Int? get() = audioTracks.firstOrNull { it.isSelected }?.id
    val selectedSubId: Int? get() = subtitleTracks.firstOrNull { it.isSelected }?.id

    val decoderBadge: String
        get() {
            val mode = if (hwdecLabel.startsWith("mediacodec")) "HW" else "SW"
            return if (fps >= 1.0) {
                "$mode • ${fps.toInt()}fps"
            } else {
                mode
            }
        }
}

enum class PlayerSheet {
    AUDIO,
    SUBTITLE,
    CHAPTERS,
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as AetherApplication).videoRepository
    val engine = MpvPlayerEngine(application)

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    /**
     * Isolated position flow consumed ONLY inside the seekbar leaf composable
     * so ticking timestamps never trigger recomposition of the player or HUD chrome.
     */
    private val _positionSec = MutableStateFlow(0.0)
    val positionSec: StateFlow<Double> = _positionSec.asStateFlow()

    private var positionObserverJob: Job? = null
    private var autoHideJob: Job? = null
    private var observersStarted = false
    private var loadedKey: String? = null
    private var pendingRestoreAudioId: Int? = null
    private var pendingRestoreSubId: Int? = null
    private var pendingRestoreAudioDelayMs: Long = 0L
    private var pendingRestoreSubDelayMs: Long = 0L
    private var pendingRestoreSpeed: Double = 1.0
    private var pendingRestoreAspect: AspectMode = AspectMode.FIT
    private var applySavedTracksOnLoad = false

    fun loadMedia(mediaKey: String, uri: String, titleOverride: String?) {
        if (loadedKey == mediaKey) return
        loadedKey = mediaKey

        if (!engine.initialize()) {
            _uiState.update { it.copy(errorMessage = "Failed to initialize libmpv engine") }
            return
        }
        startEngineObservers()

        viewModelScope.launch {
            val videoItem = repo.getVideoByKey(mediaKey)
            val savedState = repo.getPlaybackState(mediaKey)
            val startSec = (savedState?.positionMs ?: 0L) / 1000.0
            val savedAspect = AspectMode.entries.firstOrNull { it.name == savedState?.aspectMode }
                ?: AspectMode.FIT

            pendingRestoreAudioId = savedState?.audioTrackId
            pendingRestoreSubId = savedState?.subTrackId
            pendingRestoreAudioDelayMs = savedState?.audioDelayMs ?: 0L
            pendingRestoreSubDelayMs = savedState?.subDelayMs ?: 0L
            pendingRestoreSpeed = savedState?.speed ?: 1.0
            pendingRestoreAspect = savedAspect
            applySavedTracksOnLoad = savedState != null

            _positionSec.value = startSec
            _uiState.update {
                it.copy(
                    mediaKey = mediaKey,
                    title = titleOverride?.takeIf { t -> t.isNotBlank() }
                        ?: videoItem?.title
                        ?: uri.substringAfterLast('/').substringBefore('?'),
                    durationSec = (videoItem?.durationMs ?: 0L) / 1000.0,
                    aspectMode = savedAspect,
                    errorMessage = null,
                )
            }

            engine.loadFile(
                sourceUriOrPath = videoItem?.contentUri ?: uri,
                filePathHint = videoItem?.filePath,
                startSec = startSec,
            )
            scheduleAutoHide()
        }
    }

    private fun startEngineObservers() {
        if (observersStarted) return
        observersStarted = true

        viewModelScope.launch {
            engine.pausedFlow().filterNotNull().distinctUntilChanged().collect { paused ->
                _uiState.update { it.copy(isPaused = paused) }
                if (paused) {
                    autoHideJob?.cancel()
                    persistPlaybackState()
                } else if (_uiState.value.isHudVisible && _uiState.value.activeSheet == null) {
                    scheduleAutoHide()
                }
            }
        }

        viewModelScope.launch {
            engine.durationFlow().filterNotNull().distinctUntilChanged().collect { dur ->
                if (dur > 0.0) _uiState.update { it.copy(durationSec = dur) }
            }
        }

        viewModelScope.launch {
            engine.hwdecCurrentFlow().filterNotNull().distinctUntilChanged().collect { hw ->
                _uiState.update { it.copy(hwdecLabel = hw.ifBlank { "SW" }) }
            }
        }

        viewModelScope.launch {
            engine.videoFpsFlow().filterNotNull().distinctUntilChanged().collect { fps ->
                if (fps > 0.0) _uiState.update { it.copy(fps = fps) }
            }
        }

        viewModelScope.launch {
            engine.videoCodecFlow().filterNotNull().distinctUntilChanged().collect { codec ->
                _uiState.update { it.copy(videoCodec = codec) }
            }
        }

        viewModelScope.launch {
            engine.audioCodecFlow().filterNotNull().distinctUntilChanged().collect { codec ->
                _uiState.update { it.copy(audioCodec = codec) }
            }
        }

        viewModelScope.launch {
            engine.bufferingFlow().filterNotNull().distinctUntilChanged().collect { buffering ->
                _uiState.update { it.copy(isBuffering = buffering) }
            }
        }

        viewModelScope.launch {
            engine.mediaTitleFlow().filterNotNull().distinctUntilChanged().collect { title ->
                if (title.isNotBlank() && _uiState.value.title == "Loading…") {
                    _uiState.update { it.copy(title = title) }
                }
            }
        }

        viewModelScope.launch {
            engine.trackListFlow().collect { node ->
                val tracks = MpvPlayerEngine.parseTrackList(node)
                _uiState.update {
                    it.copy(
                        audioTracks = tracks.filter { t -> t.type == "audio" },
                        subtitleTracks = tracks.filter { t -> t.type == "sub" },
                    )
                }
            }
        }

        viewModelScope.launch {
            engine.chapterListFlow().collect { node ->
                val chapters = MpvPlayerEngine.parseChapterList(node)
                _uiState.update { it.copy(chapters = chapters) }
            }
        }

        viewModelScope.launch {
            engine.eventFlow().collect { event ->
                when (event) {
                    is MpvPlayerEvent.FileLoaded -> {
                        if (applySavedTracksOnLoad) {
                            applySavedTracksOnLoad = false
                            engine.applyAspectMode(pendingRestoreAspect)
                            pendingRestoreAudioId?.let { engine.setAudioTrack(it) }
                            pendingRestoreSubId?.let { engine.setSubTrack(it) }
                            if (pendingRestoreAudioDelayMs != 0L) {
                                engine.setAudioDelayMs(pendingRestoreAudioDelayMs)
                            }
                            if (pendingRestoreSubDelayMs != 0L) {
                                engine.setSubDelayMs(pendingRestoreSubDelayMs)
                            }
                            if (pendingRestoreSpeed != 1.0) {
                                engine.setSpeed(pendingRestoreSpeed)
                            }
                        }
                    }

                    is MpvPlayerEvent.EndFile -> {
                        if (event.reason == dev.jdtech.mpv.MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_ERROR) {
                            _uiState.update {
                                it.copy(errorMessage = "Playback error (code ${event.error})")
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }

        // Start position flow only because HUD starts visible
        setPositionObservationActive(true)
    }

    /**
     * Zero idle recomposition rule: completely stop observing `time-pos` from mpv
     * whenever the HUD is hidden so nothing wakes up or recomposes during cinema playback.
     */
    private fun setPositionObservationActive(active: Boolean) {
        if (active) {
            if (positionObserverJob?.isActive == true) return
            positionObserverJob = viewModelScope.launch {
                engine.positionFlow().filterNotNull().collect { pos ->
                    _positionSec.value = pos
                }
            }
        } else {
            positionObserverJob?.cancel()
            positionObserverJob = null
        }
    }

    fun onSurfaceAvailable(surface: Surface, width: Int, height: Int) {
        engine.attachSurface(surface, width, height)
    }

    fun onSurfaceSizeChanged(width: Int, height: Int) {
        engine.updateSurfaceSize(width, height)
    }

    fun onSurfaceDestroyed() {
        persistPlaybackState()
        engine.detachSurface()
    }

    fun toggleHud() {
        val next = !_uiState.value.isHudVisible
        _uiState.update { it.copy(isHudVisible = next, activeSheet = if (!next) null else it.activeSheet) }
        setPositionObservationActive(next)
        if (next) {
            _positionSec.value = engine.getPositionSeconds()
            if (!_uiState.value.isPaused) scheduleAutoHide()
        } else {
            autoHideJob?.cancel()
        }
    }

    private fun scheduleAutoHide() {
        autoHideJob?.cancel()
        autoHideJob = viewModelScope.launch {
            delay(4000L)
            if (!_uiState.value.isPaused && _uiState.value.activeSheet == null) {
                _uiState.update { it.copy(isHudVisible = false) }
                setPositionObservationActive(false)
            }
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch {
            engine.togglePlayPause()
            scheduleAutoHide()
        }
    }

    fun seekTo(seconds: Double) {
        _positionSec.value = seconds
        viewModelScope.launch {
            engine.seekAbsolute(seconds)
            scheduleAutoHide()
        }
    }

    fun seekBy(deltaSeconds: Double) {
        viewModelScope.launch {
            engine.seekRelative(deltaSeconds)
            _positionSec.value = (engine.getPositionSeconds() + deltaSeconds).coerceAtLeast(0.0)
            scheduleAutoHide()
        }
    }

    fun selectAudioTrack(trackId: Int?) {
        viewModelScope.launch {
            engine.setAudioTrack(trackId)
            closeSheet()
        }
    }

    fun selectSubTrack(trackId: Int?) {
        viewModelScope.launch {
            engine.setSubTrack(trackId)
            closeSheet()
        }
    }

    fun cycleAspectMode() {
        val next = _uiState.value.aspectMode.next()
        _uiState.update { it.copy(aspectMode = next) }
        viewModelScope.launch {
            engine.applyAspectMode(next)
            scheduleAutoHide()
        }
    }

    fun toggleOrientation() {
        _uiState.update { it.copy(isLandscapeForced = !it.isLandscapeForced) }
        scheduleAutoHide()
    }

    fun openSheet(sheet: PlayerSheet) {
        autoHideJob?.cancel()
        _uiState.update { it.copy(activeSheet = sheet, isHudVisible = true) }
    }

    fun closeSheet() {
        _uiState.update { it.copy(activeSheet = null) }
        if (!_uiState.value.isPaused) scheduleAutoHide()
    }

    fun onHostPause() {
        viewModelScope.launch {
            engine.setPaused(true)
        }
        persistPlaybackState()
    }

    private val appScope = (application as AetherApplication).appScope

    fun persistPlaybackState() {
        val key = _uiState.value.mediaKey
        if (key.isBlank() || !engine.isReady) return
        val posMs = (engine.getPositionSeconds() * 1000.0).toLong()
        val durMs = (engine.getDurationSeconds() * 1000.0).toLong()
        val aid = engine.getSelectedAudioTrackId()
        val sid = engine.getSelectedSubTrackId()
        val audioDelayMs = engine.getAudioDelayMs()
        val subDelayMs = engine.getSubDelayMs()
        val aspect = _uiState.value.aspectMode
        val speed = engine.getSpeed()

        appScope.launch {
            repo.savePlaybackState(
                mediaKey = key,
                positionMs = posMs,
                durationMs = durMs,
                audioTrackId = aid,
                subTrackId = sid,
                audioDelayMs = audioDelayMs,
                subDelayMs = subDelayMs,
                aspectMode = aspect,
                speed = speed,
            )
        }
    }

    override fun onCleared() {
        persistPlaybackState()
        autoHideJob?.cancel()
        positionObserverJob?.cancel()
        engine.close()
        super.onCleared()
    }
}
