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
 * Pure, unit-testable state machine enforcing strict MX Player–style background play rules:
 * - **Video (`isAudioOnly == false`):** Strictly manual by default (`isManualBgPlayArmed = false`).
 *   - Tapping the Headphones button arms background play (`armManualBackgroundPlay()`).
 *   - Long-pressing the Headphones button toggles `autoBgForSession` ("Stay in Background on Home/Screen-Off").
 *   - Otherwise pressing Home, switching apps, or locking the screen pauses playback cleanly.
 * - **Music/Audio (`isAudioOnly == true`):** Automatically continues playing in the background.
 */
class BackgroundPlayController {

    var isAudioOnly: Boolean = false
        private set

    var isManualBgPlayArmed: Boolean = false
        private set

    /** Session-scoped toggle activated by long-pressing the Headphones button. */
    var autoBgForSession: Boolean = false
        private set

    var isBackgroundServiceActive: Boolean = false
        private set

    fun onNewSession(audioOnly: Boolean) {
        isAudioOnly = audioOnly
        isManualBgPlayArmed = false
        autoBgForSession = false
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

    /** Toggles Background Play armed mode without exiting or starting the service immediately. */
    fun toggleArmedBackgroundPlay(): Boolean {
        isManualBgPlayArmed = !isManualBgPlayArmed
        autoBgForSession = isManualBgPlayArmed
        return isManualBgPlayArmed
    }

    /** Called ONLY when the user explicitly clicks the HUD Background Play button. */
    fun armManualBackgroundPlay(): Boolean {
        isManualBgPlayArmed = true
        autoBgForSession = true
        return true
    }

    /** Called on long-press of the Headphones button for the current video session. */
    fun toggleAutoBgForSession(): Boolean {
        return toggleArmedBackgroundPlay()
    }

    /** Called when the user returns to the foreground player screen. */
    fun onReturnToForeground() {
        // Keep armed mode active until the user explicitly turns it off or closes notification/mini-player.
        isManualBgPlayArmed = autoBgForSession
        isBackgroundServiceActive = false
    }

    /** Called when user explicitly closes playback via notification X or mini-player Close. */
    fun onExplicitStop() {
        isManualBgPlayArmed = false
        autoBgForSession = false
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

        // Video: strictly manual unless single-tap armed OR long-press autoBgForSession toggled!
        return if (isManualBgPlayArmed || autoBgForSession) {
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
