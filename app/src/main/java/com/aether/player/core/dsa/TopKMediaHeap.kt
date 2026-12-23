package com.aether.player.core.dsa

import java.util.PriorityQueue

/**
 * Min-Heap selector extracting the Top-K highest-scoring items (e.g., Continue Watching
 * or Recently Added) in O(N log K) time and O(K) extra memory without sorting the full library.
 */
object TopKMediaHeap {

    fun <T> selectTopK(
        items: Iterable<T>,
        k: Int,
        scoreSelector: (T) -> Long,
    ): List<T> {
        if (k <= 0) return emptyList()

        // Min-heap ordered by ascending score so the smallest of the top-K sits at the root
        val heap = PriorityQueue<Pair<Long, T>>(k + 1) { a, b ->
            a.first.compareTo(b.first)
        }

        for (item in items) {
            val score = scoreSelector(item)
            if (heap.size < k) {
                heap.offer(score to item)
            } else {
                val minEntry = heap.peek()
                if (minEntry != null && score > minEntry.first) {
                    heap.poll()
                    heap.offer(score to item)
                }
            }
        }

        val result = ArrayList<T>(heap.size)
        while (heap.isNotEmpty()) {
            result.add(heap.poll()!!.second)
        }
        result.reverse() // Descending score order
        return result
    }
}
