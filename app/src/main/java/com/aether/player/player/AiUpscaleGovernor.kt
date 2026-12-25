package com.aether.player.player

import com.aether.player.core.model.UpscalePreset

/**
 * Smart GPU AI Super-Resolution Governor:
 * - Maps [UpscalePreset.AI_AUTO] to the optimal shader tier from source vs screen resolution:
 *   - `<= 1080p` (720p & 1080p): [UpscalePreset.AI_CINEMA] (`FSR + CAS` super-resolution)
 *   - `1440p` (2K): [UpscalePreset.AI_BALANCED_HD] (crisp `CAS` + `ewa_lanczossharp`)
 *   - `>= 2160p` (4K): [UpscalePreset.OFF] (native hardware decode + `tone-mapping=hable`)
 * - Tracks rolling 3-second dropped-frame counts to step down automatically if GPU/thermals throttle.
 */
class AiUpscaleGovernor {

    private val dropSamples = ArrayDeque<Pair<Long, Long>>() // (timestampMs, totalDrops)
    private var stepDownLevel: Int = 0
    private var lastStepDownMs: Long = Long.MIN_VALUE / 4

    fun reset() {
        dropSamples.clear()
        stepDownLevel = 0
        lastStepDownMs = Long.MIN_VALUE / 4
    }

    /**
     * Resolves the effective shader tier to run for the given source dimensions & requested preset.
     */
    fun resolveEffectivePreset(
        requested: UpscalePreset,
        sourceWidth: Int,
        sourceHeight: Int,
    ): UpscalePreset {
        val base = when (requested) {
            UpscalePreset.AI_AUTO -> when {
                sourceHeight >= 2160 || sourceWidth >= 3840 -> UpscalePreset.OFF // Native 4K stays locked at full FPS
                sourceHeight >= 1440 || sourceWidth >= 2560 -> UpscalePreset.AI_BALANCED_HD // 2K: light CAS
                else -> UpscalePreset.AI_CINEMA // 720p & 1080p: FSR + CAS super-resolution
            }
            else -> requested
        }

        if (requested != UpscalePreset.AI_AUTO || stepDownLevel <= 0) return base

        return when (stepDownLevel) {
            1 -> when (base) {
                UpscalePreset.AI_CINEMA, UpscalePreset.AI_ANIME -> UpscalePreset.AI_BALANCED_HD
                else -> UpscalePreset.OFF
            }
            else -> UpscalePreset.OFF
        }
    }

    /**
     * Feeds the cumulative dropped frame count (`frame-drop-count + decoder-frame-drop-count`).
     * Returns a newly stepped-down [UpscalePreset] when a 3-second rolling window detects >= 6 drops,
     * or `null` if playback is smooth.
     */
    fun recordFrameDrops(
        nowMs: Long,
        totalDrops: Long,
        requested: UpscalePreset,
        sourceWidth: Int,
        sourceHeight: Int,
    ): UpscalePreset? {
        if (requested != UpscalePreset.AI_AUTO) return null
        if (nowMs - lastStepDownMs < 4000L) return null

        dropSamples.addLast(nowMs to totalDrops.coerceAtLeast(0L))
        while (dropSamples.isNotEmpty() && nowMs - dropSamples.first().first > 3000L) {
            dropSamples.removeFirst()
        }
        if (dropSamples.size < 2) return null

        val oldest = dropSamples.first()
        val newest = dropSamples.last()
        val delta = newest.second - oldest.second
        val currentEffective = resolveEffectivePreset(requested, sourceWidth, sourceHeight)

        if (delta >= 6L && currentEffective != UpscalePreset.OFF) {
            stepDownLevel = (stepDownLevel + 1).coerceAtMost(2)
            lastStepDownMs = nowMs
            dropSamples.clear()
            return resolveEffectivePreset(requested, sourceWidth, sourceHeight)
        }
        return null
    }
}
