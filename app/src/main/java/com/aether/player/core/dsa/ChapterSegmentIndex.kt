package com.aether.player.core.dsa

import com.aether.player.core.model.ChapterInfo

/**
 * O(log N) binary-search index over sorted chapter timestamp intervals for
 * instant chapter boundary lookups during 120Hz scrubbing and chapter skips.
 */
class ChapterSegmentIndex(chapters: List<ChapterInfo>) {

    private val sorted: List<ChapterInfo> = chapters.sortedBy { it.startSeconds }
    val size: Int get() = sorted.size

    /** Returns the list position of the active chapter at [positionSec], or -1 if empty. */
    fun findChapterPosition(positionSec: Double): Int {
        if (sorted.isEmpty()) return -1
        if (positionSec < sorted[0].startSeconds) return 0
        var low = 0
        var high = sorted.lastIndex
        var ans = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (sorted[mid].startSeconds <= positionSec) {
                ans = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return ans
    }

    /** Returns the active [ChapterInfo] at [positionSec], or null if empty. */
    fun findChapter(positionSec: Double): ChapterInfo? {
        val pos = findChapterPosition(positionSec)
        return sorted.getOrNull(pos)
    }

    /** Returns the next chapter after [positionSec], or null if already on the last chapter. */
    fun nextChapterAfter(positionSec: Double): ChapterInfo? {
        val pos = findChapterPosition(positionSec)
        return if (pos in 0 until sorted.lastIndex) sorted[pos + 1] else null
    }

    /** Returns the previous chapter before [currentIndex], or null if on chapter 0. */
    fun previousChapterBefore(currentIndex: Int): ChapterInfo? =
        if (currentIndex > 0 && currentIndex <= sorted.lastIndex) sorted[currentIndex - 1] else null
}
