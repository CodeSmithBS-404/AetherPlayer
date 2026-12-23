package com.aether.player.player

import com.aether.player.core.model.BackgroundPlayMode

enum class BackgroundExitAction {
    /** Immediately pause playback and do NOT start/keep the background service. */
    PAUSE_AND_STOP_SERVICE,
    /** Continue playing audio in the foreground MediaSessionService (vid=no for video). */
    CONTINUE_BACKGROUND_AUDIO,
    /** Leave playback alone (e.g., already in Picture-in-Picture). */
    IGNORE_PIP,
}

/**
 * Pure, unit-testable state machine enforcing strict background play rules:
 * - **Video (`isAudioOnly == false`):** STRICTLY manual. `isManualBgPlayArmed` starts `false`
 *   on every video session and resets to `false` on return. Pressing Home, switching apps,
 *   or turning off the screen immediately pauses playback unless the user explicitly clicked
 *   the Background Play button.
 * - **Music/Audio (`isAudioOnly == true`):** Automatically continues playing in the background
 *   whenever the user switches apps or locks the screen (unless globally disabled).
 */
class BackgroundPlayController {

    var isAudioOnly: Boolean = false
        private set

    var isManualBgPlayArmed: Boolean = false
        private set

    var isBackgroundServiceActive: Boolean = false
        private set

    fun onNewSession(audioOnly: Boolean) {
        isAudioOnly = audioOnly
        isManualBgPlayArmed = false
        isBackgroundServiceActive = false
    }

    /**
     * Updates classification once `mpv` finishes probing tracks (e.g., `.mkv`/`.mp4`
     * with no video track is reclassified as audio-only).
     */
    fun onTrackClassification(hasVideoTrack: Boolean) {
        if (!hasVideoTrack) {
            isAudioOnly = true
        }
    }

    /** Called ONLY when the user explicitly clicks the HUD Background Play button. */
    fun armManualBackgroundPlay(): Boolean {
        isManualBgPlayArmed = true
        isBackgroundServiceActive = true
        return true
    }

    /** Called when the user returns to the foreground player screen. */
    fun onReturnToForeground() {
        isManualBgPlayArmed = false
        isBackgroundServiceActive = false
    }

    /** Evaluates what must happen on `ON_PAUSE` / pressing Home / switching apps. */
    fun onHostPause(
        isPlaying: Boolean,
        isInPip: Boolean,
        mode: BackgroundPlayMode,
    ): BackgroundExitAction {
        if (isInPip) return BackgroundExitAction.IGNORE_PIP
        if (!isPlaying) return BackgroundExitAction.PAUSE_AND_STOP_SERVICE

        if (isAudioOnly) {
            return if (mode != BackgroundPlayMode.OFF) {
                isBackgroundServiceActive = true
                BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO
            } else {
                isBackgroundServiceActive = false
                BackgroundExitAction.PAUSE_AND_STOP_SERVICE
            }
        }

        // Video: strictly manual! Never auto-continue unless explicitly armed.
        return if (isManualBgPlayArmed) {
            isBackgroundServiceActive = true
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO
        } else {
            isBackgroundServiceActive = false
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE
        }
    }

    /** Evaluates what must happen on `Intent.ACTION_SCREEN_OFF`. */
    fun onScreenOff(isPlaying: Boolean, mode: BackgroundPlayMode): BackgroundExitAction {
        return onHostPause(isPlaying = isPlaying, isInPip = false, mode = mode)
    }
}
