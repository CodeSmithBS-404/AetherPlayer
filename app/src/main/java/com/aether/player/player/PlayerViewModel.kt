package com.aether.player.player

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.player.AetherApplication
import com.aether.player.core.model.AbLoopState
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.BluetoothAudioProfile
import com.aether.player.core.model.BookmarkItem
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.CustomEqPreset
import com.aether.player.core.model.DefaultOrientation
import com.aether.player.core.model.DiscoveredSubtitle
import com.aether.player.core.model.OnlineSubtitleResult
import com.aether.player.core.model.OrientationDecision
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.TrackInfo
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.core.util.SeriesParser
import com.aether.player.core.util.SubtitleDiscovery
import com.aether.player.core.util.TitleCleaner
import com.aether.player.data.local.BookmarkEntity
import com.aether.player.data.subtitles.OnlineSubtitleService
import dev.jdtech.mpv.MPVLib
import dev.jdtech.mpv.MpvPlayerEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class PlayerSheet {
    AUDIO,
    SUBTITLE,
    CHAPTERS,
    VIDEO,
    SPEED,
    QUEUE,
    TOOLS,
    SLEEP_TIMER,
    INFO,
}

data class PlayerUiState(
    val mediaKey: String = "",
    val title: String = "Loading…",
    val rawFilename: String = "",
    val filePath: String = "",
    val formattedFileSize: String = "",
    val isAudioOnly: Boolean = false,
    val isManualBgPlayArmed: Boolean = false,
    val autoBgForSession: Boolean = false,
    val isPaused: Boolean = false,
    val isBuffering: Boolean = false,
    val isHudVisible: Boolean = true,
    val requestedOrientationDecision: OrientationDecision? = null,
    val isOrientationManuallyLocked: Boolean = false,
    val durationSec: Double = 0.0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hwdecLabel: String = "SW",
    val fps: Double = 0.0,
    val aspectMode: AspectMode = AspectMode.FIT,
    val screenLockMode: ScreenLockMode = ScreenLockMode.NONE,
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val discoveredSubtitles: List<DiscoveredSubtitle> = emptyList(),
    val secondarySubTrackId: Int? = null,
    val onlineSubQuery: String = "",
    val onlineSubSeason: String = "",
    val onlineSubEpisode: String = "",
    val onlineSubHash: String = "",
    val onlineSubResults: List<OnlineSubtitleResult> = emptyList(),
    val onlineSubSearching: Boolean = false,
    val onlineSubError: String? = null,
    val onlineSubDownloadingId: String? = null,
    val chapters: List<ChapterInfo> = emptyList(),
    val currentChapterIndex: Int = -1,
    val bookmarks: List<BookmarkItem> = emptyList(),
    val audioDelayMs: Long = 0L,
    val subDelayMs: Long = 0L,
    val speed: Double = 1.0,
    val isHoldSpeedActive: Boolean = false,
    val zoomScale: Float = 1.0f,
    val boostVolumePercent: Int = 100,
    val audioEq: AudioEqState = AudioEqState(),
    val videoEq: VideoEqState = VideoEqState(),
    val upscalePreset: UpscalePreset = UpscalePreset.OFF,
    val effectiveUpscalePreset: UpscalePreset = UpscalePreset.OFF,
    val isCompareBypassActive: Boolean = false,
    val debandEnabled: Boolean = false,
    val abLoop: AbLoopState = AbLoopState(),
    val sleepTimerMinutesLeft: Int? = null,
    val sleepAtEndOfVideo: Boolean = false,
    val activeAudioRoute: ActiveAudioRoute = ActiveAudioRoute("speaker", "Device Speaker", false),
    val skipChapterPrompt: ChapterInfo? = null,
    val upNextVideo: VideoItem? = null,
    val upNextCountdownSec: Int = 0,
    val videoInfo: VideoInfoSnapshot = VideoInfoSnapshot(),
    val toastMessage: String? = null,
    val errorMessage: String? = null,
    val activeSheet: PlayerSheet? = null,
    val settings: AppSettings = AppSettings(),
) {
    val decoderBadge: String
        get() {
            if (isAudioOnly) return "AUDIO"
            val mode = if (hwdecLabel.startsWith("mediacodec")) "HW" else "SW"
            val up = when (effectiveUpscalePreset) {
                UpscalePreset.OFF -> ""
                UpscalePreset.AI_AUTO -> "AI"
                UpscalePreset.AI_BALANCED_HD -> "FSR"
                UpscalePreset.AI_CINEMA -> "CNN"
                UpscalePreset.AI_ANIME -> "A4K"
            }
            val fpsPart = if (fps >= 1.0) "${fps.toInt()}fps" else ""
            return listOf(mode, up, fpsPart).filter { it.isNotEmpty() }.joinToString(" • ")
        }

    val currentChapterTitle: String?
        get() = chapters.firstOrNull { it.index == currentChapterIndex }?.title

    val speedLabel: String
        get() = if (speed == 1.0) "1.0x" else String.format(Locale.US, "%.2gx", speed)
}

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AetherApplication
    private val repo = app.videoRepository
    private val bookmarkDao = app.database.bookmarkDao()
    private val prefs = app.userPreferences
    private val appScope = app.appScope

    val engine: MpvPlayerEngine = AetherPlaybackEngine.getOrCreateEngine(application)
    private val btMonitor = BluetoothAudioMonitor(application)
    private val orientationEngine = AdaptiveOrientationEngine()
    private val aiGovernor = AiUpscaleGovernor()
    private val bgController get() = AetherPlaybackEngine.backgroundController

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _positionSec = MutableStateFlow(0.0)
    val positionSec: StateFlow<Double> = _positionSec.asStateFlow()

    private var positionObserverJob: Job? = null
    private var autoHideJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var skipPromptDismissJob: Job? = null
    private var upNextJob: Job? = null
    private var toastJob: Job? = null
    private var cropProbeJob: Job? = null
    private var watchdogJob: Job? = null
    private var governorJob: Job? = null
    private var bookmarksJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var observersStarted = false
    private var loadedKey: String? = null
    private var loadedFolderName: String = ""
    private var activeSurface: Surface? = null
    private var speedBeforeHold: Double = 1.0
    private var dismissedSkipChapterIndex: Int = -1
    private var firstFrameOriented = false
    private var isHandingOffToBg = false

    private var pendingRestoreAudioId: Int? = null
    private var pendingRestoreSubId: Int? = null
    private var pendingRestoreSecondarySubId: Int? = null
    private var pendingRestoreExternalSubPath: String? = null
    private var pendingRestoreAudioDelayMs: Long = 0L
    private var pendingRestoreSubDelayMs: Long = 0L
    private var pendingRestoreSpeed: Double = 1.0
    private var pendingRestoreAspect: AspectMode = AspectMode.FIT
    private var applySavedTracksOnLoad = false

    init {
        btMonitor.start()
        periodicSaveJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                if (!_uiState.value.isPaused && _uiState.value.mediaKey.isNotBlank() && engine.isReady) {
                    persistPlaybackState()
                }
            }
        }
        viewModelScope.launch {
            prefs.settings.collect { settings ->
                _uiState.update {
                    it.copy(
                        settings = settings,
                        upscalePreset = settings.upscalePreset,
                        debandEnabled = settings.debandEnabled,
                    )
                }
            }
        }
        viewModelScope.launch {
            btMonitor.activeRoute.collect { route ->
                _uiState.update { it.copy(activeAudioRoute = route) }
                val savedProfile = _uiState.value.settings.bluetoothProfiles
                    .firstOrNull { it.deviceKey == route.deviceKey }
                if (savedProfile != null) {
                    setAudioDelayMs(savedProfile.delayMs, showFeedback = false)
                    showToast("${route.deviceName}: ${formatDelay(savedProfile.delayMs)}")
                }
            }
        }
    }

    fun loadMedia(mediaKey: String, uri: String, titleOverride: String?, isVault: Boolean = false) {
        isHandingOffToBg = false
        val currentSettings = app.latestSettings
        if (!engine.isReady && !engine.initialize(currentSettings)) {
            _uiState.update { it.copy(errorMessage = "Failed to initialize libmpv engine") }
            return
        }
        startEngineObservers()

        // Seamless return from MX-style background video audio!
        if (AetherPlaybackEngine.activeMediaKey.value == mediaKey && engine.isInZeroVideoMode) {
            loadedKey = mediaKey
            bgController.onReturnToForeground()
            AetherPlaybackEngine.setBackgroundMode(false)
            observeBookmarks(mediaKey)
            _uiState.update {
                it.copy(
                    mediaKey = mediaKey,
                    title = titleOverride?.takeIf { t -> t.isNotBlank() } ?: AetherPlaybackEngine.activeTitle.value,
                    isAudioOnly = bgController.isAudioOnly,
                    isManualBgPlayArmed = bgController.isManualBgPlayArmed,
                    autoBgForSession = bgController.autoBgForSession,
                    isPaused = engine.getPaused(),
                )
            }
            return
        }
        if (loadedKey == mediaKey) return

        loadedKey = mediaKey
        dismissedSkipChapterIndex = -1
        firstFrameOriented = false
        aiGovernor.reset()
        upNextJob?.cancel()
        cropProbeJob?.cancel()
        watchdogJob?.cancel()
        governorJob?.cancel()
        orientationEngine.onNewVideoSession()
        observeBookmarks(mediaKey)

        viewModelScope.launch {
            val latestSettings = runCatching { prefs.settings.first() }.getOrDefault(currentSettings)
            val videoItem = repo.getVideoByKey(mediaKey)
            val savedState = repo.getPlaybackState(mediaKey)
            val startSec = (savedState?.positionMs ?: 0L) / 1000.0
            val savedAspect = AspectMode.entries.firstOrNull { it.name == savedState?.aspectMode } ?: AspectMode.FIT

            val audioOnly = videoItem?.isAudioOnly
                ?: SeriesParser.isAudioOnlyPathOrUri(uri, videoItem?.mimeType)
            bgController.onNewSession(audioOnly = audioOnly)
            loadedFolderName = videoItem?.folderName ?: videoItem?.folderPath.orEmpty()

            val rawName = videoItem?.displayName ?: uri.substringAfterLast('/').substringBefore('?')
            val displayTitle = when {
                !titleOverride.isNullOrBlank() -> if (audioOnly) titleOverride else TitleCleaner.cleanTitle(titleOverride)
                videoItem != null -> videoItem.cleanTitle.ifBlank { videoItem.title }
                else -> if (audioOnly) rawName.substringBeforeLast('.') else TitleCleaner.cleanTitle(rawName)
            }

            // Smart Local Auto-Subtitle Discovery + Online Sub metadata prep on Dispatchers.IO
            val (discoveredSubs, parsedEp, osHash) = if (!audioOnly && !isVault && !videoItem?.filePath.isNullOrBlank()) {
                withContext(Dispatchers.IO) {
                    val subs = SubtitleDiscovery.discoverForVideo(videoItem!!.filePath)
                    val ep = SeriesParser.parseEpisodeInfo(videoItem)
                    val hash = OnlineSubtitleService.computeOpenSubtitlesHash(videoItem.filePath).orEmpty()
                    Triple(subs, ep, hash)
                }
            } else Triple(emptyList(), null, "")

            pendingRestoreAudioId = savedState?.audioTrackId
            pendingRestoreSubId = savedState?.subTrackId
            pendingRestoreSecondarySubId = savedState?.secondarySubTrackId
            pendingRestoreExternalSubPath = savedState?.externalSubPath?.takeIf { it.isNotBlank() && File(it).isFile }
            pendingRestoreAudioDelayMs = savedState?.audioDelayMs ?: 0L
            pendingRestoreSubDelayMs = savedState?.subDelayMs ?: 0L
            pendingRestoreSpeed = savedState?.speed ?: 1.0
            pendingRestoreAspect = savedAspect
            applySavedTracksOnLoad = savedState != null

            AetherPlaybackEngine.updateMetadata(
                mediaKey = mediaKey,
                title = displayTitle,
                audioOnly = audioOnly,
                uri = videoItem?.contentUri ?: uri,
                isVault = isVault,
                thumbUri = if (isVault) "" else (videoItem?.contentUri ?: uri),
            )
            AetherPlaybackEngine.setBackgroundMode(false)

            val initialEff = aiGovernor.resolveEffectivePreset(
                latestSettings.upscalePreset,
                videoItem?.width ?: 0,
                videoItem?.height ?: 0,
            )

            _positionSec.value = startSec
            _uiState.update {
                it.copy(
                    mediaKey = mediaKey,
                    title = displayTitle,
                    rawFilename = rawName,
                    filePath = videoItem?.filePath.orEmpty(),
                    formattedFileSize = videoItem?.formattedSize.orEmpty(),
                    isAudioOnly = audioOnly,
                    isManualBgPlayArmed = false,
                    autoBgForSession = false,
                    durationSec = (videoItem?.durationMs ?: 0L) / 1000.0,
                    aspectMode = savedAspect,
                    discoveredSubtitles = discoveredSubs,
                    onlineSubQuery = parsedEp?.seriesName ?: displayTitle,
                    onlineSubSeason = parsedEp?.season?.toString().orEmpty(),
                    onlineSubEpisode = parsedEp?.episode?.toString().orEmpty(),
                    onlineSubHash = osHash,
                    onlineSubResults = emptyList(),
                    onlineSubError = null,
                    audioDelayMs = pendingRestoreAudioDelayMs,
                    subDelayMs = pendingRestoreSubDelayMs,
                    speed = pendingRestoreSpeed,
                    audioEq = it.audioEq.copy(dspPreset = latestSettings.audioDspPreset),
                    upscalePreset = latestSettings.upscalePreset,
                    effectiveUpscalePreset = initialEff,
                    abLoop = AbLoopState(),
                    zoomScale = 1.0f,
                    videoEq = VideoEqState(),
                    upNextVideo = null,
                    upNextCountdownSec = 0,
                    settings = latestSettings,
                    errorMessage = null,
                )
            }

            engine.resetVideoTrackAuto()
            engine.ensureAudioFocus(audioOnly)
            engine.setSubMarginY(150)
            engine.loadFile(
                sourceUriOrPath = videoItem?.contentUri ?: uri,
                filePathHint = videoItem?.filePath,
                startSec = startSec,
                requireSurface = !audioOnly,
            )
            if (!audioOnly) {
                startRenderWatchdog()
                startAiGovernorLoop()
            }
            scheduleAutoHide()
        }
    }

    /**
     * 600 ms Render Watchdog: if a GPU driver stalls on `gpu-next`/zero-copy `mediacodec`,
     * falls back cleanly to `vo=gpu` + `hwdec=mediacodec-copy` and persists the proven profile.
     */
    private fun startRenderWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = viewModelScope.launch {
            delay(650L)
            if (!engine.isReady || _uiState.value.isAudioOnly || engine.isInZeroVideoMode) return@launch
            if (_uiState.value.settings.renderProfile == "gpu_copy_fallback") return@launch
            val voOk = engine.getVoConfigured()
            val pos = engine.getPositionSeconds()
            if (!voOk && pos <= 0.01 && !_uiState.value.isPaused) {
                engine.fallbackToSafeGpuCopy()
                prefs.setRenderProfile("gpu_copy_fallback")
                showToast("Switched to fast compatibility renderer")
            }
        }
    }

    /**
     * Rolling 3-second AI Upscale Governor protecting smooth 60fps against GPU/thermal drops.
     */
    private fun startAiGovernorLoop() {
        governorJob?.cancel()
        governorJob = viewModelScope.launch {
            while (isActive) {
                delay(1000L)
                val s = _uiState.value
                if (!engine.isReady || s.isAudioOnly || s.isPaused || engine.isInZeroVideoMode) continue
                if (s.settings.upscalePreset != UpscalePreset.AI_AUTO) continue
                val totalDrops = engine.getFrameDropCount() + engine.getDecoderFrameDropCount()
                val steppedDown = aiGovernor.recordFrameDrops(
                    nowMs = System.currentTimeMillis(),
                    totalDrops = totalDrops,
                    requested = s.settings.upscalePreset,
                    sourceWidth = s.videoWidth,
                    sourceHeight = s.videoHeight,
                )
                if (steppedDown != null) {
                    engine.applyUpscalePreset(steppedDown)
                    _uiState.update { it.copy(effectiveUpscalePreset = steppedDown) }
                    showToast("AI Upscale adjusted for smooth 60fps")
                }
            }
        }
    }

    private fun observeBookmarks(mediaKey: String) {
        bookmarksJob?.cancel()
        bookmarksJob = viewModelScope.launch {
            bookmarkDao.observeForMedia(mediaKey).collect { entities ->
                _uiState.update { s ->
                    s.copy(
                        bookmarks = entities.map { e ->
                            BookmarkItem(e.id, e.mediaKey, e.timestampMs, e.label, e.createdAtMs)
                        },
                    )
                }
            }
        }
    }

    fun addBookmarkAtCurrentPosition(customLabel: String? = null) {
        val key = _uiState.value.mediaKey
        if (key.isBlank() || !engine.isReady) return
        val tsMs = (engine.getPositionSeconds() * 1000.0).toLong().coerceAtLeast(0L)
        val label = customLabel?.takeIf { it.isNotBlank() } ?: "Moment at ${Formatters.formatDurationMs(tsMs)}"
        viewModelScope.launch {
            bookmarkDao.insert(BookmarkEntity(mediaKey = key, timestampMs = tsMs, label = label, createdAtMs = System.currentTimeMillis()))
            showToast("Bookmark saved: ${Formatters.formatDurationMs(tsMs)}")
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { bookmarkDao.deleteById(id) }
    }

    private fun startEngineObservers() {
        if (observersStarted) return
        observersStarted = true

        viewModelScope.launch {
            engine.pausedFlow().filterNotNull().distinctUntilChanged().collect { paused ->
                _uiState.update { it.copy(isPaused = paused) }
                AetherPlaybackEngine.updatePlaying(!paused)
                if (paused) {
                    autoHideJob?.cancel()
                    persistPlaybackState()
                } else if (_uiState.value.isHudVisible && _uiState.value.activeSheet == null && !_uiState.value.isAudioOnly) {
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
                if (fps > 0.0) {
                    _uiState.update { it.copy(fps = fps) }
                    activeSurface?.let { surf ->
                        engine.applyDisplayFrameRate(surf, fps, _uiState.value.settings.autoMatchFrameRate)
                    }
                }
            }
        }

        viewModelScope.launch {
            engine.videoWidthFlow().filterNotNull().distinctUntilChanged().collect { w ->
                _uiState.update { it.copy(videoWidth = w.toInt()) }
                tryInstantFirstFrameOrientation()
            }
        }

        viewModelScope.launch {
            engine.videoHeightFlow().filterNotNull().distinctUntilChanged().collect { h ->
                _uiState.update { it.copy(videoHeight = h.toInt()) }
                tryInstantFirstFrameOrientation()
            }
        }

        viewModelScope.launch {
            engine.bufferingFlow().filterNotNull().distinctUntilChanged().collect { buffering ->
                _uiState.update { it.copy(isBuffering = buffering) }
            }
        }

        viewModelScope.launch {
            engine.trackListFlow().collect { node ->
                val tracks = MpvPlayerEngine.parseTrackList(node)
                val hasVideo = tracks.any { it.type == "video" }
                if (tracks.isNotEmpty() && !hasVideo) {
                    bgController.onTrackClassification(hasVideoTrack = false)
                    AetherPlaybackEngine.updateAudioOnly(true)
                    _uiState.update { it.copy(isAudioOnly = true) }
                }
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
                _uiState.update { it.copy(chapters = MpvPlayerEngine.parseChapterList(node)) }
            }
        }

        viewModelScope.launch {
            engine.currentChapterFlow().collect { idx ->
                val ch = idx?.toInt() ?: -1
                if (ch >= 0) _uiState.update { it.copy(currentChapterIndex = ch) }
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
                            pendingRestoreSecondarySubId?.let {
                                engine.setSecondarySubTrack(it)
                                _uiState.update { s -> s.copy(secondarySubTrackId = it) }
                            }
                            pendingRestoreExternalSubPath?.let { path ->
                                pendingRestoreExternalSubPath = null
                                engine.addExternalSubtitle(path)
                            }
                            if (pendingRestoreAudioDelayMs != 0L) engine.setAudioDelayMs(pendingRestoreAudioDelayMs)
                            if (pendingRestoreSubDelayMs != 0L) engine.setSubDelayMs(pendingRestoreSubDelayMs)
                            if (pendingRestoreSpeed != 1.0) engine.setSpeed(pendingRestoreSpeed)
                        }
                        val route = btMonitor.refreshNow()
                        _uiState.value.settings.bluetoothProfiles
                            .firstOrNull { it.deviceKey == route.deviceKey }
                            ?.let { profile ->
                                engine.setAudioDelayMs(profile.delayMs)
                                _uiState.update { s -> s.copy(audioDelayMs = profile.delayMs) }
                            }
                        val s = _uiState.value.settings
                        engine.applySubtitleStyle(s.subFontSize, s.subBorderSize, s.subPos, s.subCharset, s.subFontColorHex, s.subBackgroundEnabled)
                        if (!_uiState.value.isAudioOnly) {
                            tryInstantFirstFrameOrientation()
                            val eff = aiGovernor.resolveEffectivePreset(s.upscalePreset, _uiState.value.videoWidth, _uiState.value.videoHeight)
                            if (s.upscalePreset == UpscalePreset.AI_AUTO) {
                                engine.applyUpscalePreset(eff)
                                _uiState.update { st -> st.copy(effectiveUpscalePreset = eff) }
                            }
                            runStage2BlackBarRefinement()
                        }
                    }

                    is MpvPlayerEvent.EndFile -> {
                        if (event.reason == MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_ERROR) {
                            _uiState.update { it.copy(errorMessage = "Playback error (code ${event.error})") }
                        } else if (event.reason == MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_EOF) {
                            if (_uiState.value.sleepAtEndOfVideo) {
                                engine.setPaused(true)
                                _uiState.update { it.copy(sleepAtEndOfVideo = false) }
                                showToast("Sleep timer: paused at end of media")
                            } else if (!_uiState.value.isAudioOnly && _uiState.value.settings.autoPlayNext) {
                                startUpNextCountdown()
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }

        setPositionObservationActive(true)
    }

    private fun tryInstantFirstFrameOrientation() {
        if (firstFrameOriented || orientationEngine.isLockedByUserForSession || _uiState.value.isAudioOnly) return
        if (_uiState.value.settings.defaultOrientation != DefaultOrientation.AUTO_BY_RATIO) return
        val params = engine.getVideoParamsSnapshot() ?: return
        firstFrameOriented = true
        val stage1 = orientationEngine.evaluateStage1(params, _uiState.value.durationSec, loadedFolderName, _uiState.value.settings.adaptiveWeights)
        _uiState.update { it.copy(requestedOrientationDecision = stage1.decision) }
    }

    private fun runStage2BlackBarRefinement() {
        if (_uiState.value.settings.defaultOrientation != DefaultOrientation.AUTO_BY_RATIO) return
        val params = engine.getVideoParamsSnapshot() ?: return
        cropProbeJob?.cancel()
        cropProbeJob = viewModelScope.launch(Dispatchers.Default) {
            engine.enableCropDetectProbe()
            try {
                repeat(6) {
                    delay(320L)
                    if (orientationEngine.isLockedByUserForSession || _uiState.value.isAudioOnly) return@launch
                    val crop = engine.readCropDetectSize()
                    if (crop != null) orientationEngine.pushActiveFrameSample(crop.first, crop.second, params.width, params.height)
                }
                if (!orientationEngine.isLockedByUserForSession && !_uiState.value.isAudioOnly) {
                    val stage2 = orientationEngine.evaluateStage2(_uiState.value.mediaKey, params, _uiState.value.durationSec, loadedFolderName, _uiState.value.settings.adaptiveWeights)
                    if (stage2.decision != _uiState.value.requestedOrientationDecision) {
                        _uiState.update { it.copy(requestedOrientationDecision = stage2.decision) }
                    }
                }
            } finally {
                engine.disableCropDetectProbe()
            }
        }
    }

    private fun startUpNextCountdown() {
        val next = AudioQueueManager.getNextVideoAfter(_uiState.value.mediaKey) ?: return
        upNextJob?.cancel()
        upNextJob = viewModelScope.launch {
            for (sec in 5 downTo 1) {
                _uiState.update { it.copy(upNextVideo = next, upNextCountdownSec = sec) }
                delay(1000L)
            }
            playUpNextNow()
        }
    }

    fun dismissUpNext() { upNextJob?.cancel(); _uiState.update { it.copy(upNextVideo = null, upNextCountdownSec = 0) } }

    fun playUpNextNow() {
        val next = _uiState.value.upNextVideo ?: return
        upNextJob?.cancel()
        _uiState.update { it.copy(upNextVideo = null, upNextCountdownSec = 0) }
        playVideoFromQueue(next)
    }

    fun playVideoFromQueue(video: VideoItem) {
        persistPlaybackState()
        loadedKey = null
        loadMedia(video.mediaKey, video.contentUri, video.cleanTitle.ifBlank { video.title })
    }

    private fun setPositionObservationActive(active: Boolean) {
        if (active) {
            if (positionObserverJob?.isActive == true) return
            positionObserverJob = viewModelScope.launch {
                engine.positionFlow().filterNotNull().collect { pos ->
                    if (android.os.SystemClock.elapsedRealtime() >= seekLockUntilMs) {
                        _positionSec.value = pos
                    }
                    if (!_uiState.value.isAudioOnly) checkIntroSkipPrompt(pos)
                }
            }
        } else {
            positionObserverJob?.cancel()
            positionObserverJob = null
        }
    }

    private fun checkIntroSkipPrompt(posSec: Double) {
        if (!_uiState.value.settings.autoSkipIntroHint) return
        val chapters = _uiState.value.chapters
        if (chapters.isEmpty()) return
        val currentIdx = chapters.indexOfLast { it.startSeconds <= posSec }
        if (currentIdx < 0 || currentIdx == dismissedSkipChapterIndex) return
        val current = chapters[currentIdx]
        if (current.isSkipTarget && currentIdx + 1 < chapters.size) {
            val next = chapters[currentIdx + 1]
            if (posSec < next.startSeconds - 2.0 && _uiState.value.skipChapterPrompt?.index != current.index) {
                _uiState.update { it.copy(skipChapterPrompt = current) }
                skipPromptDismissJob?.cancel()
                skipPromptDismissJob = viewModelScope.launch {
                    delay(5000L)
                    if (_uiState.value.skipChapterPrompt?.index == current.index) {
                        _uiState.update { it.copy(skipChapterPrompt = null) }
                    }
                }
            }
        }
    }

    fun skipActiveChapterPrompt() {
        val current = _uiState.value.skipChapterPrompt ?: return
        val next = _uiState.value.chapters.firstOrNull { it.index > current.index }
        dismissedSkipChapterIndex = current.index
        _uiState.update { it.copy(skipChapterPrompt = null) }
        if (next != null) { seekTo(next.startSeconds); showToast("Skipped ${current.title}") }
    }

    fun onSurfaceAvailable(surface: Surface, width: Int, height: Int) {
        activeSurface = surface
        if (!isHandingOffToBg) {
            bgController.onReturnToForeground()
            AetherPlaybackEngine.setBackgroundMode(false)
            _uiState.update {
                it.copy(
                    isManualBgPlayArmed = bgController.isManualBgPlayArmed,
                    autoBgForSession = bgController.autoBgForSession,
                )
            }
        }
        engine.attachSurface(surface, width, height)
        if (_uiState.value.fps > 0.0) {
            engine.applyDisplayFrameRate(surface, _uiState.value.fps, _uiState.value.settings.autoMatchFrameRate)
        }
    }

    fun onSurfaceSizeChanged(width: Int, height: Int) { engine.updateSurfaceSize(width, height) }

    fun onSurfaceDestroyed() {
        activeSurface = null
        persistPlaybackState()
        if (!bgController.isBackgroundServiceActive && !bgController.isManualBgPlayArmed) {
            engine.detachSurface()
        }
    }

    fun onHostResume() {
        isHandingOffToBg = false
        if (bgController.isManualBgPlayArmed || AetherPlaybackEngine.isBackgroundMode.value) {
            bgController.onReturnToForeground()
            AetherPlaybackEngine.setBackgroundMode(false)
            _uiState.update {
                it.copy(
                    isManualBgPlayArmed = bgController.isManualBgPlayArmed,
                    autoBgForSession = bgController.autoBgForSession,
                )
            }
        }
    }

    /**
     * Exact MX Player Background Play sequence:
     * 1. Arm manual flag & promote `AetherPlaybackService` to foreground FIRST (while visible!).
     * 2. Shut down video decoding (`vid=no` + surface detach) with zero pause/stutter.
     * 3. Caller finishes `PlayerActivity` cleanly so user returns to Library with live Mini-Player!
     */
    fun enterManualBackgroundPlay() {
        isHandingOffToBg = true
        persistPlaybackState()
        bgController.armManualBackgroundPlay()
        AetherPlaybackEngine.setBackgroundMode(true)
        AetherPlaybackEngine.updatePlaying(!_uiState.value.isPaused)
        _uiState.update { it.copy(isManualBgPlayArmed = true) }
        AetherPlaybackService.startBackgroundPlay(app)
        if (!_uiState.value.isAudioOnly) {
            engine.enterZeroVideoMode()
        }
    }

    /** Long-press Headphones button: toggles Stay in Background on Home/Screen-Off for session. */
    fun toggleAutoBgForSession() {
        val enabled = bgController.toggleAutoBgForSession()
        _uiState.update {
            it.copy(
                autoBgForSession = enabled,
                isManualBgPlayArmed = enabled || it.isManualBgPlayArmed,
            )
        }
        showToast(if (enabled) "Auto Background Play ON for this video" else "Auto Background Play OFF")
    }

    fun onHostPause(isInPip: Boolean) {
        persistPlaybackState()
        if (isHandingOffToBg) return
        val action = bgController.onHostPause(
            isPlaying = !_uiState.value.isPaused,
            isInPip = isInPip,
            mode = _uiState.value.settings.backgroundPlayMode,
        )
        when (action) {
            BackgroundExitAction.IGNORE_PIP -> Unit
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO -> {
                AetherPlaybackEngine.setBackgroundMode(true)
                AetherPlaybackService.startBackgroundPlay(app)
            }
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE -> {
                viewModelScope.launch { engine.setPaused(true) }
                AetherPlaybackEngine.updatePlaying(false)
                AetherPlaybackEngine.setBackgroundMode(false)
                AetherPlaybackService.stop(app)
            }
        }
    }

    fun toggleHud() {
        if (_uiState.value.screenLockMode != ScreenLockMode.NONE) {
            val next = !_uiState.value.isHudVisible
            _uiState.update { it.copy(isHudVisible = next) }
            if (next) scheduleAutoHide()
            return
        }
        val next = !_uiState.value.isHudVisible
        _uiState.update { it.copy(isHudVisible = next, activeSheet = if (!next) null else it.activeSheet) }
        engine.setSubMarginY(if (next) 118 else 28)
        setPositionObservationActive(next)
        if (next) {
            _positionSec.value = engine.getPositionSeconds()
            if (!_uiState.value.isPaused && !_uiState.value.isAudioOnly) scheduleAutoHide()
        } else {
            autoHideJob?.cancel()
        }
    }

    private fun scheduleAutoHide() {
        if (_uiState.value.isAudioOnly) return
        autoHideJob?.cancel()
        autoHideJob = viewModelScope.launch {
            delay(3500L) // Crisp 3.5s auto-hide
            if (!_uiState.value.isPaused && _uiState.value.activeSheet == null && !_uiState.value.isAudioOnly) {
                _uiState.update { it.copy(isHudVisible = false) }
                engine.setSubMarginY(28)
                setPositionObservationActive(false)
            }
        }
    }

    private var seekLockUntilMs: Long = 0L
    private var lastKeyframeSeekMs: Long = 0L

    fun togglePlayPause() { viewModelScope.launch { engine.togglePlayPause(); scheduleAutoHide() } }

    /** Exact seek on release / tap with 450 ms settle lock preventing thumb snap-back. */
    fun seekTo(seconds: Double) {
        val safe = seconds.coerceIn(0.0, _uiState.value.durationSec.coerceAtLeast(seconds))
        seekLockUntilMs = android.os.SystemClock.elapsedRealtime() + 450L
        _positionSec.value = safe
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekExactNow(safe)
        }
        scheduleAutoHide()
    }

    /** Throttled keyframe seek (every 120 ms) while dragging seekbar or swiping horizontally. */
    fun seekFastKeyframe(seconds: Double) {
        val safe = seconds.coerceIn(0.0, _uiState.value.durationSec.coerceAtLeast(seconds))
        val now = android.os.SystemClock.elapsedRealtime()
        seekLockUntilMs = now + 300L
        _positionSec.value = safe
        if (now - lastKeyframeSeekMs < 120L) return
        lastKeyframeSeekMs = now
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekKeyframeNow(safe)
        }
    }

    fun skipChapterBy(delta: Int) {
        val list = _uiState.value.chapters
        if (list.isEmpty()) return
        val cur = _uiState.value.currentChapterIndex.coerceAtLeast(0)
        val targetIdx = (cur + delta).coerceIn(0, list.lastIndex)
        val ch = list[targetIdx]
        _uiState.update { it.copy(currentChapterIndex = ch.index) }
        seekTo(ch.startSeconds)
        showToast(ch.title)
    }

    fun seekBy(deltaSeconds: Double) {
        val next = (_positionSec.value + deltaSeconds).coerceIn(0.0, _uiState.value.durationSec.coerceAtLeast(0.0).let { if (it > 0.0) it else Double.MAX_VALUE })
        seekLockUntilMs = android.os.SystemClock.elapsedRealtime() + 400L
        _positionSec.value = next
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekRelative(deltaSeconds)
        }
        scheduleAutoHide()
    }

    fun frameStepForward() { viewModelScope.launch { engine.frameStepForward(); _uiState.update { it.copy(isPaused = true) }; _positionSec.value = engine.getPositionSeconds() } }
    fun frameStepBackward() { viewModelScope.launch { engine.frameStepBackward(); _uiState.update { it.copy(isPaused = true) }; _positionSec.value = engine.getPositionSeconds() } }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        _uiState.update { it.copy(speed = clamped) }
        viewModelScope.launch { engine.setSpeed(clamped); showToast(String.format(Locale.US, "%.2gx", clamped)) }
    }

    fun startHoldSpeed() {
        if (_uiState.value.isHoldSpeedActive) return
        speedBeforeHold = _uiState.value.speed
        val target = _uiState.value.settings.holdSpeed
        _uiState.update { it.copy(isHoldSpeedActive = true, speed = target) }
        viewModelScope.launch { engine.setSpeed(target) }
    }

    fun endHoldSpeed() {
        if (!_uiState.value.isHoldSpeedActive) return
        val restore = speedBeforeHold
        _uiState.update { it.copy(isHoldSpeedActive = false, speed = restore) }
        viewModelScope.launch { engine.setSpeed(restore) }
    }

    fun setZoomScale(scale: Float) {
        val clamped = scale.coerceIn(0.5f, 4.0f)
        _uiState.update { it.copy(zoomScale = clamped) }
        viewModelScope.launch { engine.setZoomScale(clamped) }
    }

    fun toggleAmbientMode() {
        val next = !_uiState.value.settings.ambientModeEnabled
        viewModelScope.launch { prefs.setAmbientModeEnabled(next) }
        showToast(if (next) "Ambient Mode ON" else "Ambient Mode OFF")
    }

    fun setBoostVolumePercent(percent: Int) {
        val maxVol = if (_uiState.value.settings.volumeBoostEnabled) 200 else 100
        // Software boost is strictly 100..200; 0..100 is handled by Android STREAM_MUSIC!
        val clamped = percent.coerceIn(100, maxVol)
        _uiState.update { it.copy(boostVolumePercent = clamped) }
        viewModelScope.launch { engine.setBoostVolume(clamped) }
    }

    fun setAudioDelayMs(delayMs: Long, showFeedback: Boolean = true) {
        val clamped = delayMs.coerceIn(-5000L, 5000L)
        _uiState.update { it.copy(audioDelayMs = clamped) }
        viewModelScope.launch { engine.setAudioDelayMs(clamped) }
        if (showFeedback) showToast("Audio sync ${formatDelay(clamped)}")
    }

    fun saveCurrentBluetoothProfile() {
        val route = _uiState.value.activeAudioRoute
        val delay = _uiState.value.audioDelayMs
        viewModelScope.launch {
            prefs.upsertBluetoothProfile(BluetoothAudioProfile(route.deviceKey, route.deviceName, delay))
            showToast("Saved ${formatDelay(delay)} for ${route.deviceName}")
        }
    }

    fun saveCustomEqPreset(name: String) {
        if (name.isBlank()) return
        val bands = _uiState.value.audioEq.bandsDb
        viewModelScope.launch {
            prefs.saveCustomEqPreset(CustomEqPreset(name.trim(), bands))
            showToast("Saved EQ preset: ${name.trim()}")
        }
    }

    fun setAudioDspPreset(preset: AudioDspPreset) {
        val next = _uiState.value.audioEq.copy(dspPreset = preset, nightMode = preset == AudioDspPreset.NIGHT_MODE)
        _uiState.update { it.copy(audioEq = next) }
        viewModelScope.launch {
            prefs.setAudioDspPreset(preset)
            engine.setAudioEqState(next)
            showToast("DSP: ${preset.label}")
        }
    }

    fun setSubDelayMs(delayMs: Long) {
        val clamped = delayMs.coerceIn(-10000L, 10000L)
        _uiState.update { it.copy(subDelayMs = clamped) }
        viewModelScope.launch { engine.setSubDelayMs(clamped) }
        showToast("Sub sync ${formatDelay(clamped)}")
    }

    fun selectAudioTrack(trackId: Int?) { viewModelScope.launch { engine.setAudioTrack(trackId); closeSheet() } }
    fun selectSubTrack(trackId: Int?) { viewModelScope.launch { engine.setSubTrack(trackId); closeSheet() } }
    fun selectSecondarySubTrack(trackId: Int?) {
        _uiState.update { it.copy(secondarySubTrackId = trackId) }
        viewModelScope.launch {
            engine.setSecondarySubTrack(trackId)
            showToast(if (trackId == null) "Secondary subtitle off" else "Dual subtitles active")
        }
    }

    fun addExternalSubtitle(uriString: String) {
        viewModelScope.launch {
            engine.addExternalSubtitle(uriString)
            val key = _uiState.value.mediaKey
            if (key.isNotBlank() && File(uriString).isFile) {
                repo.saveExternalSubPath(key, uriString)
            }
            showToast("External subtitle loaded")
        }
    }

    fun updateSubtitleStyle(
        fontSize: Int = _uiState.value.settings.subFontSize,
        pos: Int = _uiState.value.settings.subPos,
        borderSize: Float = _uiState.value.settings.subBorderSize,
        colorHex: String = _uiState.value.settings.subFontColorHex,
        backgroundEnabled: Boolean = _uiState.value.settings.subBackgroundEnabled,
    ) {
        val charset = _uiState.value.settings.subCharset
        viewModelScope.launch {
            prefs.setSubFontSize(fontSize)
            prefs.setSubPos(pos)
            prefs.setSubBorderSize(borderSize)
            prefs.setSubFontColorHex(colorHex)
            prefs.setSubBackgroundEnabled(backgroundEnabled)
            engine.applySubtitleStyle(fontSize, borderSize, pos, charset, colorHex, backgroundEnabled)
        }
    }

    fun setPreferredSubLanguage(lang: String) {
        viewModelScope.launch { prefs.setPreferredSubLanguage(lang) }
    }

    fun searchOnlineSubtitles(query: String, season: String, episode: String, language: String) {
        _uiState.update {
            it.copy(
                onlineSubQuery = query,
                onlineSubSeason = season,
                onlineSubEpisode = episode,
                onlineSubSearching = true,
                onlineSubError = null,
            )
        }
        viewModelScope.launch {
            val s = _uiState.value.settings
            val res = OnlineSubtitleService.search(
                query = query.trim(),
                language = language,
                season = season.toIntOrNull(),
                episode = episode.toIntOrNull(),
                movieHash = _uiState.value.onlineSubHash.takeIf { it.isNotBlank() },
                openSubApiKey = s.openSubtitlesApiKey,
                subDlApiKey = s.subDlApiKey,
            )
            res.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        onlineSubResults = list,
                        onlineSubSearching = false,
                        onlineSubError = if (list.isEmpty()) "No subtitles found for \"$query\" ($language)." else null,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(onlineSubSearching = false, onlineSubError = err.message ?: "Search failed")
                }
            }
        }
    }

    fun downloadAndApplyOnlineSubtitle(result: OnlineSubtitleResult) {
        val key = _uiState.value.mediaKey
        if (key.isBlank()) return
        _uiState.update { it.copy(onlineSubDownloadingId = result.id) }
        viewModelScope.launch {
            val res = OnlineSubtitleService.downloadAndExtract(
                context = app,
                mediaKey = key,
                result = result,
                openSubApiKey = _uiState.value.settings.openSubtitlesApiKey,
            )
            res.onSuccess { file ->
                engine.addExternalSubtitle(file.absolutePath)
                repo.saveExternalSubPath(key, file.absolutePath)
                _uiState.update { it.copy(onlineSubDownloadingId = null) }
                showToast("Loaded: ${file.name}")
            }.onFailure { err ->
                _uiState.update { it.copy(onlineSubDownloadingId = null, onlineSubError = err.message) }
                showToast("Download failed: ${err.message}")
            }
        }
    }
    fun updateAudioEq(eq: AudioEqState) { _uiState.update { it.copy(audioEq = eq) }; viewModelScope.launch { engine.setAudioEqState(eq) } }
    fun updateVideoEq(eq: VideoEqState) { _uiState.update { it.copy(videoEq = eq) }; viewModelScope.launch { engine.applyVideoEq(eq) } }

    fun setUpscalePreset(preset: UpscalePreset) {
        aiGovernor.reset()
        val eff = aiGovernor.resolveEffectivePreset(preset, _uiState.value.videoWidth, _uiState.value.videoHeight)
        _uiState.update { it.copy(upscalePreset = preset, effectiveUpscalePreset = eff, isCompareBypassActive = false) }
        viewModelScope.launch {
            prefs.setUpscalePreset(preset)
            engine.applyUpscalePreset(eff)
            showToast("Upscale: ${preset.label}")
        }
    }

    fun toggleCompareBypass() {
        val next = !_uiState.value.isCompareBypassActive
        _uiState.update { it.copy(isCompareBypassActive = next) }
        engine.setShaderBypass(next)
        showToast(if (next) "Compare: BEFORE (Original)" else "Compare: AFTER (AI Enhanced)")
    }

    fun toggleDeband() {
        val next = !_uiState.value.debandEnabled
        _uiState.update { it.copy(debandEnabled = next) }
        viewModelScope.launch {
            prefs.setDebandEnabled(next)
            engine.setVideoQualityMode(_uiState.value.settings.videoQualityMode, next)
            showToast(if (next) "Debanding enabled" else "Debanding off")
        }
    }

    fun toggleAbLoopPoint() {
        val current = _uiState.value.abLoop
        val pos = engine.getPositionSeconds()
        val next = when {
            current.pointASec == null -> AbLoopState(pointASec = pos)
            current.pointBSec == null && pos > current.pointASec -> current.copy(pointBSec = pos)
            else -> AbLoopState()
        }
        _uiState.update { it.copy(abLoop = next) }
        viewModelScope.launch { engine.applyAbLoop(next) }
        showToast(when { next.pointASec != null && next.pointBSec == null -> "A-B Loop: Point A set"; next.isActive -> "A-B Loop active"; else -> "A-B Loop cleared" })
    }

    fun captureScreenshot(includeSubtitles: Boolean) {
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                val temp = File(app.cacheDir, "aether_shot_${System.currentTimeMillis()}.png")
                if (!engine.captureScreenshot(temp.absolutePath, includeSubtitles)) return@withContext false
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, "Aether_${System.currentTimeMillis()}.png")
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/AetherPlayer")
                    }
                }
                val uri = app.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@withContext false
                app.contentResolver.openOutputStream(uri)?.use { out -> temp.inputStream().use { input -> input.copyTo(out) } }
                temp.delete()
                true
            }
            showToast(if (saved) "Screenshot saved to Pictures/AetherPlayer" else "Screenshot failed")
        }
    }

    /** Sleep Timer with gentle 5-second audio fade-out before pausing! */
    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        _uiState.update { it.copy(sleepTimerMinutesLeft = minutes, sleepAtEndOfVideo = false) }
        if (minutes == null) { engine.setVolumeDuckScale(1.0f); showToast("Sleep timer off"); return }
        showToast("Sleep timer set for ${minutes}m")
        sleepTimerJob = viewModelScope.launch {
            val totalSeconds = minutes * 60
            var remainingSec = totalSeconds
            while (remainingSec > 0) {
                if (remainingSec <= 5) {
                    engine.setVolumeDuckScale(remainingSec / 5f)
                }
                delay(1000L)
                remainingSec--
                val minsLeft = (remainingSec + 59) / 60
                if (minsLeft != _uiState.value.sleepTimerMinutesLeft) {
                    _uiState.update { it.copy(sleepTimerMinutesLeft = minsLeft.takeIf { m -> m > 0 }) }
                }
            }
            engine.setPaused(true)
            engine.setVolumeDuckScale(1.0f)
            _uiState.update { it.copy(sleepTimerMinutesLeft = null) }
            showToast("Sleep timer finished — paused")
        }
    }

    fun toggleSleepAtEndOfVideo() {
        sleepTimerJob?.cancel()
        val next = !_uiState.value.sleepAtEndOfVideo
        _uiState.update { it.copy(sleepAtEndOfVideo = next, sleepTimerMinutesLeft = null) }
        showToast(if (next) "Will pause at end of media" else "Sleep timer off")
    }

    fun cycleAspectMode() {
        val next = _uiState.value.aspectMode.next()
        _uiState.update { it.copy(aspectMode = next) }
        viewModelScope.launch { engine.applyAspectMode(next); showToast("Aspect: ${next.label}"); scheduleAutoHide() }
    }

    fun setScreenLockMode(mode: ScreenLockMode) {
        if (mode != ScreenLockMode.NONE) orientationEngine.lockForSession()
        _uiState.update {
            it.copy(
                screenLockMode = mode,
                isHudVisible = mode == ScreenLockMode.NONE,
                isOrientationManuallyLocked = mode != ScreenLockMode.NONE || it.isOrientationManuallyLocked,
                activeSheet = null,
            )
        }
        engine.setSubMarginY(if (mode == ScreenLockMode.NONE) 150 else 28)
        if (mode != ScreenLockMode.NONE) showToast(if (mode == ScreenLockMode.KIDS) "Kids Lock enabled" else "Screen locked")
    }

    fun toggleOrientation() {
        val next = if (_uiState.value.requestedOrientationDecision == OrientationDecision.LANDSCAPE) {
            OrientationDecision.PORTRAIT
        } else {
            OrientationDecision.LANDSCAPE
        }
        val shouldAdapt = orientationEngine.canAdaptFromManualRotate()
        val lastFeatures = orientationEngine.lastFeatures
        orientationEngine.lockForSession()
        _uiState.update { it.copy(requestedOrientationDecision = next, isOrientationManuallyLocked = true) }
        if (shouldAdapt && lastFeatures != null) {
            viewModelScope.launch {
                prefs.saveAdaptiveWeights(orientationEngine.adaptWeights(_uiState.value.settings.adaptiveWeights, lastFeatures, next))
            }
        }
        scheduleAutoHide()
    }

    fun openSheet(sheet: PlayerSheet) {
        autoHideJob?.cancel()
        if (sheet == PlayerSheet.INFO) {
            val info = engine.getVideoInfoSnapshot(
                rawFilename = _uiState.value.rawFilename,
                filePath = _uiState.value.filePath,
                formattedSize = _uiState.value.formattedFileSize,
            )
            _uiState.update { it.copy(activeSheet = sheet, isHudVisible = true, videoInfo = info) }
        } else {
            _uiState.update { it.copy(activeSheet = sheet, isHudVisible = true) }
        }
    }

    fun closeSheet() {
        if (_uiState.value.isCompareBypassActive) {
            _uiState.update { it.copy(isCompareBypassActive = false) }
            engine.setShaderBypass(false)
        }
        _uiState.update { it.copy(activeSheet = null) }
        if (!_uiState.value.isPaused && !_uiState.value.isAudioOnly) scheduleAutoHide()
    }

    fun showToast(message: String) {
        toastJob?.cancel()
        _uiState.update { it.copy(toastMessage = message) }
        toastJob = viewModelScope.launch {
            delay(2000L)
            if (_uiState.value.toastMessage == message) _uiState.update { it.copy(toastMessage = null) }
        }
    }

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
        appScope.launch { repo.savePlaybackState(key, posMs, durMs, aid, sid, audioDelayMs, subDelayMs, aspect, speed) }
    }

    override fun onCleared() {
        btMonitor.stop()
        cropProbeJob?.cancel()
        sleepTimerJob?.cancel()
        autoHideJob?.cancel()
        upNextJob?.cancel()
        positionObserverJob?.cancel()
        skipPromptDismissJob?.cancel()
        watchdogJob?.cancel()
        governorJob?.cancel()
        bookmarksJob?.cancel()
        periodicSaveJob?.cancel()
        toastJob?.cancel()
        persistPlaybackState()
        // Never destroy the service-owned engine while background play is armed or running!
        if (!bgController.isBackgroundServiceActive && !bgController.isManualBgPlayArmed && !bgController.isAudioOnly) {
            AetherPlaybackEngine.releaseEngine()
        }
        super.onCleared()
    }

    private fun formatDelay(ms: Long): String = if (ms >= 0L) "+${ms}ms" else "${ms}ms"
}
