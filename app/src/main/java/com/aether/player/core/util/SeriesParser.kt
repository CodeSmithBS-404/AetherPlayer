package com.aether.player.core.util

import com.aether.player.core.model.EpisodeItem
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.VideoItem

data class ParsedEpisode(
    val seriesName: String,
    val season: Int,
    val episode: Int,
)

/**
 * Off-main-thread regex helpers for Smart TV Series / Season auto-grouping,
 * audio-only classification, and MKV Intro/Outro chapter auto-detection.
 */
object SeriesParser {

    private val audioExtensions = setOf(
        "mp3", "flac", "m4a", "aac", "wav", "ogg", "opus", "wma", "alac", "aiff", "ape", "mka",
    )

    private val portraitFolderHint = Regex(
        """(reel|reels|short|shorts|tiktok|story|stories|status|snap|vertical|portrait)""",
        RegexOption.IGNORE_CASE,
    )

    private val seasonEpisodePatterns = listOf(
        Regex("""^(.*?)[.\s_-]+[Ss](\d{1,2})[\s._-]*[Ee](\d{1,3})\b"""),
        Regex("""^(.*?)[.\s_-]+(\d{1,2})x(\d{1,3})\b"""),
        Regex("""^(?:\[[^\]]+\]\s*)?(.+?)\s+-\s+(\d{1,3})(?:\s|\[|\(|$)"""),
        Regex("""^(.*?)[.\s_-]+(?:[Ee]pisode|[Ee]p)\.?\s*(\d{1,3})\b"""),
    )

    private val skipChapterRegex = Regex(
        """\b(op|opening|intro|ed|ending|outro|recap|preview|next\s+episode|credits)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun isAudioOnlyPathOrUri(pathOrUri: String, mimeType: String? = null): Boolean {
        if (!mimeType.isNullOrBlank() && mimeType.startsWith("audio/", ignoreCase = true)) {
            return true
        }
        val clean = pathOrUri.substringBefore('?').substringBefore('#')
        val ext = clean.substringAfterLast('.', "").lowercase()
        return ext in audioExtensions
    }

    fun isPortraitFolderHint(folderNameOrPath: String): Boolean =
        portraitFolderHint.containsMatchIn(folderNameOrPath)

    fun isSkipChapterTitle(title: String): Boolean {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return false
        return skipChapterRegex.containsMatchIn(trimmed)
    }

    fun parseEpisodeInfo(video: VideoItem): ParsedEpisode? {
        val parsed = parseEpisode(video.displayName.substringBeforeLast('.'))
            ?: parseEpisode(video.title)
            ?: return null
        val clean = cleanSeriesName(parsed.first)
        if (clean.length < 2) return null
        return ParsedEpisode(seriesName = clean, season = parsed.second, episode = parsed.third)
    }

    fun groupIntoSeries(videos: List<VideoItem>): List<SeriesGroup> {
        val episodesBySeries = LinkedHashMap<String, MutableList<EpisodeItem>>()
        val names = LinkedHashMap<String, String>()

        for (video in videos) {
            if (video.isAudioOnly) continue
            val parsed = parseEpisodeInfo(video) ?: continue
            val key = parsed.seriesName.lowercase()
            names.putIfAbsent(key, parsed.seriesName)
            episodesBySeries.getOrPut(key) { mutableListOf() }
                .add(EpisodeItem(video = video, season = parsed.season, episode = parsed.episode))
        }

        return episodesBySeries.entries
            .mapNotNull { (key, items) ->
                if (items.size < 2) return@mapNotNull null
                val seasons = items
                    .sortedWith(compareBy({ it.season }, { it.episode }))
                    .groupBy { it.season }
                    .toSortedMap()
                val newest = items.maxByOrNull { it.video.dateModifiedSec }
                val sCount = seasons.size
                val eCount = items.size
                SeriesGroup(
                    seriesName = names[key] ?: return@mapNotNull null,
                    seasons = seasons,
                    totalEpisodes = eCount,
                    previewUri = newest?.video?.contentUri,
                    newestDateSec = newest?.video?.dateModifiedSec ?: 0L,
                    subtitleLabel = "${if (sCount == 1) "1 season" else "$sCount seasons"} · $eCount episodes",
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
