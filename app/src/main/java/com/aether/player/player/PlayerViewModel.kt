package com.aether.player.player

import android.app.Application
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.player.AetherApplication
import com.aether.player.core.dsa.ChapterSegmentIndex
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
import com.aether.player.core.model.UpscaleStrength
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoInfoSnapshot
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.core.util.SeriesParser
import com.aether.player.core.util.SubtitleDiscovery
import com.aether.player.core.util.TitleCleaner
import com.aether.player.data.local.BookmarkEntity
import com.aether.player.data.local.VideoUpscaleCacheEntity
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

@Immutable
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
    val isLoading: Boolean = true,
    val firstFrameRendered: Boolean = false,
    val isHudVisible: Boolean = true,
    val requestedOrientationDecision: OrientationDecision? = null,
    val isOrientationManuallyLocked: Boolean = false,
    val durationSec: Double = 0.0,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val hwdecLabel: String = "",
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
    val autoChapterScanning: Boolean = false,
    val bookmarks: List<BookmarkItem> = emptyList(),
    val audioDelayMs: Long = 0L,
    val subDelayMs: Long = 0L,
    val speed: Double = 1.0,
    val isHoldSpeedActive: Boolean = false,
    val zoomScale: Float = 1.0f,
    val boostVolumePercent: Int = 100,
    val audioEq: AudioEqState = AudioEqState(),
    val videoEq: VideoEqState = VideoEqState(),
    val currentPositionSec: Double = 0.0,
    val seekJumpSeq: Long = 0L,
    val upscalePreset: UpscalePreset = UpscalePreset.OFF,
    val upscaleStrength: UpscaleStrength = UpscaleStrength.BALANCED,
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
            if (isLoading || hwdecLabel.isBlank()) return ""
            val mode = if (hwdecLabel.startsWith("mediacodec")) "HW" else "SW"
            val up = when (effectiveUpscalePreset) {
                UpscalePreset.OFF -> ""
                UpscalePreset.AI_AUTO -> "AI"
                UpscalePreset.AI_BALANCED_HD -> "FSR"
                UpscalePreset.AI_CINEMA -> "CNN"
                UpscalePreset.AI_ANIME -> "A4K"
            }
            val fpsPart = if (fps >= 1.0) "${kotlin.math.round(fps).toInt()}fps" else ""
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
    private val upscaleCacheDao = app.database.upscaleCacheDao()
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
    private var stallWatchdogJob: Job? = null
    private var firstFrameRevealJob: Job? = null
    private var seekCoalesceJob: Job? = null
    private var pendingSeekDeltaSec: Double = 0.0
    private var governorJob: Job? = null
    private var bookmarksJob: Job? = null
    private var periodicSaveJob: Job? = null
    private var observersStarted = false
    private var loadedKey: String? = null
    private var loadedFolderName: String = ""
    private var chapterIndex = ChapterSegmentIndex(emptyList())
    private var autoChapterJob: Job? = null
    @Volatile private var autoChapterLoadedForKey: String = ""
    @Volatile private var hasEmbeddedChapters: Boolean = false
    private val scrubExtractor = ScrubThumbnailExtractor(app)
    val scrubPreviewBitmap: StateFlow<android.graphics.Bitmap?> = scrubExtractor.previewBitmap
    private val _audioArtwork = MutableStateFlow<android.graphics.Bitmap?>(null)
    val audioArtwork: StateFlow<android.graphics.Bitmap?> = _audioArtwork.asStateFlow()
    private val _audioArtist = MutableStateFlow("")
    val audioArtist: StateFlow<String> = _audioArtist.asStateFlow()
    private val _audioAlbum = MutableStateFlow("")
    val audioAlbum: StateFlow<String> = _audioAlbum.asStateFlow()
    @Volatile private var prefetchTriggeredForKey: String = ""
    private var activeSurface: Surface? = null
    private var speedBeforeHold: Double = 1.0
    private var dismissedSkipChapterIndex: Int = -1
    private var firstFrameOriented = false
    private var isHandingOffToBg = false
    @Volatile private var lastChapterSkipElapsedMs: Long = 0L
    @Volatile private var isSeekingNow: Boolean = false
    @Volatile private var isUserDraggingSeekBar: Boolean = false
    @Volatile private var userManuallyPaused: Boolean = false
    @Volatile private var lastPositionUiEmitMs: Long = 0L
    private var surfaceCurtainHoldUntilMs: Long = 0L
    private var explicitExitRequested = false
    private var asyncCleanupStarted = false
    private var recordedPauseForStop = false
    private var lastRouteKey: String = ""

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
                        upscaleStrength = settings.upscaleStrength,
                        debandEnabled = settings.debandEnabled,
                    )
                }
            }
        }
        viewModelScope.launch {
            btMonitor.activeRoute.collect { route ->
                val prevKey = lastRouteKey
                lastRouteKey = route.deviceKey
                _uiState.update { it.copy(activeAudioRoute = route) }
                if (prevKey.isNotEmpty() && prevKey != route.deviceKey && route.isBluetooth && engine.isReady) {
                    viewModelScope.launch(Dispatchers.IO) { engine.reloadAudioOutput() }
                }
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

        // Fast path: engine already alive and returning from background play / unlock
        if (engine.isReady && (AetherPlaybackEngine.isSameMediaLoaded(uri, mediaKey) ||
                (AetherPlaybackEngine.activeMediaKey.value == mediaKey && engine.isInZeroVideoMode))
        ) {
            startEngineObservers()
            val returningFromBg = engine.isInZeroVideoMode || bgController.isManualBgPlayArmed
            loadedKey = mediaKey
            if (returningFromBg) {
                bgController.onReturnToForeground()
                AetherPlaybackEngine.setBackgroundMode(false)
            }
            observeBookmarks(mediaKey)
            val currentPos = engine.getPositionSeconds()
            if (currentPos > 0.0) _positionSec.value = currentPos
            val currentDur = engine.getDurationSeconds()
            _uiState.update {
                it.copy(
                    mediaKey = mediaKey,
                    title = titleOverride?.takeIf { t -> t.isNotBlank() } ?: AetherPlaybackEngine.activeTitle.value,
                    durationSec = if (currentDur > 0.0) currentDur else it.durationSec,
                    isAudioOnly = bgController.isAudioOnly,
                    firstFrameRendered = bgController.isAudioOnly,
                    isManualBgPlayArmed = bgController.isManualBgPlayArmed,
                    autoBgForSession = bgController.autoBgForSession,
                    isPaused = engine.getPaused(),
                )
            }
            maybeAutoResumeAfterUnlock()
            return
        }
        if (loadedKey == mediaKey && engine.isSameMediaLoaded(uri)) return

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
            // Initialize libmpv OFF the main thread so tap-to-play never freezes the UI
            if (!engine.isReady) {
                val initOk = withContext(Dispatchers.IO) { engine.initialize(currentSettings) }
                if (!initOk) {
                    _uiState.update { it.copy(errorMessage = "Failed to initialize libmpv engine") }
                    return@launch
                }
            }
            startEngineObservers()

            val latestSettings = runCatching { prefs.settings.first() }.getOrDefault(currentSettings)
            val videoItem = repo.getVideoByKey(mediaKey)
            val savedState = repo.getPlaybackState(mediaKey)
            val rawStartSec = (savedState?.positionMs ?: 0L) / 1000.0
            val startSec = if (rawStartSec > 5.0) rawStartSec else 0.0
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
                    isLoading = !audioOnly,
                    hwdecLabel = "",
                    firstFrameRendered = audioOnly,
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
                    isPaused = false,
                    audioEq = it.audioEq.copy(
                        enabled = latestSettings.audioEqEnabled,
                        dspPreset = latestSettings.audioDspPreset,
                        eqPreset = latestSettings.audioEqPreset,
                        fiveBandDb = latestSettings.audioEqFiveBandDb,
                        preampDb = latestSettings.audioEqPreampDb,
                        nightMode = latestSettings.audioNightMode,
                    ),
                    upscalePreset = latestSettings.upscalePreset,
                    upscaleStrength = latestSettings.upscaleStrength,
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

            userManuallyPaused = false
            engine.resetVideoTrackAuto()
            engine.ensureAudioFocus(audioOnly)
            if (!audioOnly) engine.setSubVisibility(false)
            applySubMarginForHud(_uiState.value.isHudVisible && _uiState.value.screenLockMode == ScreenLockMode.NONE)
            val targetUri = videoItem?.contentUri ?: uri
            AetherPlaybackEngine.markMediaLoaded(targetUri, mediaKey)
            engine.loadFile(
                sourceUriOrPath = targetUri,
                filePathHint = videoItem?.filePath,
                startSec = startSec,
                requireSurface = !audioOnly,
            )
            autoChapterJob?.cancel()
            autoChapterLoadedForKey = ""
            hasEmbeddedChapters = false
            if (!audioOnly && !isVault) {
                scrubExtractor.prepare(targetUri, videoItem?.filePath)
                _audioArtwork.value = null
                _audioArtist.value = ""
                _audioAlbum.value = ""
            } else {
                scrubExtractor.resetSource()
                if (audioOnly) {
                    viewModelScope.launch {
                        val meta = AudioArtworkExtractor.extractAudioMetadata(
                            context = app,
                            uriString = targetUri,
                            filePathHint = videoItem?.filePath,
                            fallbackTitle = displayTitle,
                        )
                        _audioArtwork.value = meta.artwork
                        _audioArtist.value = meta.artist
                        _audioAlbum.value = meta.album
                        if (meta.title.isNotBlank()) {
                            _uiState.update { it.copy(title = meta.title) }
                        }
                        pushMediaNotificationService(isPlaying = !_uiState.value.isPaused)
                    }
                }
            }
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
            val voOk = withContext(Dispatchers.IO) { engine.getVoConfigured() }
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
                val totalDrops = withContext(Dispatchers.IO) {
                    engine.getFrameDropCount() + engine.getDecoderFrameDropCount()
                }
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
                engine.updateObservedPaused(paused)
                _uiState.update { it.copy(isPaused = paused) }
                AetherPlaybackEngine.updatePlaying(!paused)
                pushMediaNotificationService(isPlaying = !paused)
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
                if (dur > 0.0) {
                    engine.updateObservedDuration(dur)
                    _uiState.update { it.copy(durationSec = dur) }
                }
            }
        }

        viewModelScope.launch {
            engine.eofReachedFlow().filterNotNull().distinctUntilChanged().collect { eof ->
                engine.updateObservedEof(eof)
            }
        }

        viewModelScope.launch {
            engine.hwdecCurrentFlow().filterNotNull().distinctUntilChanged().collect { hw ->
                if (hw.isNotBlank()) {
                    _uiState.update { it.copy(hwdecLabel = hw) }
                }
            }
        }

        viewModelScope.launch {
            engine.videoFpsFlow().filterNotNull().distinctUntilChanged().collect { fps ->
                if (fps > 0.0) {
                    engine.updateObservedVideoFps(fps)
                    _uiState.update { it.copy(fps = fps) }
                    activeSurface?.let { surf ->
                        engine.applyDisplayFrameRate(surf, fps, _uiState.value.settings.autoMatchFrameRate)
                    }
                }
            }
        }

        viewModelScope.launch {
            engine.estimatedVfFpsFlow().filterNotNull().distinctUntilChanged().collect { estFps ->
                if (estFps > 0.0 && _uiState.value.fps <= 0.0) {
                    engine.updateObservedVideoFps(estFps)
                    _uiState.update { it.copy(fps = estFps) }
                    activeSurface?.let { surf ->
                        engine.applyDisplayFrameRate(surf, estFps, _uiState.value.settings.autoMatchFrameRate)
                    }
                }
            }
        }

        viewModelScope.launch {
            engine.videoWidthFlow().filterNotNull().distinctUntilChanged().collect { w ->
                engine.updateObservedVideoWidth(w.toInt())
                _uiState.update { it.copy(videoWidth = w.toInt()) }
                tryInstantFirstFrameOrientation()
            }
        }

        viewModelScope.launch {
            engine.videoHeightFlow().filterNotNull().distinctUntilChanged().collect { h ->
                engine.updateObservedVideoHeight(h.toInt())
                _uiState.update { it.copy(videoHeight = h.toInt()) }
                tryInstantFirstFrameOrientation()
            }
        }

        viewModelScope.launch {
            engine.videoAspectFlow().filterNotNull().distinctUntilChanged().collect { aspect ->
                engine.updateObservedVideoAspect(aspect.toFloat())
            }
        }

        viewModelScope.launch {
            engine.videoRotateFlow().filterNotNull().distinctUntilChanged().collect { rotate ->
                engine.updateObservedVideoRotate(rotate.toInt())
            }
        }

        viewModelScope.launch {
            engine.bufferingFlow().filterNotNull().distinctUntilChanged().collect { buffering ->
                _uiState.update { it.copy(isBuffering = buffering) }
            }
        }

        // Observe aid/sid as MPV_FORMAT_STRING to avoid main-thread mpv_get_property(sid) format 4 spam
        viewModelScope.launch {
            engine.selectedAudioIdFlow().distinctUntilChanged().collect { raw ->
                engine.updateObservedAudioTrackId(raw)
            }
        }
        viewModelScope.launch {
            engine.selectedSubIdFlow().distinctUntilChanged().collect { raw ->
                engine.updateObservedSubTrackId(raw)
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
                val parsed = MpvPlayerEngine.parseChapterList(node)
                if (parsed.isNotEmpty()) {
                    hasEmbeddedChapters = true
                    autoChapterJob?.cancel()
                    chapterIndex = ChapterSegmentIndex(parsed)
                    _uiState.update { it.copy(chapters = parsed) }
                } else if (!hasEmbeddedChapters) {
                    maybeGenerateAutoChapters()
                }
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
                        engine.markFileLoaded()
                        engine.logFileLoadedState()
                        viewModelScope.launch(Dispatchers.IO) {
                            engine.reconcileHdrOptionsForActiveVo()
                        }
                        _uiState.update { it.copy(isLoading = false) }
                        // Reset `start` to "none" immediately after loading so subsequent reloads/seeks never jump
                        engine.resetStartProperty()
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
                        // Guarantee playback resumes cleanly from History/Continue Watching unless user manually paused
                        if (!userManuallyPaused) {
                            engine.ensureAudioFocus(_uiState.value.isAudioOnly)
                            engine.setPaused(false)
                            _uiState.update { it.copy(isPaused = false) }
                        }
                        pushMediaNotificationService(isPlaying = !userManuallyPaused)
                        // Apply persisted 5-band parametric EQ & Night Mode cleanly on every video open
                        engine.setAudioEqState(_uiState.value.audioEq)
                        val route = btMonitor.refreshNow()
                        _uiState.value.settings.bluetoothProfiles
                            .firstOrNull { it.deviceKey == route.deviceKey }
                            ?.let { profile ->
                                engine.setAudioDelayMs(profile.delayMs)
                                _uiState.update { s -> s.copy(audioDelayMs = profile.delayMs) }
                            }
                        val s = _uiState.value.settings
                        engine.applySubtitleStyle(
                            fontSize = s.subFontSize,
                            borderSize = s.subBorderSize,
                            pos = s.subPos,
                            charset = s.subCharset,
                            colorHex = s.subFontColorHex,
                            backgroundEnabled = s.subBackgroundEnabled,
                            subFontName = s.subFontName,
                            subAssOverride = s.subAssOverride,
                        )
                        if (!_uiState.value.isAudioOnly) {
                            engine.resetStallRecovery()
                            tryInstantFirstFrameOrientation()
                            applyAutoUpscaleWithCache()
                            startStallWatchdog()
                            scheduleFirstFrameFallbackReveal()
                            // Allow chapter-list ~500ms to settle before deciding whether auto-chapters are needed
                            viewModelScope.launch {
                                delay(500L)
                                if (!hasEmbeddedChapters && _uiState.value.chapters.isEmpty()) {
                                    maybeGenerateAutoChapters()
                                }
                            }
                        } else {
                            revealFirstFrame()
                        }
                    }

                    is MpvPlayerEvent.Seek -> {
                        isSeekingNow = true
                        engine.setSeekingState(true)
                        viewModelScope.launch(Dispatchers.IO) {
                            val refreshedPos = engine.refreshPositionNow()
                            if (!isUserDraggingSeekBar && refreshedPos >= 0.0) {
                                _positionSec.value = refreshedPos
                                _uiState.update { it.copy(currentPositionSec = refreshedPos) }
                            }
                        }
                    }

                    is MpvPlayerEvent.PlaybackRestart -> {
                        isSeekingNow = false
                        engine.setSeekingState(false)
                        viewModelScope.launch(Dispatchers.IO) {
                            val refreshedPos = engine.refreshPositionNow()
                            if (!isUserDraggingSeekBar && refreshedPos >= 0.0) {
                                _positionSec.value = refreshedPos
                                _uiState.update { it.copy(currentPositionSec = refreshedPos) }
                            }
                        }
                        val holdRemaining = (surfaceCurtainHoldUntilMs - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                        firstFrameRevealJob?.cancel()
                        if (holdRemaining > 0L && !_uiState.value.firstFrameRendered) {
                            firstFrameRevealJob = viewModelScope.launch {
                                delay(holdRemaining)
                                revealFirstFrame()
                            }
                        } else {
                            revealFirstFrame()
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
        _uiState.update { it.copy(firstFrameRendered = false, isLoading = true, hwdecLabel = "") }
        loadedKey = null
        loadMedia(video.mediaKey, video.contentUri, video.cleanTitle.ifBlank { video.title })
    }

    fun playAdjacentVideo(delta: Int) {
        val queue = AudioQueueManager.videoQueue.value
        if (queue.isEmpty()) {
            showToast(if (delta > 0) "No next video" else "No previous video")
            return
        }
        val idx = queue.indexOfFirst { it.mediaKey == _uiState.value.mediaKey }
        val targetIdx = if (idx >= 0) idx + delta else if (delta > 0) 0 else queue.lastIndex
        if (targetIdx !in queue.indices) {
            showToast(if (delta > 0) "End of folder" else "First video in folder")
            return
        }
        playVideoFromQueue(queue[targetIdx])
    }

    private fun applyAutoUpscaleWithCache() {
        val s = _uiState.value
        val settings = s.settings
        if (!settings.autoAiUpscale && settings.upscalePreset == UpscalePreset.OFF) return
        val key = s.mediaKey
        val liveParams = engine.getVideoParamsSnapshot()
        val w = liveParams?.width?.takeIf { it > 0 } ?: s.videoWidth
        val h = liveParams?.height?.takeIf { it > 0 } ?: s.videoHeight
        viewModelScope.launch {
            val cached = if (key.isNotBlank()) withContext(Dispatchers.IO) { upscaleCacheDao.get(key) } else null
            val pm = app.getSystemService(android.os.PowerManager::class.java)
            val thermalHot = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                (pm?.currentThermalStatus ?: 0) >= android.os.PowerManager.THERMAL_STATUS_MODERATE
            val powerSave = pm?.isPowerSaveMode == true
            val dm = app.resources.displayMetrics
            val resolved: UpscalePreset = if (settings.upscalePreset != UpscalePreset.OFF && settings.upscalePreset != UpscalePreset.AI_AUTO) {
                settings.upscalePreset
            } else if (thermalHot || powerSave) {
                UpscalePreset.OFF
            } else if (cached != null) {
                runCatching { UpscalePreset.valueOf(cached.preset) }.getOrNull() ?: UpscalePreset.AI_CINEMA
            } else {
                aiGovernor.resolveEffectivePreset(
                    requested = UpscalePreset.AI_AUTO,
                    sourceWidth = w,
                    sourceHeight = h,
                    displayWidth = maxOf(dm.widthPixels, dm.heightPixels),
                    displayHeight = minOf(dm.widthPixels, dm.heightPixels),
                    isThermalThrottling = thermalHot,
                    isPowerSaveMode = powerSave,
                )
            }
            engine.applyUpscalePreset(resolved, sourceHeight = h, strength = settings.upscaleStrength, sourceFps = s.fps)
            _uiState.update { it.copy(effectiveUpscalePreset = resolved, upscaleStrength = settings.upscaleStrength) }
            if (key.isNotBlank() && cached == null) {
                withContext(Dispatchers.IO) {
                    upscaleCacheDao.upsert(
                        VideoUpscaleCacheEntity(
                            mediaKey = key,
                            preset = resolved.name,
                            sharpness = settings.upscaleStrength.casSharpness,
                            lastVerifiedFps = s.fps,
                        ),
                    )
                }
            }
        }
    }

    /**
     * Playback Stall Watchdog:
     * - Completely ignores seeks and the 3000 ms window after any chapter skip.
     * - Only steps down `hwdec` when `pause == false`, `eof-reached == false`, `seeking == false`,
     *   AND `time-pos` is genuinely frozen for more than `3000 ms`.
     */
    private fun startStallWatchdog() {
        stallWatchdogJob?.cancel()
        stallWatchdogJob = viewModelScope.launch {
            var lastPos = -1.0
            var stuckMs = 0L
            val pollMs = 500L
            while (isActive) {
                delay(pollMs)
                val st = _uiState.value
                val inChapterGrace = engine.isInChapterSkipGrace(3000L) ||
                    (lastChapterSkipElapsedMs > 0L && (android.os.SystemClock.elapsedRealtime() - lastChapterSkipElapsedMs) < 3000L)
                if (!engine.isReady || st.isAudioOnly || st.isPaused || st.isBuffering ||
                    engine.isInZeroVideoMode || engine.getEofReached() ||
                    isSeekingNow || engine.isSeeking() || inChapterGrace
                ) {
                    stuckMs = 0L
                    lastPos = engine.getPositionSeconds()
                    continue
                }
                val pos = engine.getPositionSeconds()
                if (lastPos >= 0.0 && kotlin.math.abs(pos - lastPos) < 0.01) {
                    stuckMs += pollMs
                    if (stuckMs > 3000L) {
                        val isActuallyPaused = withContext(Dispatchers.IO) { engine.getPaused() }
                        val isEof = engine.getEofReached()
                        val stillSeeking = isSeekingNow || engine.isSeeking() || engine.isInChapterSkipGrace(3000L)
                        if (isActuallyPaused || isEof || stillSeeking) {
                            stuckMs = 0L
                            lastPos = engine.getPositionSeconds()
                            continue
                        }
                        stuckMs = 0L
                        val nextHw = engine.stepDownDecoderIfStalled()
                        if (nextHw != null) {
                            showToast("Switched decoder to $nextHw")
                        }
                    }
                } else {
                    stuckMs = 0L
                    lastPos = pos
                }
            }
        }
    }

    private fun setPositionObservationActive(active: Boolean) {
        // Keep `time-pos` observed continuously while the player session is active so chapter skips,
        // seeks, and HUD reveals always have an up-to-date scrubber position.
        if (active && positionObserverJob?.isActive != true) {
            positionObserverJob = viewModelScope.launch {
                engine.positionFlow().filterNotNull().collect { pos ->
                    engine.updateObservedPosition(pos)
                    if (pos > 0.0 && !_uiState.value.firstFrameRendered && !_uiState.value.isLoading &&
                        (_uiState.value.isAudioOnly || activeSurface?.isValid == true) &&
                        android.os.SystemClock.elapsedRealtime() >= surfaceCurtainHoldUntilMs
                    ) {
                        firstFrameRevealJob?.cancel()
                        revealFirstFrame()
                    }
                    AetherEngineHost.updatePositionOnly((pos * 1000.0).toLong())
                    // Throttle UI time-pos recompositions to ~3Hz when HUD is visible, and stop completely when hidden
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    val hudVisible = _uiState.value.isHudVisible
                    if (hudVisible && !isUserDraggingSeekBar && nowMs >= seekLockUntilMs && nowMs - lastPositionUiEmitMs >= 300L) {
                        lastPositionUiEmitMs = nowMs
                        _positionSec.value = pos
                        val chapters = _uiState.value.chapters
                        val chIdx = if (chapters.size > 1 && !engine.isInChapterSkipGrace(1200L)) {
                            chapterIndex.findChapterPosition(pos)
                        } else {
                            _uiState.value.currentChapterIndex
                        }
                        _uiState.update {
                            if (it.currentPositionSec == pos && it.currentChapterIndex == chIdx) it
                            else it.copy(currentPositionSec = pos, currentChapterIndex = if (chIdx >= 0) chIdx else it.currentChapterIndex)
                        }
                    }
                    // VNE v3 Smart Predictive Prefetch once viewing reaches > 85%
                    val curKey = _uiState.value.mediaKey
                    val dur = _uiState.value.durationSec
                    if (curKey.isNotBlank() && prefetchTriggeredForKey != curKey &&
                        VulkanNeuralEngine.shouldPrefetchNext(pos, dur)
                    ) {
                        prefetchTriggeredForKey = curKey
                        val s = _uiState.value
                        val adaptiveCache = VulkanNeuralEngine.recommendedCacheMb(s.settings.networkCacheMb, isThermalHot = false)
                        VulkanNeuralEngine.updateTelemetry(
                            computeApi = VulkanNeuralEngine.telemetry.value.computeApi,
                            activePreset = s.effectiveUpscalePreset,
                            sourceWidth = s.videoWidth,
                            sourceHeight = s.videoHeight,
                            debandEnabled = s.debandEnabled,
                            prefetchActive = true,
                            cacheHeadroomMb = adaptiveCache,
                        )
                        viewModelScope.launch(Dispatchers.IO) {
                            AudioQueueManager.getNextVideoAfter(curKey)
                        }
                    }
                    if (!_uiState.value.isAudioOnly) checkIntroSkipPrompt(pos)
                }
            }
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

    private fun revealFirstFrame() {
        if (!_uiState.value.isAudioOnly && activeSurface?.isValid != true) return
        engine.setSubVisibility(true)
        engine.rampEntryVolumeToTarget(150L)
        if (!_uiState.value.firstFrameRendered || _uiState.value.isLoading) {
            _uiState.update { it.copy(firstFrameRendered = true, isLoading = false) }
        }
    }

    private fun scheduleFirstFrameFallbackReveal(delayMs: Long = 450L) {
        firstFrameRevealJob?.cancel()
        firstFrameRevealJob = viewModelScope.launch {
            delay(delayMs)
            revealFirstFrame()
        }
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
        if (!_uiState.value.isAudioOnly) {
            // Hide subtitles temporarily so they never float over the #000000 curtain during resume/rotation
            engine.setSubVisibility(false)
        }
        engine.attachSurface(surface, width, height)
        applySubMarginForHud(_uiState.value.isHudVisible && _uiState.value.screenLockMode == ScreenLockMode.NONE)
        if (_uiState.value.fps > 0.0) {
            engine.applyDisplayFrameRate(surface, _uiState.value.fps, _uiState.value.settings.autoMatchFrameRate)
        }
        if (!_uiState.value.isAudioOnly) {
            // Hold the #000000 curtain for at least 180 ms until orientation settles and the surface renders
            surfaceCurtainHoldUntilMs = android.os.SystemClock.elapsedRealtime() + 180L
            _uiState.update { it.copy(firstFrameRendered = false) }
            scheduleFirstFrameFallbackReveal(delayMs = if (_uiState.value.isPaused) 240L else 420L)
        }
        if (engine.isReady) {
            engine.rampVolumeToFactor(1.0f, durationMs = 120L)
        }
        maybeAutoResumeAfterUnlock()
    }

    fun onSurfaceSizeChanged(width: Int, height: Int) { engine.updateSurfaceSize(width, height) }

    fun onSurfaceDestroyed() {
        firstFrameRevealJob?.cancel()
        activeSurface = null
        if (!_uiState.value.isAudioOnly) {
            _uiState.update { it.copy(firstFrameRendered = false) }
        }
        persistPlaybackState()
        if (!bgController.isBackgroundServiceActive && !bgController.isManualBgPlayArmed) {
            // Detach surface only — NEVER destroy or stop libmpv or clear loadedMediaKey!
            engine.detachSurface()
        }
    }

    fun onHostResume() {
        isHandingOffToBg = false
        recordedPauseForStop = false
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
        applySubMarginForHud(_uiState.value.isHudVisible && _uiState.value.screenLockMode == ScreenLockMode.NONE)
        maybeAutoResumeAfterUnlock()
    }

    private fun maybeAutoResumeAfterUnlock() {
        if (isHandingOffToBg || explicitExitRequested) return
        if (AetherPlaybackEngine.wasPlayingBeforeStop && _uiState.value.settings.autoResumeAfterUnlock && engine.isReady) {
            AetherPlaybackEngine.wasPlayingBeforeStop = false
            viewModelScope.launch {
                engine.setPaused(false)
                AetherPlaybackEngine.updatePlaying(true)
                _uiState.update { it.copy(isPaused = false) }
            }
        }
    }

    /**
     * Toggle-Armed Background Play mode (Headphones button):
     * - NEVER exits the player or switches to audio-only when tapped!
     * - Highlights Headphones icon & shows toast; enters audio-only bg service ONLY on Home / Exit / Lock while armed.
     */
    fun toggleBackgroundPlayArmed() {
        val armed = bgController.toggleArmedBackgroundPlay()
        _uiState.update {
            it.copy(
                isManualBgPlayArmed = armed,
                autoBgForSession = armed,
            )
        }
        showToast(
            if (armed) "Background Play ON — audio continues when you exit or lock"
            else "Background Play OFF",
        )
    }

    fun enterManualBackgroundPlay() = toggleBackgroundPlayArmed()

    /** Long-press Headphones button: toggles armed Background Play mode. */
    fun toggleAutoBgForSession() = toggleBackgroundPlayArmed()

    fun onHostPause(isInPip: Boolean, isChangingConfig: Boolean = false) {
        if (isChangingConfig) return
        if (engine.isReady) {
            AetherPlaybackEngine.lastKnownPositionSec = engine.getPositionSeconds()
        }
        persistPlaybackState()
        if (isHandingOffToBg) return
        val bgArmed = bgController.isManualBgPlayArmed || bgController.autoBgForSession || bgController.isBackgroundServiceActive
        val currentlyPlaying = if (engine.isReady) !engine.getPaused() else !_uiState.value.isPaused
        if (!recordedPauseForStop) {
            AetherPlaybackEngine.wasPlayingBeforeStop = currentlyPlaying
            recordedPauseForStop = true
        }
        if (bgArmed) {
            // Smoothly ramp through handoff with zero click/pop and keep playback + centralized AudioFocus uninterrupted!
            AetherPlaybackEngine.wasPlayingBeforeStop = false
            AetherPlaybackEngine.updatePlaying(currentlyPlaying)
            AetherPlaybackEngine.setBackgroundMode(true)
            engine.rampVolumeToFactor(0.95f, durationMs = 50L) {
                engine.rampVolumeToFactor(1.0f, durationMs = 120L)
            }
            pushMediaNotificationService(isPlaying = currentlyPlaying)
            if (!_uiState.value.isAudioOnly) {
                appScope.launch(Dispatchers.IO) { engine.enterZeroVideoMode() }
            }
            return
        }
        val action = bgController.onHostPause(
            isPlaying = currentlyPlaying,
            isInPip = isInPip,
            mode = _uiState.value.settings.backgroundPlayMode,
        )
        when (action) {
            BackgroundExitAction.IGNORE_PIP -> Unit
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO -> {
                AetherPlaybackEngine.wasPlayingBeforeStop = false
                AetherPlaybackEngine.updatePlaying(currentlyPlaying)
                AetherPlaybackEngine.setBackgroundMode(true)
                pushMediaNotificationService(isPlaying = currentlyPlaying)
                if (!_uiState.value.isAudioOnly) {
                    appScope.launch(Dispatchers.IO) { engine.enterZeroVideoMode() }
                }
            }
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE -> {
                if (explicitExitRequested) return
                // ONLY pause libmpv — NEVER stop, destroy, or clear loadedMediaKey on screen lock / background!
                viewModelScope.launch { engine.setPaused(true) }
                AetherPlaybackEngine.updatePlaying(false)
                AetherPlaybackEngine.setBackgroundMode(false)
                AetherEngineHost.onPlayingChanged(false)
            }
        }
    }

    fun onExplicitExit() {
        if (explicitExitRequested) return
        explicitExitRequested = true
        val bgArmed = bgController.isManualBgPlayArmed || bgController.autoBgForSession || _uiState.value.isAudioOnly
        val currentlyPlaying = if (engine.isReady) !engine.getPaused() else !_uiState.value.isPaused
        if (bgArmed) {
            // Audio Player Back/Minimize & Background Video NEVER stop, pause, or destroy the singleton engine!
            AetherPlaybackEngine.wasPlayingBeforeStop = false
            AetherPlaybackEngine.updatePlaying(currentlyPlaying)
            AetherPlaybackEngine.setBackgroundMode(true)
            pushMediaNotificationService(isPlaying = currentlyPlaying)
            val isAudio = _uiState.value.isAudioOnly
            appScope.launch(Dispatchers.IO) {
                if (!isAudio) engine.enterZeroVideoMode()
                persistPlaybackStateSync()
            }
        } else {
            AetherPlaybackEngine.wasPlayingBeforeStop = false
            asyncCleanupStarted = true
            val key = _uiState.value.mediaKey
            val aspect = _uiState.value.aspectMode
            appScope.launch(Dispatchers.IO) {
                if (key.isNotBlank() && engine.isReady) {
                    val posMs = (engine.getPositionSeconds() * 1000.0).toLong()
                    val durMs = (engine.getDurationSeconds() * 1000.0).toLong()
                    val aid = engine.getSelectedAudioTrackId()
                    val sid = engine.getSelectedSubTrackId()
                    val audioDelayMs = engine.getAudioDelayMs()
                    val subDelayMs = engine.getSubDelayMs()
                    val speed = engine.getSpeed()
                    repo.savePlaybackState(key, posMs, durMs, aid, sid, audioDelayMs, subDelayMs, aspect, speed)
                }
                if (!bgController.isBackgroundServiceActive && !bgController.isAudioOnly) {
                    AetherEngineHost.stopAndRelease(app)
                }
            }
        }
    }

    private suspend fun persistPlaybackStateSync() {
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
        repo.savePlaybackState(key, posMs, durMs, aid, sid, audioDelayMs, subDelayMs, aspect, speed)
    }

    fun pauseForAudioBecomingNoisy() {
        if (!engine.isReady) return
        viewModelScope.launch { engine.setPaused(true) }
        AetherPlaybackEngine.updatePlaying(false)
        _uiState.update { it.copy(isPaused = true) }
        showToast("Audio disconnected — paused")
    }

    fun applySubMarginForHud(hudVisible: Boolean) {
        if (!engine.isReady) return
        val margin = if (hudVisible) {
            val isLandscape = app.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (isLandscape) 165 else 195
        } else {
            24
        }
        engine.setSubMarginY(margin)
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
        applySubMarginForHud(next)
        if (next) {
            setPositionObservationActive(true)
            val livePos = engine.getPositionSeconds()
            _positionSec.value = livePos
            _uiState.update { it.copy(currentPositionSec = livePos) }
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
                applySubMarginForHud(false)
            }
        }
    }

    private var seekLockUntilMs: Long = 0L
    private var lastKeyframeSeekMs: Long = 0L

    private fun pushMediaNotificationService(isPlaying: Boolean) {
        val st = _uiState.value
        val uri = engine.currentMediaUri.orEmpty().ifBlank { st.filePath }
        if (st.mediaKey.isBlank() || uri.isBlank()) return
        AetherEngineHost.publishMediaState(
            context = app,
            mediaKey = st.mediaKey,
            uri = uri,
            filePathHint = st.filePath.takeIf { it.isNotBlank() },
            title = st.title,
            artist = _audioArtist.value,
            album = _audioAlbum.value,
            durationMs = (st.durationSec * 1000.0).toLong().coerceAtLeast(0L),
            positionMs = (_positionSec.value * 1000.0).toLong().coerceAtLeast(0L),
            speed = st.speed.toFloat(),
            isPlaying = isPlaying,
            isBuffering = st.isLoading,
            isAudioOnly = st.isAudioOnly,
            isVault = AetherPlaybackEngine.isActiveVault.value,
            artworkBitmap = _audioArtwork.value,
        )
    }

    fun onSeekDragStateChanged(dragging: Boolean) {
        isUserDraggingSeekBar = dragging
        if (!dragging) {
            scrubExtractor.clearPreview()
        }
    }

    private fun maybeGenerateAutoChapters(forceRescan: Boolean = false) {
        val s = _uiState.value
        if (s.isAudioOnly || hasEmbeddedChapters || (!forceRescan && !s.settings.autoChaptersEnabled)) return
        val key = s.mediaKey
        if (key.isBlank() || (!forceRescan && autoChapterLoadedForKey == key)) return
        val dur = s.durationSec.takeIf { it > 0.0 } ?: engine.getDurationSeconds()
        if (dur < AutoChapterGenerator.MIN_DURATION_SEC) return
        val uri = engine.currentMediaUri.orEmpty()
        val pathHint = s.filePath.takeIf { it.isNotBlank() }
        if (uri.isBlank() && pathHint == null) return

        autoChapterLoadedForKey = key
        autoChapterJob?.cancel()

        // Stage 1 (<10ms): load disk cache or immediately emit clean evenly-spaced chapters
        val fileSize = pathHint?.let { runCatching { File(it).length() }.getOrDefault(0L) } ?: 0L
        val durMs = (dur * 1000.0).toLong()
        if (!forceRescan) {
            val cached = AutoChapterGenerator.loadCached(app, pathHint ?: uri, fileSize, durMs)
            val immediate = if (cached.isNotEmpty()) cached else AutoChapterGenerator.uniformChapters(dur)
            if (immediate.isNotEmpty()) {
                chapterIndex = ChapterSegmentIndex(immediate)
                val curIdx = chapterIndex.findChapterPosition(_positionSec.value).coerceAtLeast(0)
                _uiState.update { it.copy(chapters = immediate, currentChapterIndex = curIdx) }
            }
            if (cached.isNotEmpty()) return
        }

        // Stage 2 (C++20 native refinement on background IO thread)
        _uiState.update { it.copy(autoChapterScanning = true) }
        autoChapterJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val refined = AutoChapterGenerator.generateOrLoad(
                    context = app,
                    sourceUriOrPath = uri.ifBlank { pathHint.orEmpty() },
                    filePathHint = pathHint,
                    fileSizeBytes = fileSize,
                    durationSec = dur,
                    forceRescan = forceRescan,
                )
                if (refined.isNotEmpty() && !hasEmbeddedChapters && _uiState.value.mediaKey == key) {
                    chapterIndex = ChapterSegmentIndex(refined)
                    val curIdx = chapterIndex.findChapterPosition(_positionSec.value).coerceAtLeast(0)
                    _uiState.update { it.copy(chapters = refined, currentChapterIndex = curIdx) }
                    if (forceRescan) showToast("Generated ${refined.size} smart chapters")
                }
            } finally {
                _uiState.update { it.copy(autoChapterScanning = false) }
            }
        }
    }

    fun generateSmartChaptersNow() {
        hasEmbeddedChapters = false
        maybeGenerateAutoChapters(forceRescan = true)
    }

    fun applyChapterIntervalMinutes(minutes: Int) {
        val dur = _uiState.value.durationSec.takeIf { it > 0.0 } ?: engine.getDurationSeconds()
        val list = AutoChapterGenerator.splitByInterval(dur, minutes * 60.0)
        if (list.isEmpty()) return
        autoChapterJob?.cancel()
        chapterIndex = ChapterSegmentIndex(list)
        val curIdx = chapterIndex.findChapterPosition(_positionSec.value).coerceAtLeast(0)
        _uiState.update { it.copy(chapters = list, currentChapterIndex = curIdx, autoChapterScanning = false) }
        showToast("Split into ${list.size} chapters (${minutes}m)")
    }

    fun applyChapterParts(parts: Int) {
        val dur = _uiState.value.durationSec.takeIf { it > 0.0 } ?: engine.getDurationSeconds()
        val list = AutoChapterGenerator.splitIntoParts(dur, parts)
        if (list.isEmpty()) return
        autoChapterJob?.cancel()
        chapterIndex = ChapterSegmentIndex(list)
        val curIdx = chapterIndex.findChapterPosition(_positionSec.value).coerceAtLeast(0)
        _uiState.update { it.copy(chapters = list, currentChapterIndex = curIdx, autoChapterScanning = false) }
        showToast("Split into ${list.size} parts")
    }

    fun requestScrubPreview(seconds: Double) {
        if (!_uiState.value.isAudioOnly) {
            scrubExtractor.requestFrame(seconds)
        }
    }

    fun togglePlayPause() {
        val willPause = !_uiState.value.isPaused
        userManuallyPaused = willPause
        viewModelScope.launch { engine.togglePlayPause(); scheduleAutoHide() }
    }

    /** Immediate flush via C++20 NativeSeekController on release / tap (0ms throttle). */
    fun seekTo(seconds: Double) {
        val safe = seconds.coerceIn(0.0, _uiState.value.durationSec.coerceAtLeast(seconds))
        val dispatchTarget = com.aether.player.core.nativebridge.AetherNativeBridge
            .submitSeekTarget(safe, dragging = false, nowMs = android.os.SystemClock.elapsedRealtime())
            .takeIf { it >= 0.0 } ?: safe
        seekLockUntilMs = android.os.SystemClock.elapsedRealtime() + 450L
        _positionSec.value = dispatchTarget
        _uiState.update { it.copy(currentPositionSec = dispatchTarget) }
        val pausedNow = _uiState.value.isPaused
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekChapterTarget(dispatchTarget, isPaused = pausedNow)
        }
        pushMediaNotificationService(isPlaying = !pausedNow)
        scheduleAutoHide()
    }

    /** Lock-free C++20 NativeSeekController coalesced drag seek (110ms minimum dispatch interval). */
    fun seekFastKeyframe(seconds: Double) {
        val safe = seconds.coerceIn(0.0, _uiState.value.durationSec.coerceAtLeast(seconds))
        val now = android.os.SystemClock.elapsedRealtime()
        seekLockUntilMs = now + 300L
        _positionSec.value = safe
        _uiState.update { it.copy(currentPositionSec = safe) }
        if (isUserDraggingSeekBar && !_uiState.value.isAudioOnly) {
            scrubExtractor.requestFrame(safe)
        }
        val dispatchTarget = com.aether.player.core.nativebridge.AetherNativeBridge
            .submitSeekTarget(safe, dragging = true, nowMs = now)
        if (dispatchTarget < 0.0) return
        lastKeyframeSeekMs = now
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekKeyframeNow(dispatchTarget)
        }
    }

    fun skipChapterBy(delta: Int) {
        if (delta < 0) skipToPreviousChapter()
        else if (delta > 0) skipToNextChapter()
    }

    /** Non-looping jump to the next chapter; validates index & clamps target safely. */
    fun skipToNextChapter() {
        val list = _uiState.value.chapters
        if (list.isEmpty()) return
        val curPos = list.indexOfFirst { it.index == _uiState.value.currentChapterIndex }
            .takeIf { it >= 0 } ?: _uiState.value.currentChapterIndex.coerceIn(0, list.lastIndex)
        if (curPos < list.lastIndex) {
            val nextIdx = curPos + 1
            val safe = AutoChapterGenerator.resolveChapterTargetSafe(list, nextIdx, _uiState.value.durationSec) ?: return
            val target = list[nextIdx]
            val pausedNow = _uiState.value.isPaused
            lastChapterSkipElapsedMs = android.os.SystemClock.elapsedRealtime()
            seekLockUntilMs = 0L
            isUserDraggingSeekBar = false
            _positionSec.value = safe
            _uiState.update {
                it.copy(
                    currentChapterIndex = target.index,
                    currentPositionSec = safe,
                    seekJumpSeq = it.seekJumpSeq + 1L,
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                engine.skipToNextChapter(currentChapterIndex = curPos, chapterCount = list.size, targetStartSec = safe, isPaused = pausedNow)
            }
            AetherEngineHost.onSeekCompleted((safe * 1000.0).toLong(), isPlaying = !pausedNow)
            showToast(target.title)
            scheduleAutoHide()
        } else {
            showToast("No more chapters")
        }
    }

    /** Non-looping jump to the previous chapter (restarts chapter 1 at 0.0 when pos > 3.0s). */
    fun skipToPreviousChapter() {
        val list = _uiState.value.chapters
        if (list.isEmpty()) return
        val curPos = list.indexOfFirst { it.index == _uiState.value.currentChapterIndex }
            .takeIf { it >= 0 } ?: _uiState.value.currentChapterIndex.coerceIn(0, list.lastIndex)
        val pausedNow = _uiState.value.isPaused
        if (curPos > 0) {
            val prevIdx = curPos - 1
            val safe = AutoChapterGenerator.resolveChapterTargetSafe(list, prevIdx, _uiState.value.durationSec) ?: return
            val target = list[prevIdx]
            lastChapterSkipElapsedMs = android.os.SystemClock.elapsedRealtime()
            seekLockUntilMs = 0L
            isUserDraggingSeekBar = false
            _positionSec.value = safe
            _uiState.update {
                it.copy(
                    currentChapterIndex = target.index,
                    currentPositionSec = safe,
                    seekJumpSeq = it.seekJumpSeq + 1L,
                )
            }
            viewModelScope.launch(Dispatchers.IO) {
                engine.skipToPreviousChapter(currentChapterIndex = curPos, targetStartSec = safe, isPaused = pausedNow)
            }
            AetherEngineHost.onSeekCompleted((safe * 1000.0).toLong(), isPlaying = !pausedNow)
            showToast(target.title)
            scheduleAutoHide()
        } else {
            val pos = _positionSec.value.coerceAtLeast(_uiState.value.currentPositionSec)
            if (pos > 3.0) {
                lastChapterSkipElapsedMs = android.os.SystemClock.elapsedRealtime()
                seekLockUntilMs = 0L
                isUserDraggingSeekBar = false
                _positionSec.value = 0.0
                _uiState.update {
                    it.copy(
                        currentChapterIndex = list.first().index,
                        currentPositionSec = 0.0,
                        seekJumpSeq = it.seekJumpSeq + 1L,
                    )
                }
                viewModelScope.launch(Dispatchers.IO) {
                    engine.skipToPreviousChapter(currentChapterIndex = 0, currentPositionSec = pos, targetStartSec = 0.0, isPaused = pausedNow)
                }
                AetherEngineHost.onSeekCompleted(0L, isPlaying = !pausedNow)
                showToast(list.first().title)
                scheduleAutoHide()
            } else {
                showToast("First chapter")
            }
        }
    }

    fun jumpToChapter(chapter: ChapterInfo) {
        val list = _uiState.value.chapters
        val safe = AutoChapterGenerator.clampChapterTarget(chapter.startSeconds, _uiState.value.durationSec)
        val validIndex = list.indexOfFirst { it.index == chapter.index }.takeIf { it >= 0 }?.let { list[it].index } ?: chapter.index
        val pausedNow = _uiState.value.isPaused
        lastChapterSkipElapsedMs = android.os.SystemClock.elapsedRealtime()
        engine.markChapterSkip()
        seekLockUntilMs = 0L
        isUserDraggingSeekBar = false
        _positionSec.value = safe
        _uiState.update {
            it.copy(
                currentChapterIndex = validIndex,
                currentPositionSec = safe,
                seekJumpSeq = it.seekJumpSeq + 1L,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            engine.seekChapterTarget(safe, isPaused = pausedNow)
        }
        AetherEngineHost.onSeekCompleted((safe * 1000.0).toLong(), isPlaying = !pausedNow)
        showToast(chapter.title)
        scheduleAutoHide()
    }

    /** Coalesced instant skip ±10s: accumulates rapid taps within 180ms into ONE clean keyframe seek. */
    fun seekBy(deltaSeconds: Double) {
        val maxDur = _uiState.value.durationSec.coerceAtLeast(0.0).let { if (it > 0.0) it else Double.MAX_VALUE }
        val next = (_positionSec.value + deltaSeconds).coerceIn(0.0, maxDur)
        seekLockUntilMs = android.os.SystemClock.elapsedRealtime() + 400L
        _positionSec.value = next
        pendingSeekDeltaSec += deltaSeconds
        seekCoalesceJob?.cancel()
        seekCoalesceJob = viewModelScope.launch(Dispatchers.IO) {
            delay(180L)
            val totalDelta = pendingSeekDeltaSec
            pendingSeekDeltaSec = 0.0
            if (totalDelta != 0.0) {
                engine.seekRelativeKeyframesNow(totalDelta)
                AetherEngineHost.onSeekCompleted((next * 1000.0).toLong())
            }
        }
        scheduleAutoHide()
    }

    fun frameStepForward() { viewModelScope.launch { engine.frameStepForward(); _uiState.update { it.copy(isPaused = true) }; _positionSec.value = engine.getPositionSeconds() } }
    fun frameStepBackward() { viewModelScope.launch { engine.frameStepBackward(); _uiState.update { it.copy(isPaused = true) }; _positionSec.value = engine.getPositionSeconds() } }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        _uiState.update { it.copy(speed = clamped) }
        AetherEngineHost.onSpeedChanged(clamped.toFloat())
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
            val pathOrUri = if (uriString.startsWith("content://")) {
                copySafSubtitleToAppStorage(android.net.Uri.parse(uriString)) ?: run {
                    showToast("Unsupported or unreadable subtitle file (.srt/.ass/.ssa/.vtt/.sub)")
                    return@launch
                }
            } else uriString
            engine.addExternalSubtitle(pathOrUri)
            val key = _uiState.value.mediaKey
            if (key.isNotBlank() && File(pathOrUri).isFile) {
                repo.saveExternalSubPath(key, pathOrUri)
            }
            showToast("Loaded: ${File(pathOrUri).name}")
        }
    }

    private suspend fun copySafSubtitleToAppStorage(uri: android.net.Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val rawName = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "subtitle.srt"
            if (!SubtitleDiscovery.isSupportedSubtitleName(rawName)) return@runCatching null
            val mediaId = _uiState.value.mediaKey.replace(Regex("""[^a-zA-Z0-9_-]"""), "_").take(48).ifBlank { "default" }
            val dir = File(app.filesDir, "imported_subs/$mediaId").apply { mkdirs() }
            val safeName = rawName.replace(Regex("""[^a-zA-Z0-9._ -]"""), "_")
            val dest = File(dir, safeName)
            app.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            } ?: return@runCatching null
            if (dest.isFile && dest.length() > 0L) dest.absolutePath else null
        }.getOrNull()
    }

    fun updateSubtitleStyle(
        fontSize: Int = _uiState.value.settings.subFontSize,
        pos: Int = _uiState.value.settings.subPos,
        borderSize: Float = _uiState.value.settings.subBorderSize,
        colorHex: String = _uiState.value.settings.subFontColorHex,
        backgroundEnabled: Boolean = _uiState.value.settings.subBackgroundEnabled,
        subFontName: String = _uiState.value.settings.subFontName,
        subAssOverride: Boolean = _uiState.value.settings.subAssOverride,
    ) {
        val charset = _uiState.value.settings.subCharset
        viewModelScope.launch {
            prefs.setSubFontSize(fontSize)
            prefs.setSubPos(pos)
            prefs.setSubBorderSize(borderSize)
            prefs.setSubFontColorHex(colorHex)
            prefs.setSubBackgroundEnabled(backgroundEnabled)
            prefs.setSubFontName(subFontName)
            prefs.setSubAssOverride(subAssOverride)
            engine.applySubtitleStyle(fontSize, borderSize, pos, charset, colorHex, backgroundEnabled, subFontName, subAssOverride)
        }
    }

    fun setSubtitleFont(fontName: String) {
        updateSubtitleStyle(subFontName = fontName)
        showToast("Subtitle font: $fontName")
    }

    fun setSubAssOverride(override: Boolean) {
        updateSubtitleStyle(subAssOverride = override)
        showToast(if (override) "Overriding inbuilt (.ASS) font" else "Using native (.ASS) font")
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
    fun updateAudioEq(eq: AudioEqState) {
        _uiState.update { it.copy(audioEq = eq) }
        viewModelScope.launch {
            engine.setAudioEqState(eq)
            prefs.setAudioEqState(
                enabled = eq.enabled,
                preset = eq.eqPreset,
                fiveBandDb = eq.fiveBandDb,
                preampDb = eq.preampDb,
                nightMode = eq.nightMode,
            )
        }
    }
    fun updateVideoEq(eq: VideoEqState) { _uiState.update { it.copy(videoEq = eq) }; viewModelScope.launch { engine.applyVideoEq(eq) } }

    fun setUpscalePreset(preset: UpscalePreset) {
        aiGovernor.reset()
        val eff = aiGovernor.resolveEffectivePreset(preset, _uiState.value.videoWidth, _uiState.value.videoHeight)
        val strength = _uiState.value.upscaleStrength
        val fps = _uiState.value.fps
        _uiState.update { it.copy(upscalePreset = preset, effectiveUpscalePreset = eff, isCompareBypassActive = false) }
        val key = _uiState.value.mediaKey
        viewModelScope.launch {
            prefs.setUpscalePreset(preset)
            engine.applyUpscalePreset(eff, sourceHeight = _uiState.value.videoHeight, strength = strength, sourceFps = fps)
            if (key.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    upscaleCacheDao.upsert(
                        VideoUpscaleCacheEntity(
                            mediaKey = key,
                            preset = eff.name,
                            sharpness = strength.casSharpness,
                            lastVerifiedFps = fps,
                        ),
                    )
                }
            }
            showToast("Upscale: ${preset.label}")
        }
    }

    fun setUpscaleStrength(strength: UpscaleStrength) {
        _uiState.update { it.copy(upscaleStrength = strength, isCompareBypassActive = false) }
        val key = _uiState.value.mediaKey
        val eff = _uiState.value.effectiveUpscalePreset
        val fps = _uiState.value.fps
        viewModelScope.launch {
            prefs.setUpscaleStrength(strength)
            engine.applyUpscaleStrength(strength)
            if (key.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    upscaleCacheDao.upsert(
                        VideoUpscaleCacheEntity(
                            mediaKey = key,
                            preset = eff.name,
                            sharpness = strength.casSharpness,
                            lastVerifiedFps = fps,
                        ),
                    )
                }
            }
            showToast("Sharpness: ${strength.label}")
        }
    }

    fun setCompareBypass(bypass: Boolean) {
        if (_uiState.value.isCompareBypassActive == bypass) return
        _uiState.update { it.copy(isCompareBypassActive = bypass) }
        engine.setShaderBypass(bypass)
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
        applySubMarginForHud(mode == ScreenLockMode.NONE)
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
            _uiState.update { it.copy(activeSheet = sheet, isHudVisible = true) }
            val rawName = _uiState.value.rawFilename
            val path = _uiState.value.filePath
            val size = _uiState.value.formattedFileSize
            viewModelScope.launch {
                val info = withContext(Dispatchers.IO) {
                    engine.getVideoInfoSnapshot(
                        rawFilename = rawName,
                        filePath = path,
                        formattedSize = size,
                    )
                }
                _uiState.update { it.copy(videoInfo = info) }
            }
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
            delay(1500L)
            if (_uiState.value.toastMessage == message) _uiState.update { it.copy(toastMessage = null) }
        }
    }

    fun persistPlaybackState() {
        val key = _uiState.value.mediaKey
        if (key.isBlank() || !engine.isReady) return
        val aspect = _uiState.value.aspectMode
        // Perform all mpv property reads & Room writes strictly off the main thread
        appScope.launch(Dispatchers.IO) {
            if (!engine.isReady) return@launch
            val posMs = (engine.getPositionSeconds() * 1000.0).toLong()
            val durMs = (engine.getDurationSeconds() * 1000.0).toLong()
            val aid = engine.getSelectedAudioTrackId()
            val sid = engine.getSelectedSubTrackId()
            val audioDelayMs = engine.getAudioDelayMs()
            val subDelayMs = engine.getSubDelayMs()
            val speed = engine.getSpeed()
            repo.savePlaybackState(key, posMs, durMs, aid, sid, audioDelayMs, subDelayMs, aspect, speed)
        }
    }

    override fun onCleared() {
        autoChapterJob?.cancel()
        scrubExtractor.release()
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
        if (!asyncCleanupStarted) {
            persistPlaybackState()
            // Only destroy the singleton libmpv engine on EXPLICIT exit when background play is NOT armed!
            if (explicitExitRequested &&
                !bgController.isBackgroundServiceActive &&
                !bgController.isManualBgPlayArmed &&
                !bgController.autoBgForSession &&
                !bgController.isAudioOnly
            ) {
                appScope.launch(Dispatchers.IO) { AetherPlaybackEngine.releaseEngine() }
            }
        }
        super.onCleared()
    }

    private fun formatDelay(ms: Long): String = if (ms >= 0L) "+${ms}ms" else "${ms}ms"
}
