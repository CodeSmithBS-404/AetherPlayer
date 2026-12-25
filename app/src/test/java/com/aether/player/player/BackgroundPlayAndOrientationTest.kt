package com.aether.player.player

import com.aether.player.core.model.AdaptiveOrientationWeights
import com.aether.player.core.model.BackgroundPlayMode
import com.aether.player.core.model.OrientationDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundPlayAndOrientationTest {

    @Test
    fun video_pausesOnHomeAndScreenOffUnlessManuallyArmed() {
        val controller = BackgroundPlayController()
        controller.onNewSession(audioOnly = false)

        assertFalse(controller.isManualBgPlayArmed)
        assertEquals(
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )
        assertEquals(
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE,
            controller.onScreenOff(isPlaying = true, mode = BackgroundPlayMode.ALWAYS),
        )

        // User explicitly clicks HUD Background Play button
        controller.armManualBackgroundPlay()
        assertTrue(controller.isManualBgPlayArmed)
        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )

        // Toggle-armed mode: returning to foreground KEEPS armed mode active until explicitly turned off
        controller.onReturnToForeground()
        assertTrue(controller.isManualBgPlayArmed)
        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )

        // Disarming via toggle returns to pause-on-exit default
        controller.toggleArmedBackgroundPlay()
        assertFalse(controller.isManualBgPlayArmed)
        assertEquals(
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )
    }

    @Test
    fun music_autoContinuesInBackgroundWithoutManualArm() {
        val controller = BackgroundPlayController()
        controller.onNewSession(audioOnly = true)

        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )
        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            controller.onScreenOff(isPlaying = true, mode = BackgroundPlayMode.ALWAYS),
        )
        // Globally disabled overrides auto music
        assertEquals(
            BackgroundExitAction.PAUSE_AND_STOP_SERVICE,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.OFF),
        )
    }

    @Test
    fun videoWithNoVideoTrack_reclassifiesToAudioOnly() {
        val controller = BackgroundPlayController()
        controller.onNewSession(audioOnly = false)
        controller.onTrackClassification(hasVideoTrack = false)
        assertTrue(controller.isAudioOnly)
        assertEquals(
            BackgroundExitAction.CONTINUE_BACKGROUND_AUDIO,
            controller.onHostPause(isPlaying = true, isInPip = false, mode = BackgroundPlayMode.ALWAYS),
        )
    }

    @Test
    fun pip_alwaysIgnoresHostPause() {
        val controller = BackgroundPlayController()
        controller.onNewSession(audioOnly = false)
        assertEquals(
            BackgroundExitAction.IGNORE_PIP,
            controller.onHostPause(isPlaying = true, isInPip = true, mode = BackgroundPlayMode.ALWAYS),
        )
    }

    @Test
    fun adaptiveOrientation_stage1HandlesRotationAndAspects() {
        val engine = AdaptiveOrientationEngine()
        val weights = AdaptiveOrientationWeights()

        // 1920x1080 rotated 90° -> Portrait
        val rotatedPhoneVideo = VideoGeometryParams(1920, 1080, 1920f / 1080f, rotateDeg = 90)
        assertEquals(
            OrientationDecision.PORTRAIT,
            engine.evaluateStage1(rotatedPhoneVideo, 30.0, "Camera", weights).decision,
        )

        // 1920x1080 normal -> Landscape
        val cinemaVideo = VideoGeometryParams(1920, 1080, 1920f / 1080f, rotateDeg = 0)
        assertEquals(
            OrientationDecision.LANDSCAPE,
            engine.evaluateStage1(cinemaVideo, 1800.0, "Movies", weights).decision,
        )
    }

    @Test
    fun adaptiveOrientation_stage2DetectsPillarboxedVerticalReelAndLearns() {
        val engine = AdaptiveOrientationEngine()
        engine.onNewVideoSession()
        val weights = AdaptiveOrientationWeights()
        val paddedParams = VideoGeometryParams(1920, 1080, 16f / 9f, rotateDeg = 0)

        // Push 5 samples of a 608x1080 vertical Reel padded inside a 1920x1080 black frame
        repeat(5) {
            engine.pushActiveFrameSample(activeWidth = 608, activeHeight = 1080, frameWidth = 1920, frameHeight = 1080)
        }
        val result = engine.evaluateStage2("reel_1", paddedParams, 20.0, "Reels", weights)
        assertEquals(OrientationDecision.PORTRAIT, result.decision)
        assertTrue(result.blackBarRatio > 0.5f)

        // Online perceptron adaptation shifts confidence toward manual user choice
        val beforeProb = engine.scoreDecision(result.features, weights).second
        val adapted = engine.adaptWeights(weights, result.features, OrientationDecision.LANDSCAPE)
        val afterProb = engine.scoreDecision(result.features, adapted).second
        assertTrue("Expected confidence to shift toward Landscape ($beforeProb -> $afterProb)", afterProb > beforeProb)
    }
}
