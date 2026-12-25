package com.aether.player.core.dsa

import com.aether.player.core.model.EpisodeItem
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.core.util.SeriesParser

/**
 * Single-pass O(N) HashMap bucketing index that constructs Folder groups,
 * folder-to-video lookup maps, and TV Series/Season hierarchies simultaneously
 * without repeated scans over large libraries.
 */
data class LibraryGraphSnapshot(
    val folders: List<FolderGroup>,
    val videosByFolder: Map<String, List<VideoItem>>,
    val series: List<SeriesGroup>,
    val episodesBySeries: Map<String, List<VideoItem>>,
)

object LibraryGraphIndex {

    fun build(videos: List<VideoItem>): LibraryGraphSnapshot {
        val folderBuckets = HashMap<String, MutableList<VideoItem>>(32)
        val folderSizes = HashMap<String, Long>(32)
        val folderNewest = HashMap<String, VideoItem>(32)

        val seriesBuckets = HashMap<String, MutableList<EpisodeItem>>(16)
        val seriesDisplayNames = HashMap<String, String>(16)

        // Single O(N) pass for folders AND TV series detection
        for (item in videos) {
            // Folder bucket
            val path = item.folderPath
            folderBuckets.getOrPut(path) { ArrayList() }.add(item)
            folderSizes[path] = (folderSizes[path] ?: 0L) + item.sizeBytes
            val currentNewest = folderNewest[path]
            if (currentNewest == null || item.dateModifiedSec > currentNewest.dateModifiedSec) {
                folderNewest[path] = item
            }

            // Series bucket (videos only)
            if (!item.isAudioOnly) {
                val parsed = SeriesParser.parseEpisodeInfo(item)
                if (parsed != null && parsed.seriesName.length >= 2) {
                    val key = parsed.seriesName.lowercase()
                    seriesDisplayNames.putIfAbsent(key, parsed.seriesName)
                    seriesBuckets.getOrPut(key) { ArrayList() }.add(
                        EpisodeItem(video = item, season = parsed.season, episode = parsed.episode),
                    )
                }
            }
        }

        val folders = ArrayList<FolderGroup>(folderBuckets.size)
        for ((path, items) in folderBuckets) {
            val newest = folderNewest[path]
            val totalSize = folderSizes[path] ?: 0L
            val count = items.size
            val candidateUris = buildList(minOf(count, 6)) {
                newest?.contentUri?.let { add(it) }
                for (v in items) {
                    if (size >= 6) break
                    if (v.contentUri != newest?.contentUri) add(v.contentUri)
                }
            }
            folders.add(
                FolderGroup(
                    folderPath = path,
                    folderName = items.first().folderName,
                    videoCount = count,
                    totalSizeBytes = totalSize,
                    newestDateSec = newest?.dateModifiedSec ?: 0L,
                    previewUri = newest?.contentUri,
                    previewDateModifiedSec = newest?.dateModifiedSec ?: 0L,
                    previewDurationMs = newest?.durationMs ?: 0L,
                    subtitleLabel = "${if (count == 1) "1 item" else "$count items"} · ${Formatters.formatFileSize(totalSize)}",
                    candidateUris = candidateUris,
                ),
            )
        }

        val seriesList = ArrayList<SeriesGroup>(seriesBuckets.size)
        val episodesBySeries = HashMap<String, List<VideoItem>>(seriesBuckets.size)
        for ((key, episodes) in seriesBuckets) {
            if (episodes.size < 2) continue
            val name = seriesDisplayNames[key] ?: continue
            val sorted = episodes.sortedWith(compareBy({ it.season }, { it.episode }))
            val seasonsMap = LinkedHashMap<Int, List<EpisodeItem>>()
            for (ep in sorted) {
                val bucket = seasonsMap.getOrPut(ep.season) { ArrayList() } as MutableList<EpisodeItem>
                bucket.add(ep)
            }
            val newest = sorted.maxByOrNull { it.video.dateModifiedSec }
            val sCount = seasonsMap.size
            val eCount = sorted.size
            seriesList.add(
                SeriesGroup(
                    seriesName = name,
                    seasons = seasonsMap,
                    totalEpisodes = eCount,
                    previewUri = newest?.video?.contentUri,
                    previewDateModifiedSec = newest?.video?.dateModifiedSec ?: 0L,
                    previewDurationMs = newest?.video?.durationMs ?: 0L,
                    newestDateSec = newest?.video?.dateModifiedSec ?: 0L,
                    subtitleLabel = "${if (sCount == 1) "1 season" else "$sCount seasons"} · $eCount episodes",
                ),
            )
            episodesBySeries[name] = sorted.map { it.video }
        }

        return LibraryGraphSnapshot(
            folders = folders,
            videosByFolder = folderBuckets,
            series = seriesList,
            episodesBySeries = episodesBySeries,
        )
    }
}
