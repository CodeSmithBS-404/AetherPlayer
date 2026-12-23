package com.aether.player.core.dsa

import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem

/**
 * Memoized multi-key sorter running Kotlin's stable TimSort over precomputed sort keys
 * so re-ordering thousands of videos, music tracks, folders, or search results is
 * instantaneous with zero per-comparison string allocations.
 */
object GlobalMediaSorter {

    private class IndexedKey<T>(
        val item: T,
        val longKey: Long,
        val strKey: String,
    )

    fun sortMedia(items: List<VideoItem>, config: GlobalSortConfig): List<VideoItem> {
        if (items.size <= 1) return items
        val useStringKey = config.field == GlobalSortField.NAME
        val keyed = ArrayList<IndexedKey<VideoItem>>(items.size)

        for (item in items) {
            val longKey = when (config.field) {
                GlobalSortField.NAME -> 0L
                GlobalSortField.DATE_MODIFIED -> item.dateModifiedSec
                GlobalSortField.FILE_SIZE -> item.sizeBytes
                GlobalSortField.DURATION -> item.durationMs
                GlobalSortField.RESOLUTION_TYPE -> resolutionTypeRank(item)
            }
            val strKey = if (useStringKey) item.titleLower else ""
            keyed.add(IndexedKey(item, longKey, strKey))
        }

        val comparator = if (useStringKey) {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<VideoItem>> { a, b -> a.strKey.compareTo(b.strKey) }
            } else {
                Comparator<IndexedKey<VideoItem>> { a, b -> b.strKey.compareTo(a.strKey) }
            }
        } else {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<VideoItem>> { a, b ->
                    val primary = a.longKey.compareTo(b.longKey)
                    if (primary != 0) primary else a.item.titleLower.compareTo(b.item.titleLower)
                }
            } else {
                Comparator<IndexedKey<VideoItem>> { a, b ->
                    val primary = b.longKey.compareTo(a.longKey)
                    if (primary != 0) primary else a.item.titleLower.compareTo(b.item.titleLower)
                }
            }
        }

        keyed.sortWith(comparator)
        return List(keyed.size) { keyed[it].item }
    }

    fun sortFolders(folders: List<FolderGroup>, config: GlobalSortConfig): List<FolderGroup> {
        if (folders.size <= 1) return folders
        val useStringKey = config.field == GlobalSortField.NAME
        val keyed = folders.map { folder ->
            val longKey = when (config.field) {
                GlobalSortField.NAME -> 0L
                GlobalSortField.DATE_MODIFIED -> folder.newestDateSec
                GlobalSortField.FILE_SIZE -> folder.totalSizeBytes
                GlobalSortField.DURATION, GlobalSortField.RESOLUTION_TYPE -> folder.videoCount.toLong()
            }
            val strKey = if (useStringKey) folder.folderName.lowercase() else ""
            IndexedKey(folder, longKey, strKey)
        }.toMutableList()

        val comparator = if (useStringKey) {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<FolderGroup>> { a, b -> a.strKey.compareTo(b.strKey) }
            } else {
                Comparator<IndexedKey<FolderGroup>> { a, b -> b.strKey.compareTo(a.strKey) }
            }
        } else {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<FolderGroup>> { a, b -> a.longKey.compareTo(b.longKey) }
            } else {
                Comparator<IndexedKey<FolderGroup>> { a, b -> b.longKey.compareTo(a.longKey) }
            }
        }
        keyed.sortWith(comparator)
        return List(keyed.size) { keyed[it].item }
    }

    /**
     * Ranks videos by pixel area (plus container tie-breaker) and places audio-only
     * tracks in a predictable tier below video resolutions.
     */
    private fun resolutionTypeRank(item: VideoItem): Long {
        if (item.isAudioOnly) {
            return when (item.extension) {
                "FLAC", "WAV" -> 3L
                "OPUS", "M4A", "AAC" -> 2L
                else -> 1L
            }
        }
        val pixels = item.width.toLong() * item.height.toLong()
        return 100L + pixels
    }
}
