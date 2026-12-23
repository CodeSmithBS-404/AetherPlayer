package com.aether.player.core.dsa

import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DsaLayerTest {

    private fun sampleItem(
        id: String,
        title: String,
        displayName: String = "$title.mkv",
        folderPath: String = "/storage/Movies",
        folderName: String = "Movies",
        durationMs: Long = 60_000L,
        sizeBytes: Long = 100L,
        width: Int = 1920,
        height: Int = 1080,
        dateMod: Long = 1000L,
        lastPlayedMs: Long = 0L,
        isAudio: Boolean = false,
    ) = VideoItem(
        mediaKey = id,
        contentUri = "content://media/$id",
        filePath = "$folderPath/$displayName",
        title = title,
        displayName = displayName,
        folderPath = folderPath,
        folderName = folderName,
        durationMs = durationMs,
        sizeBytes = sizeBytes,
        width = width,
        height = height,
        mimeType = if (isAudio) "audio/mpeg" else "video/x-matroska",
        dateAddedSec = dateMod,
        dateModifiedSec = dateMod,
        lastPlayedMs = lastPlayedMs,
        isAudioOnly = isAudio,
    )

    @Test
    fun trie_prefixAndMultiTokenSearch() {
        val items = listOf(
            sampleItem("1", "Interstellar 4K Remux", folderName = "SciFi"),
            sampleItem("2", "Inception 1080p", folderName = "SciFi"),
            sampleItem("3", "Dune Part Two", folderName = "Movies"),
        )
        val trie = MediaSearchTrie<VideoItem>(
            idSelector = { it.mediaKey },
            textSelector = { "${it.title} ${it.folderName}" },
        ).build(items)

        assertEquals(listOf("1"), trie.search("inter").map { it.mediaKey })
        assertEquals(listOf("1", "2").toSet(), trie.search("sci").map { it.mediaKey }.toSet())
        assertEquals(listOf("2"), trie.search("inc 108").map { it.mediaKey })
        assertTrue(trie.search("nonexistent").isEmpty())
        assertEquals(3, trie.search("   ").size)
    }

    @Test
    fun lruCache_evictsLeastRecentlyUsed() {
        val cache = MediaLruCache<String, Int>(capacity = 2)
        cache.put("a", 1)
        cache.put("b", 2)
        // Access "a" so "b" becomes LRU
        assertEquals(1, cache.get("a"))
        cache.put("c", 3)

        assertNull(cache.get("b"))
        assertEquals(1, cache.get("a"))
        assertEquals(3, cache.get("c"))
        assertEquals(2, cache.size())
    }

    @Test
    fun topKHeap_returnsTopKDescendingWithoutFullSort() {
        val items = (1..20).map { i -> sampleItem("$i", "Video $i", lastPlayedMs = i * 100L) }
        val top3 = TopKMediaHeap.selectTopK(items, k = 3) { it.lastPlayedMs }
        assertEquals(listOf("20", "19", "18"), top3.map { it.mediaKey })
        assertTrue(TopKMediaHeap.selectTopK(items, k = 0) { it.lastPlayedMs }.isEmpty())
    }

    @Test
    fun libraryGraphIndex_groupsFoldersAndTvSeriesInSinglePass() {
        val items = listOf(
            sampleItem("1", "Andor S01E01", displayName = "Andor.S01E01.1080p.mkv", folderPath = "/Shows/Andor", folderName = "Andor", sizeBytes = 500),
            sampleItem("2", "Andor S01E02", displayName = "Andor.S01E02.1080p.mkv", folderPath = "/Shows/Andor", folderName = "Andor", sizeBytes = 700),
            sampleItem("3", "Random Clip", displayName = "clip.mp4", folderPath = "/DCIM", folderName = "DCIM", sizeBytes = 100),
            sampleItem("4", "Track One", displayName = "song.flac", folderPath = "/Music", folderName = "Music", isAudio = true),
        )
        val snap = LibraryGraphIndex.build(items)
        assertEquals(3, snap.folders.size)
        assertEquals(1, snap.series.size)
        assertEquals("Andor", snap.series.first().seriesName)
        assertEquals(2, snap.series.first().totalEpisodes)
        assertEquals(1200L, snap.folders.first { it.folderName == "Andor" }.totalSizeBytes)
    }

    @Test
    fun ringBuffer_smoothsOutliersAndWrapsAround() {
        val buf = FrameAspectRingBuffer(capacity = 5)
        buf.push(1.78f, 0.0f)
        buf.push(1.77f, 0.01f)
        buf.push(0.56f, 0.65f) // Outlier transient frame
        buf.push(1.79f, 0.0f)
        buf.push(1.78f, 0.02f)

        val median = buf.medianAspect()
        assertNotNull(median)
        assertEquals(1.78f, median!!, 0.02f)

        // Wrap around overwrite
        buf.push(2.39f, 0.25f)
        assertEquals(5, buf.size())
    }

    @Test
    fun globalMediaSorter_supportsAllFieldsAndDirections() {
        val items = listOf(
            sampleItem("a", "Zeta", sizeBytes = 100, durationMs = 300, width = 1280, height = 720, dateMod = 10),
            sampleItem("b", "Alpha", sizeBytes = 500, durationMs = 100, width = 3840, height = 2160, dateMod = 30),
            sampleItem("c", "Mid", sizeBytes = 250, durationMs = 200, width = 1920, height = 1080, dateMod = 20),
        )

        assertEquals(
            listOf("b", "c", "a"),
            GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.NAME, SortDirection.ASC)).map { it.mediaKey },
        )
        assertEquals(
            listOf("b", "c", "a"),
            GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.FILE_SIZE, SortDirection.DESC)).map { it.mediaKey },
        )
        assertEquals(
            listOf("b", "c", "a"),
            GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.DURATION, SortDirection.ASC)).map { it.mediaKey },
        )
        assertEquals(
            listOf("b", "c", "a"),
            GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.RESOLUTION_TYPE, SortDirection.DESC)).map { it.mediaKey },
        )
        assertEquals(
            listOf("a", "c", "b"),
            GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.DATE_MODIFIED, SortDirection.ASC)).map { it.mediaKey },
        )
    }
}
