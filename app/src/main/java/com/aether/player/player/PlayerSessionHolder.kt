package com.aether.player.player

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped session holder sharing the single active [MpvPlayerEngine] and
 * [BackgroundPlayController] between [PlayerViewModel] and [AetherPlaybackService].
 */
object PlayerSessionHolder {

    @Volatile
    private var engineInstance: MpvPlayerEngine? = null

    val backgroundController = BackgroundPlayController()

    private val _activeTitle = MutableStateFlow("AetherPlayer")
    val activeTitle: StateFlow<String> = _activeTitle.asStateFlow()

    private val _activeMediaKey = MutableStateFlow("")
    val activeMediaKey: StateFlow<String> = _activeMediaKey.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isAudioOnly = MutableStateFlow(false)
    val isAudioOnly: StateFlow<Boolean> = _isAudioOnly.asStateFlow()

    private val _isBackgroundMode = MutableStateFlow(false)
    val isBackgroundMode: StateFlow<Boolean> = _isBackgroundMode.asStateFlow()

    fun getOrCreateEngine(context: Context): MpvPlayerEngine {
        return engineInstance ?: synchronized(this) {
            engineInstance ?: MpvPlayerEngine(context.applicationContext).also { engineInstance = it }
        }
    }

    fun getEngineOrNull(): MpvPlayerEngine? = engineInstance

    fun updateMetadata(mediaKey: String, title: String, audioOnly: Boolean) {
        _activeMediaKey.value = mediaKey
        _activeTitle.value = title
        _isAudioOnly.value = audioOnly
    }

    fun updateAudioOnly(audioOnly: Boolean) {
        _isAudioOnly.value = audioOnly
    }

    fun updatePlaying(playing: Boolean) {
        _isPlaying.value = playing
    }

    fun setBackgroundMode(enabled: Boolean) {
        _isBackgroundMode.value = enabled
    }

    fun releaseEngine() {
        synchronized(this) {
            engineInstance?.close()
            engineInstance = null
            _isPlaying.value = false
            _isBackgroundMode.value = false
            _isAudioOnly.value = false
            _activeMediaKey.value = ""
            backgroundController.onReturnToForeground()
        }
    }
}
