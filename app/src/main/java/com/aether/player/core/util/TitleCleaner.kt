package com.aether.player.core.util

/**
 * Formats noisy release filenames (e.g., `Heart.Of.The.Beast.2026.1080p.WEBRip.x264-YTS.mkv`)
 * into clean cinema display titles (`Heart of the Beast (2026)`), preserving the raw
 * filename separately for File Info / Codec Inspector.
 */
object TitleCleaner {

    private val bracketGroupRegex = Regex("""\[[^\]]*\]|\([^)]*(?:1080p|720p|2160p|4k|x264|x265|hevc|webrip|bluray)[^)]*\)""", RegexOption.IGNORE_CASE)
    private val releaseTagRegex = Regex(
        """\b(2160p|1080p|720p|480p|360p|4k|8k|uhd|hdr10\+?|hdr|dv|dovi|dolby\s*vision|web[-.\s]?dl|web[-.\s]?rip|blu[-.\s]?ray|bdrip|brrip|hdrip|dvdrip|remux|x264|x265|h\.?264|h\.?265|hevc|av1|vp9|10bit|8bit|aac\d?\.?\d?|ac3|eac3|ddp\d?\.?\d?|dd\d?\.?\d?|dts(-hd)?|truehd|atmos|flac|opus|mp3|dual[-.\s]?audio|multi|subbed|esub|yts|rarbg|yify|amzn|nf|dsnp|hmax|atvp|proper|repack|extended|unrated|directors\.?cut)\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val yearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val trailingGroupRegex = Regex("""-[A-Za-z0-9]{2,12}$""")
    private val minorWords = setOf("of", "the", "a", "an", "and", "or", "in", "on", "at", "to", "for", "by", "vs")

    fun cleanTitle(rawNameOrTitle: String): String {
        val withoutExt = rawNameOrTitle.substringBeforeLast('.', rawNameOrTitle)
        var text = withoutExt
            .replace(bracketGroupRegex, " ")
            .replace('.', ' ')
            .replace('_', ' ')
            .trim()

        // Preserve year if present before cutting release tags
        val yearMatch = yearRegex.find(text)
        val year = yearMatch?.value
        if (yearMatch != null && yearMatch.range.first > 2) {
            text = text.substring(0, yearMatch.range.first).trim()
        } else {
            text = text.replace(releaseTagRegex, " ")
        }

        text = text
            .replace(trailingGroupRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '_', '.', '(', ')')

        if (text.length < 2) {
            return withoutExt.replace('.', ' ').replace('_', ' ').trim().ifBlank { rawNameOrTitle }
        }

        val titled = text.split(' ')
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, word ->
                val lower = word.lowercase()
                when {
                    idx > 0 && lower in minorWords -> lower
                    word.all { it.isUpperCase() } && word.length in 2..4 -> word // Keep acronyms like "II", "USA", "FBI"
                    else -> lower.replaceFirstChar { it.uppercaseChar() }
                }
            }
            .joinToString(" ")

        return if (year != null && !titled.contains(year)) {
            "$titled ($year)"
        } else {
            titled
        }
    }
}
