package com.aether.player

import com.aether.player.core.model.AudioEqPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.UpscalePreset
import com.aether.player.player.AiUpscaleGovernor
import com.aether.player.player.AudioDspBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class V32StabilityAndEqTest {

    @Test
    fun fiveBandEqualizer_buildsValidLavfiWithQ12AndNightMode() {
        val eq = AudioEqState(
            enabled = true,
            eqPreset = AudioEqPreset.CINEMA,
            fiveBandDb = AudioEqPreset.CINEMA.bandsDb,
            preampDb = 2,
            nightMode = true,
        )
        val af = AudioDspBuilder.buildLavfiChain(eq, boostVolumePercent = 100)
        assertTrue(AudioDspBuilder.isValidFilterString(af))
        assertTrue(af.contains("volume=2dB"))
        assertTrue(af.contains("equalizer=f=60:t=q:w=1.2:g=4"))
        assertTrue(af.contains("equalizer=f=14000:t=q:w=1.2:g=3"))
        assertTrue(af.contains("dynaudnorm=f=150:g=15"))
        assertTrue(af.contains("alimiter="))
    }

    @Test
    fun fpsRounding_doesNotTruncateCinemaRates() {
        assertEquals(24, 23.976.roundToInt())
        assertEquals(30, 29.97.roundToInt())
        assertEquals(60, 59.94.roundToInt())
    }

    @Test
    fun aiUpscaleGovernor_skipsHeavyShadersOnNativeOrThermalOrBatterySaver() {
        val gov = AiUpscaleGovernor()
        assertEquals(
            UpscalePreset.OFF,
            gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 1440, 1440, displayWidth = 1440, displayHeight = 1080),
        )
        assertEquals(
            UpscalePreset.OFF,
            gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 1280, 720, isThermalThrottling = true),
        )
        assertEquals(
            UpscalePreset.OFF,
            gov.resolveEffectivePreset(UpscalePreset.AI_AUTO, 1280, 720, isPowerSaveMode = true),
        )
    }
}
