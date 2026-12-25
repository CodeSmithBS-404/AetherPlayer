package com.aether.player.player

import com.aether.player.core.model.UpscalePreset

/**
 * Smart GPU AI Super-Resolution Governor (Battery & Thermal Aware):
 * - Maps [UpscalePreset.AI_AUTO] from source vs display resolution:
 *   - Sub-native (480p/720p/1080p on higher-res): [UpscalePreset.AI_CINEMA] (`FSR + CAS`)
 *   - Native or higher (`sourceWidth >= displayWidth || sourceHeight >= displayHeight`):
 *     skips heavy GPU/CNN shaders ([UpscalePreset.OFF], crisp hardware scaling + zero battery waste)
 *   - `1440p` (2K): [UpscalePreset.AI_BALANCED_HD] (lightweight `CAS`)
 * - Automatically steps down shaders on rolling 3s frame drops, thermal throttling, or Battery Saver.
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
     * Resolves the effective shader tier for the given source dimensions, optional display
     * dimensions, and thermal/power-saver state.
     */
    fun resolveEffectivePreset(
        requested: UpscalePreset,
        sourceWidth: Int,
        sourceHeight: Int,
        displayWidth: Int = 0,
        displayHeight: Int = 0,
        isThermalThrottling: Boolean = false,
        isPowerSaveMode: Boolean = false,
    ): UpscalePreset {
        val meetsNative = displayWidth > 0 && displayHeight > 0 &&
            (sourceWidth >= displayWidth || sourceHeight >= displayHeight)
        val base = when (requested) {
            UpscalePreset.AI_AUTO -> when {
                isThermalThrottling || isPowerSaveMode -> UpscalePreset.OFF
                sourceHeight >= 2160 || sourceWidth >= 3840 -> UpscalePreset.OFF
                meetsNative && sourceHeight >= 1440 -> UpscalePreset.OFF
                sourceHeight >= 1440 || sourceWidth >= 2560 -> UpscalePreset.AI_BALANCED_HD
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
