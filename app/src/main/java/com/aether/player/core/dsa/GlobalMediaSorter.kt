package com.aether.player.core.dsa

import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.NaturalSortComparator

/**
 * Memoized multi-key sorter running Kotlin's stable TimSort with [NaturalSortComparator]
 * so `S01E01`..`S01E09`..`S01E10` and `Episode 2` vs `Episode 10` always sort in true numeric order.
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
            val strKey = if (useStringKey) item.displayName.ifBlank { item.title } else ""
            keyed.add(IndexedKey(item, longKey, strKey))
        }

        val comparator = if (useStringKey) {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<VideoItem>> { a, b -> NaturalSortComparator.compare(a.strKey, b.strKey) }
            } else {
                Comparator<IndexedKey<VideoItem>> { a, b -> NaturalSortComparator.compare(b.strKey, a.strKey) }
            }
        } else {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<VideoItem>> { a, b ->
                    val primary = a.longKey.compareTo(b.longKey)
                    if (primary != 0) primary else NaturalSortComparator.compare(
                        a.item.displayName.ifBlank { a.item.title },
                        b.item.displayName.ifBlank { b.item.title },
                    )
                }
            } else {
                Comparator<IndexedKey<VideoItem>> { a, b ->
                    val primary = b.longKey.compareTo(a.longKey)
                    if (primary != 0) primary else NaturalSortComparator.compare(
                        a.item.displayName.ifBlank { a.item.title },
                        b.item.displayName.ifBlank { b.item.title },
                    )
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
            val strKey = if (useStringKey) folder.folderName else ""
            IndexedKey(folder, longKey, strKey)
        }.toMutableList()

        val comparator = if (useStringKey) {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<FolderGroup>> { a, b -> NaturalSortComparator.compare(a.strKey, b.strKey) }
            } else {
                Comparator<IndexedKey<FolderGroup>> { a, b -> NaturalSortComparator.compare(b.strKey, a.strKey) }
            }
        } else {
            if (config.direction == SortDirection.ASC) {
                Comparator<IndexedKey<FolderGroup>> { a, b ->
                    val primary = a.longKey.compareTo(b.longKey)
                    if (primary != 0) primary else NaturalSortComparator.compare(a.item.folderName, b.item.folderName)
                }
            } else {
                Comparator<IndexedKey<FolderGroup>> { a, b ->
                    val primary = b.longKey.compareTo(a.longKey)
                    if (primary != 0) primary else NaturalSortComparator.compare(a.item.folderName, b.item.folderName)
                }
            }
        }
        keyed.sortWith(comparator)
        return List(keyed.size) { keyed[it].item }
    }

    /**
     * Explicit binary-heap (`PriorityQueue`) O(N log N) sort for fast Date/Size/Duration/Name ordering.
     */
    fun heapSortMedia(items: List<VideoItem>, config: GlobalSortConfig): List<VideoItem> {
        if (items.size <= 1) return items
        val comparator = Comparator<VideoItem> { a, b ->
            val primary = when (config.field) {
                GlobalSortField.NAME -> NaturalSortComparator.compare(
                    a.displayName.ifBlank { a.title },
                    b.displayName.ifBlank { b.title },
                )
                GlobalSortField.DATE_MODIFIED -> a.dateModifiedSec.compareTo(b.dateModifiedSec)
                GlobalSortField.FILE_SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                GlobalSortField.DURATION -> a.durationMs.compareTo(b.durationMs)
                GlobalSortField.RESOLUTION_TYPE -> resolutionTypeRank(a).compareTo(resolutionTypeRank(b))
            }
            val signed = if (config.direction == SortDirection.ASC) primary else -primary
            if (signed != 0) signed else NaturalSortComparator.compare(
                a.displayName.ifBlank { a.title },
                b.displayName.ifBlank { b.title },
            )
        }
        val heap = java.util.PriorityQueue(items.size, comparator)
        heap.addAll(items)
        val out = ArrayList<VideoItem>(items.size)
        while (heap.isNotEmpty()) {
            out.add(heap.poll()!!)
        }
        return out
    }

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
