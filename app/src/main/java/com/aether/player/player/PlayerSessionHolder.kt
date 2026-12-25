package com.aether.player.player

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Service-owned singleton playback engine holder (`AetherPlaybackEngine`):
 * decouples `MPVLib` lifecycle from `PlayerActivity` so locking the screen,
 * switching apps, or entering background play NEVER destroys or reloads `libmpv`.
 */
object PlayerSessionHolder {

    @Volatile
    private var engineInstance: MpvPlayerEngine? = null

    val backgroundController = BackgroundPlayController()

    @Volatile
    var wasPlayingBeforeScreenOff: Boolean = false

    @Volatile
    var lastKnownPositionSec: Double = 0.0

    private val _activeTitle = MutableStateFlow("AetherPlayer")
    val activeTitle: StateFlow<String> = _activeTitle.asStateFlow()

    private val _activeMediaKey = MutableStateFlow("")
    val activeMediaKey: StateFlow<String> = _activeMediaKey.asStateFlow()

    private val _activeUri = MutableStateFlow("")
    val activeUri: StateFlow<String> = _activeUri.asStateFlow()

    private val _isActiveVault = MutableStateFlow(false)
    val isActiveVault: StateFlow<Boolean> = _isActiveVault.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isAudioOnly = MutableStateFlow(false)
    val isAudioOnly: StateFlow<Boolean> = _isAudioOnly.asStateFlow()

    private val _isBackgroundMode = MutableStateFlow(false)
    val isBackgroundMode: StateFlow<Boolean> = _isBackgroundMode.asStateFlow()

    private val _activeThumbUri = MutableStateFlow("")
    val activeThumbUri: StateFlow<String> = _activeThumbUri.asStateFlow()

    fun getOrCreateEngine(context: Context): MpvPlayerEngine {
        return engineInstance ?: synchronized(this) {
            engineInstance ?: MpvPlayerEngine(context.applicationContext).also { engineInstance = it }
        }
    }

    fun getEngineOrNull(): MpvPlayerEngine? = engineInstance

    fun updateMetadata(
        mediaKey: String,
        title: String,
        audioOnly: Boolean,
        uri: String = _activeUri.value,
        isVault: Boolean = false,
        thumbUri: String = uri,
    ) {
        _activeMediaKey.value = mediaKey
        _activeTitle.value = title
        _isAudioOnly.value = audioOnly
        _activeUri.value = uri
        _isActiveVault.value = isVault
        _activeThumbUri.value = if (isVault) "" else thumbUri
    }

    fun updateAudioOnly(audioOnly: Boolean) { _isAudioOnly.value = audioOnly }
    fun updatePlaying(playing: Boolean) { _isPlaying.value = playing }
    fun setBackgroundMode(enabled: Boolean) { _isBackgroundMode.value = enabled }

    fun releaseEngine() {
        synchronized(this) {
            engineInstance?.close()
            engineInstance = null
            wasPlayingBeforeScreenOff = false
            lastKnownPositionSec = 0.0
            _isPlaying.value = false
            _isBackgroundMode.value = false
            _isAudioOnly.value = false
            _activeMediaKey.value = ""
            _activeUri.value = ""
            _activeThumbUri.value = ""
            _isActiveVault.value = false
            backgroundController.onExplicitStop()
        }
    }
}

/** Semantic alias matching the service-owned singleton engine architecture. */
typealias AetherPlaybackEngine = PlayerSessionHolder
