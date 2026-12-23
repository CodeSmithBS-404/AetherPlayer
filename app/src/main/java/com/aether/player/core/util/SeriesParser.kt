package com.aether.player.core.util

import com.aether.player.core.model.EpisodeItem
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.VideoItem

/**
 * Off-main-thread regex helpers for Smart TV Series / Season auto-grouping
 * and MKV Intro/Outro chapter auto-detection.
 */
object SeriesParser {

    private val seasonEpisodePatterns = listOf(
        // Show.Name.S01E02.1080p.mkv or Show Name S1 E2
        Regex("""^(.*?)[.\s_-]+[Ss](\d{1,2})[\s._-]*[Ee](\d{1,3})\b"""),
        // Show Name 1x02
        Regex("""^(.*?)[.\s_-]+(\d{1,2})x(\d{1,3})\b"""),
        // [Group] Show Name - 04 (1080p)
        Regex("""^(?:\[[^\]]+\]\s*)?(.+?)\s+-\s+(\d{1,3})(?:\s|\[|\(|$)"""),
        // Show Name Episode 04 / Ep 4
        Regex("""^(.*?)[.\s_-]+(?:[Ee]pisode|[Ee]p)\.?\s*(\d{1,3})\b"""),
    )

    private val skipChapterRegex = Regex(
        """\b(op|opening|intro|ed|ending|outro|recap|preview|next\s+episode|credits)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isSkipChapterTitle(title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return false
        return skipChapterRegex.containsMatchIn(trimmed)
    }

    fun groupIntoSeries(videos: List<VideoItem>): List<SeriesGroup> {
        val episodesBySeries = LinkedHashMap<String, MutableList<EpisodeItem>>()

        for (video in videos) {
            val parsed = parseEpisode(video.displayName.substringBeforeLast('.'))
                ?: parseEpisode(video.title)
                ?: continue
            val (rawSeries, season, episode) = parsed
            val cleanName = cleanSeriesName(rawSeries)
            if (cleanName.length < 2) continue
            val bucket = episodesBySeries.getOrPut(cleanName.lowercase()) { mutableListOf() }
            bucket.add(EpisodeItem(video = video, season = season, episode = episode))
        }

        // Only surface series that have at least 2 episodes or clear SxxExx structure
        return episodesBySeries.entries
            .mapNotNull { (_, items) ->
                if (items.size < 2) return@mapNotNull null
                val firstTitle = parseEpisode(items.first().video.displayName.substringBeforeLast('.'))?.first
                    ?: parseEpisode(items.first().video.title)?.first
                    ?: return@mapNotNull null
                val seasons = items
                    .sortedWith(compareBy({ it.season }, { it.episode }))
                    .groupBy { it.season }
                    .toSortedMap()
                val newest = items.maxByOrNull { it.video.dateModifiedSec }
                SeriesGroup(
                    seriesName = cleanSeriesName(firstTitle),
                    seasons = seasons,
                    totalEpisodes = items.size,
                    previewUri = newest?.video?.contentUri,
                    newestDateSec = newest?.video?.dateModifiedSec ?: 0L,
                )
            }
            .sortedByDescending { it.newestDateSec }
    }

    private fun parseEpisode(raw: String): Triple<String, Int, Int>? {
        val text = raw.trim()
        seasonEpisodePatterns[0].find(text)?.let { m ->
            return Triple(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        seasonEpisodePatterns[1].find(text)?.let { m ->
            return Triple(m.groupValues[1], m.groupValues[2].toInt(), m.groupValues[3].toInt())
        }
        seasonEpisodePatterns[2].find(text)?.let { m ->
            return Triple(m.groupValues[1], 1, m.groupValues[2].toInt())
        }
        seasonEpisodePatterns[3].find(text)?.let { m ->
            return Triple(m.groupValues[1], 1, m.groupValues[2].toInt())
        }
        return null
    }

    private fun cleanSeriesName(raw: String): String = raw
        .replace(Regex("""\[[^\]]*]"""), " ")
        .replace('.', ' ')
        .replace('_', ' ')
        .replace(Regex("""\s+"""), " ")
        .trim()
        .trim('-', ' ')
}
