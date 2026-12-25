package com.aether.player

import com.aether.player.core.dsa.GlobalMediaSorter
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.NaturalSortComparator
import com.aether.player.data.subtitles.OnlineSubtitleService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.io.File

class V22UpgradeTest {

    @Test
    fun naturalSort_ordersEpisodesAndNumbersCorrectly() {
        val input = listOf(
            "Show.S01E10.mkv",
            "Show.S01E02.mkv",
            "Show.S01E01.mkv",
            "Show.S01E09.mkv",
            "Episode 10.mp4",
            "Episode 2.mp4",
            "Episode 1.mp4",
        )
        val sorted = input.sortedWith(NaturalSortComparator)
        assertEquals(
            listOf(
                "Episode 1.mp4",
                "Episode 2.mp4",
                "Episode 10.mp4",
                "Show.S01E01.mkv",
                "Show.S01E02.mkv",
                "Show.S01E09.mkv",
                "Show.S01E10.mkv",
            ),
            sorted,
        )
    }

    @Test
    fun globalMediaSorter_usesNaturalNumericOrderForNameSort() {
        fun vid(name: String) = VideoItem(
            mediaKey = name, contentUri = "content://x/$name", filePath = "/tmp/$name",
            title = name, displayName = name, folderPath = "/f", folderName = "Season 1",
            durationMs = 1000L, sizeBytes = 1000L, width = 1920, height = 1080,
            mimeType = "video/mp4", dateAddedSec = 1L, dateModifiedSec = 1L,
        )
        val items = listOf(vid("S01E10.mkv"), vid("S01E2.mkv"), vid("S01E1.mkv"), vid("S01E9.mkv"))
        val sorted = GlobalMediaSorter.sortMedia(items, GlobalSortConfig(GlobalSortField.NAME, SortDirection.ASC))
        assertEquals(listOf("S01E1.mkv", "S01E2.mkv", "S01E9.mkv", "S01E10.mkv"), sorted.map { it.displayName })
    }

    @Test
    fun openSubtitlesHash_computes16HexCharsForValidFile() {
        val temp = File.createTempFile("aether_hash_test", ".mkv")
        try {
            temp.writeBytes(ByteArray(200_000) { (it % 251).toByte() })
            val hash = OnlineSubtitleService.computeOpenSubtitlesHash(temp.absolutePath)
            assertNotNull(hash)
            assertEquals(16, hash!!.length)
        } finally {
            temp.delete()
        }
    }
}
