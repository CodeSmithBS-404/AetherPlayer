package com.aether.player.core.dsa

/**
 * Fixed-capacity circular buffer (Ring Buffer) that smooths early active-frame
 * aspect ratio samples for the Adaptive Orientation Engine with zero heap
 * allocations on push/read and trimmed-median outlier rejection (ignoring
 * transient black fade-ins or flash frames).
 */
class FrameAspectRingBuffer(val capacity: Int = 12) {

    init {
        require(capacity >= 3) { "Ring buffer capacity must be >= 3" }
    }

    private val aspects = FloatArray(capacity)
    private val blackBarRatios = FloatArray(capacity)
    private val scratch = FloatArray(capacity)
    private var head = 0
    private var count = 0

    @Synchronized
    fun clear() {
        head = 0
        count = 0
    }

    @Synchronized
    fun size(): Int = count

    @Synchronized
    fun isFull(): Boolean = count == capacity

    /**
     * Records one non-black active-frame measurement in O(1) with zero allocation.
     */
    @Synchronized
    fun push(aspect: Float, blackBarRatio: Float) {
        if (!aspect.isFinite() || aspect <= 0.1f || aspect > 6.0f) return
        val clampedBar = blackBarRatio.coerceIn(0f, 0.95f)
        aspects[head] = aspect
        blackBarRatios[head] = clampedBar
        head = (head + 1) % capacity
        if (count < capacity) count++
    }

    /**
     * Returns the median active content aspect ratio across buffered samples,
     * rejecting single-frame spikes cleanly.
     */
    @Synchronized
    fun medianAspect(): Float? {
        if (count == 0) return null
        return medianOf(aspects, count)
    }

    /**
     * Returns the median black-bar fraction across buffered samples.
     */
    @Synchronized
    fun medianBlackBarRatio(): Float {
        if (count == 0) return 0f
        return medianOf(blackBarRatios, count)
    }

    private fun medianOf(source: FloatArray, n: Int): Float {
        for (i in 0 until n) {
            scratch[i] = source[i]
        }
        // In-place insertion sort on small fixed N (zero heap allocations)
        for (i in 1 until n) {
            val key = scratch[i]
            var j = i - 1
            while (j >= 0 && scratch[j] > key) {
                scratch[j + 1] = scratch[j]
                j--
            }
            scratch[j + 1] = key
        }
        val mid = n / 2
        return if (n % 2 == 1) scratch[mid] else (scratch[mid - 1] + scratch[mid]) * 0.5f
    }
}
