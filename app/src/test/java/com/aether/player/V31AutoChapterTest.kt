package com.aether.player

import com.aether.player.core.nativebridge.AetherNativeBridge
import com.aether.player.player.AutoChapterGenerator
import com.aether.player.player.AutoChapterGenerator.FrameSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class V31AutoChapterTest {

    private fun histWithPeak(bin: Int): FloatArray = FloatArray(16).also { it[bin.coerceIn(0, 15)] = 1f }

    @Test
    fun scoreFrameLumaAndHist_cropsLetterboxBars() {
        val w = 16
        val h = 20
        val pixels = IntArray(w * h) { idx ->
            val y = idx / w
            // Top/bottom 20% pure black letterbox bars; center pure white
            if (y < 4 || y >= 16) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
        }
        val hist = FloatArray(16)
        val mean = AetherNativeBridge.scoreFrameLumaAndHist(pixels, w, h, hist)
        assertTrue("Expected bright inner mean luma ignoring letterbox bars, got $mean", mean > 0.85f)
        assertTrue(hist[15] > 0.80f)
    }

    @Test
    fun detectChapters_shortVideoReturnsEmpty() {
        val samples = listOf(FrameSample(0.0, 0.5f, histWithPeak(8)))
        assertTrue(AutoChapterGenerator.detectChaptersFromSamples(samples, 120.0).isEmpty())
    }

    @Test
    fun detectChapters_detectsBreaksRespectingEdgesAndSpacing() {
        val samples = listOf(
            FrameSample(0.0, 0.5f, histWithPeak(8)),
            FrameSample(20.0, 0.01f, histWithPeak(0)),   // Ignored (< 45s)
            FrameSample(120.0, 0.02f, histWithPeak(0)),  // Strong break #1
            FrameSample(140.0, 0.01f, histWithPeak(0)),  // Suppressed (< 90s from 120s)
            FrameSample(260.0, 0.7f, histWithPeak(14)),  // Strong break #2
            FrameSample(410.0, 0.03f, histWithPeak(1)),  // Strong break #3
            FrameSample(580.0, 0.01f, histWithPeak(0)),  // Ignored (last 45s of 600s)
        )
        val chapters = AutoChapterGenerator.detectChaptersFromSamples(samples, 600.0)
        assertEquals(4, chapters.size)
        assertEquals(0.0, chapters[0].startSeconds, 0.001)
        assertEquals("Chapter 1 · Opening", chapters[0].title)
        assertEquals(120.0, chapters[1].startSeconds, 0.001)
        assertEquals(260.0, chapters[2].startSeconds, 0.001)
        assertEquals(410.0, chapters[3].startSeconds, 0.001)
    }

    @Test
    fun detectChapters_uniformFallbackWhenFewStrongBreaks() {
        val samples = listOf(
            FrameSample(0.0, 0.5f, histWithPeak(8)),
            FrameSample(100.0, 0.51f, histWithPeak(8)),
            FrameSample(200.0, 0.49f, histWithPeak(8)),
        )
        val chapters = AutoChapterGenerator.detectChaptersFromSamples(samples, 600.0)
        assertEquals(6, chapters.size)
        assertEquals(0.0, chapters[0].startSeconds, 0.001)
        assertEquals("Chapter 1 · Opening", chapters[0].title)
        assertEquals(100.0, chapters[1].startSeconds, 0.001)
    }
}
