package com.aether.player

import com.aether.player.core.dsa.ChapterSegmentIndex
import com.aether.player.core.dsa.GlobalMediaSorter
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoItem
import com.aether.player.core.nativebridge.AetherNativeBridge
import com.aether.player.player.VulkanNeuralEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V29ArchitectureTest {

    private fun makeVideo(key: String, name: String, sizeBytes: Long) = VideoItem(
        mediaKey = key,
        contentUri = "content://test/$key",
        filePath = "/movies/$name",
        displayName = name,
        title = name.substringBeforeLast('.'),
        folderName = "Movies",
        folderPath = "/movies",
        durationMs = 60_000L,
        sizeBytes = sizeBytes,
        width = 1920,
        height = 1080,
        dateAddedSec = 100L,
        dateModifiedSec = 100L,
        mimeType = "video/x-matroska",
    )

    @Test
    fun nativeBridge_fallsBackSafelyOnJvm() {
        val validation = AetherNativeBridge.validateSurface(null)
        assertFalse(validation.isValid)
        assertTrue(AetherNativeBridge.monotonicNanos() > 0L)
        assertTrue(AetherNativeBridge.banner().isNotBlank())
    }

    @Test
    fun chapterSegmentIndex_binarySearchFindsBoundaries() {
        val chapters = listOf(
            ChapterInfo(0, "Opening", 0.0),
            ChapterInfo(1, "Act I", 90.0),
            ChapterInfo(2, "Act II", 300.0),
            ChapterInfo(3, "Ending", 600.0),
        )
        val index = ChapterSegmentIndex(chapters)
        assertEquals(0, index.findChapterPosition(0.0))
        assertEquals(0, index.findChapterPosition(89.9))
        assertEquals(1, index.findChapterPosition(90.0))
        assertEquals(2, index.findChapterPosition(450.0))
        assertEquals(3, index.findChapterPosition(999.0))
        assertEquals("Act II", index.nextChapterAfter(120.0)?.title)
        assertEquals("Opening", index.previousChapterBefore(1)?.title)
        assertNotNull(index.findChapter(300.0))
    }

    @Test
    fun heapSortMedia_ordersBySizeAndName() {
        val a = makeVideo("a", "b.mkv", 500L)
        val b = makeVideo("b", "a.mkv", 1500L)
        val c = makeVideo("c", "c.mkv", 100L)

        val bySizeDesc = GlobalMediaSorter.heapSortMedia(
            listOf(a, b, c),
            GlobalSortConfig(GlobalSortField.FILE_SIZE, SortDirection.DESC),
        )
        assertEquals(listOf("b", "a", "c"), bySizeDesc.map { it.mediaKey })

        val byNameAsc = GlobalMediaSorter.heapSortMedia(
            listOf(a, b, c),
            GlobalSortConfig(GlobalSortField.NAME, SortDirection.ASC),
        )
        assertEquals(listOf("b", "a", "c"), byNameAsc.map { it.mediaKey })
    }

    @Test
    fun vulkanNeuralEngine_triggersPrefetchAfter85PercentAndAdaptsCache() {
        assertFalse(VulkanNeuralEngine.shouldPrefetchNext(80.0, 100.0))
        assertTrue(VulkanNeuralEngine.shouldPrefetchNext(86.0, 100.0))
        assertEquals(128, VulkanNeuralEngine.recommendedCacheMb(128, isThermalHot = false))
        assertEquals(64, VulkanNeuralEngine.recommendedCacheMb(128, isThermalHot = true))
        VulkanNeuralEngine.updateTelemetry(
            computeApi = "Vulkan (gpu-next)",
            activePreset = UpscalePreset.AI_CINEMA,
            sourceWidth = 1280,
            sourceHeight = 720,
            displayWidth = 2160,
            displayHeight = 3840,
            prefetchActive = true,
            cacheHeadroomMb = 128,
        )
        assertTrue(VulkanNeuralEngine.telemetry.value.upscaleMultiplier.contains("x"))
        assertTrue(VulkanNeuralEngine.telemetry.value.prefetchActive)
    }
}
