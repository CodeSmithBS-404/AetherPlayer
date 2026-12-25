package com.aether.player

import com.aether.player.core.nativebridge.AetherNativeBridge
import com.aether.player.core.nativebridge.HardwareAudioProfile
import com.aether.player.player.ScrubThumbnailExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V30NativeAndScrubTest {

    @Test
    fun isNativeSurfaceValid_nullReturnsFalse() {
        assertFalse(AetherNativeBridge.isNativeSurfaceValid(null))
    }

    @Test
    fun computeOptimalDisplayRefreshRate_locksCinemaCadence() {
        val rates = floatArrayOf(60f, 90f, 96f, 120f)
        assertEquals(120f, AetherNativeBridge.computeOptimalDisplayRefreshRate(23.976f, rates), 0.1f)
        assertEquals(120f, AetherNativeBridge.computeOptimalDisplayRefreshRate(24f, rates), 0.1f)
        assertEquals(120f, AetherNativeBridge.computeOptimalDisplayRefreshRate(30f, rates), 0.1f)
        assertEquals(100f, AetherNativeBridge.computeOptimalDisplayRefreshRate(25f, floatArrayOf(60f, 100f, 120f)), 0.1f)
    }

    @Test
    fun hardwareAudioProfile_computesSafeBufferBounds() {
        val profile = HardwareAudioProfile(sampleRateHz = 48_000, framesPerBurst = 192, aaudioSupported = true)
        assertTrue(profile.recommendedAudioBufferSec in 0.16..0.28)
        val fallback = AetherNativeBridge.probeHardwareAudioProfile()
        assertTrue(fallback.sampleRateHz >= 8_000)
        assertTrue(fallback.framesPerBurst >= 64)
    }

    @Test
    fun scrubThumbnailExtractor_quantizesToTwoSecondBuckets() {
        assertEquals(0L, ScrubThumbnailExtractor.bucketForSeconds(-3.0))
        assertEquals(0L, ScrubThumbnailExtractor.bucketForSeconds(1.9))
        assertEquals(2L, ScrubThumbnailExtractor.bucketForSeconds(2.0))
        assertEquals(2L, ScrubThumbnailExtractor.bucketForSeconds(3.99))
        assertEquals(10L, ScrubThumbnailExtractor.bucketForSeconds(11.4))
    }
}
