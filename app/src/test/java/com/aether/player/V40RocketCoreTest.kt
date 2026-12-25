package com.aether.player

import com.aether.player.core.nativebridge.AetherNativeBridge
import com.aether.player.player.AutoChapterGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V40RocketCoreTest {

    @Test
    fun nativeSeekController_coalescesDragAndFlushesOnRelease() {
        AetherNativeBridge.resetSeekController()
        // First drag sample dispatches immediately
        assertEquals(10.0, AetherNativeBridge.submitSeekTarget(10.0, dragging = true, nowMs = 1000L), 0.001)
        // Within 110ms window -> coalesced (-1.0)
        assertEquals(-1.0, AetherNativeBridge.submitSeekTarget(15.0, dragging = true, nowMs = 1050L), 0.001)
        // At +115ms -> dispatches latest target
        assertEquals(22.0, AetherNativeBridge.submitSeekTarget(22.0, dragging = true, nowMs = 1115L), 0.001)
        // Coalesced target flushed immediately on release
        assertEquals(-1.0, AetherNativeBridge.submitSeekTarget(28.0, dragging = true, nowMs = 1150L), 0.001)
        assertEquals(28.0, AetherNativeBridge.flushPendingSeek(nowMs = 1160L), 0.001)
        // Release (dragging = false) always dispatches immediately
        assertEquals(42.0, AetherNativeBridge.submitSeekTarget(42.0, dragging = false, nowMs = 1165L), 0.001)
    }

    @Test
    fun nativePrefixScorer_prioritizesExactPrefixOverSubstring() {
        val exact = AetherNativeBridge.scorePrefixMatch("inter", "Interstellar (2014)")
        val word = AetherNativeBridge.scorePrefixMatch("inter", "The Interstellar Saga")
        val none = AetherNativeBridge.scorePrefixMatch("xyz", "Interstellar (2014)")
        assertTrue(exact > word)
        assertTrue(word > none)
        assertEquals(0, none)
    }

    @Test
    fun autoChapterGenerator_twoStageUniformAndManualSplitsWork() {
        val uniformShort = AutoChapterGenerator.uniformChapters(600.0)
        assertEquals(6, uniformShort.size)
        assertEquals(0.0, uniformShort.first().startSeconds, 0.001)

        val uniformLong = AutoChapterGenerator.uniformChapters(7200.0)
        assertEquals(10, uniformLong.size)

        val fiveMin = AutoChapterGenerator.splitByInterval(1800.0, 300.0)
        assertEquals(6, fiveMin.size)
        assertEquals(300.0, fiveMin[1].startSeconds, 0.001)

        val eightParts = AutoChapterGenerator.splitIntoParts(2400.0, 8)
        assertEquals(8, eightParts.size)
        assertEquals(300.0, eightParts[1].startSeconds, 0.001)
    }
}
