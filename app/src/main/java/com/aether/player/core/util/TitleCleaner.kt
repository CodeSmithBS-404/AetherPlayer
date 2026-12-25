package com.aether.player.core.util

/**
 * Formats noisy release filenames (e.g., `Heart.Of.The.Beast.2026.1080p.WEBRip.x264-YTS.mkv`)
 * into clean cinema display titles (`Heart of the Beast (2026)`), preserving the raw
 * filename separately for File Info / Codec Inspector.
 * Guards against duplicate `(YYYY) (YYYY)` years cleanly.
 */
object TitleCleaner {

    private val bracketGroupRegex = Regex("""\[[^\]]*\]|\([^)]*(?:1080p|720p|2160p|4k|x264|x265|hevc|webrip|bluray)[^)]*\)""", RegexOption.IGNORE_CASE)
    private val releaseTagRegex = Regex(
        """\b(2160p|1080p|720p|480p|360p|4k|8k|uhd|hdr10\+?|hdr|dv|dovi|dolby\s*vision|web[-.\s]?dl|web[-.\s]?rip|blu[-.\s]?ray|bdrip|brrip|hdrip|dvdrip|remux|x264|x265|h\.?264|h\.?265|hevc|av1|vp9|10bit|8bit|aac\d?\.?\d?|ac3|eac3|ddp\d?\.?\d?|dd\d?\.?\d?|dts(-hd)?|truehd|atmos|flac|opus|mp3|dual[-.\s]?audio|multi|subbed|esub|yts|rarbg|yify|amzn|nf|dsnp|hmax|atvp|proper|repack|extended|unrated|directors\.?cut)\b.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val duplicateParenYearRegex = Regex("""(\((19\d{2}|20\d{2})\))(?:\s*\1)+""")
    private val duplicateBareYearRegex = Regex("""\b(19\d{2}|20\d{2})\b(?:\s+\(?\1\)?)+""")
    private val parenYearRegex = Regex("""\((19\d{2}|20\d{2})\)""")
    private val yearRegex = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val trailingGroupRegex = Regex("""-[A-Za-z0-9]{2,12}$""")
    private val minorWords = setOf("of", "the", "a", "an", "and", "or", "in", "on", "at", "to", "for", "by", "vs")

    fun cleanTitle(rawNameOrTitle: String): String {
        val withoutExt = rawNameOrTitle.substringBeforeLast('.', rawNameOrTitle)
        var text = withoutExt
            .replace(bracketGroupRegex, " ")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(duplicateParenYearRegex, "$1")
            .replace(duplicateBareYearRegex, "$1")
            .trim()

        // Prefer an explicit (YYYY) release year if present; otherwise pick the release year before tags
        val explicitParenYear = parenYearRegex.findAll(text).lastOrNull()
        val bareYear = yearRegex.findAll(text).firstOrNull { it.range.first > 2 }
        val chosenYearMatch = when {
            explicitParenYear != null && explicitParenYear.range.first > 2 -> explicitParenYear
            else -> bareYear
        }
        val year = chosenYearMatch?.let { m ->
            if (m.groupValues.size > 1 && m.groupValues[1].isNotEmpty()) m.groupValues[1] else m.value
        }

        if (chosenYearMatch != null && chosenYearMatch.range.first > 2) {
            text = text.substring(0, chosenYearMatch.range.first).trim()
        } else {
            text = text.replace(releaseTagRegex, " ")
        }

        text = text
            .replace(trailingGroupRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '_', '.', '(', ')')

        if (text.length < 2) {
            return withoutExt
                .replace('.', ' ')
                .replace('_', ' ')
                .replace(duplicateParenYearRegex, "$1")
                .trim()
                .ifBlank { rawNameOrTitle }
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
            .replace(duplicateParenYearRegex, "$1")
            .trim()

        val result = if (year != null && !parenYearRegex.containsMatchIn(titled) && !titled.contains(year)) {
            "$titled ($year)"
        } else {
            titled
        }
        return result.replace(duplicateParenYearRegex, "$1").trim()
    }
}
