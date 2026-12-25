package com.aether.player.player

import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState

/**
 * Pure, unit-testable FFmpeg `lavfi` audiophile DSP filtergraph builder.
 *
 * CRITICAL RELIABILITY RULES:
 * - ZERO uncompiled filters (no `bs2b`, no `soxr`).
 * - Default [AudioDspPreset.STUDIO_PURE] with flat EQ/boost returns `""` (empty chain = zero chance of silent audio!).
 * - Always places a transparent brickwall `alimiter` **last** whenever any positive gain or boost > 100% is applied.
 */
object AudioDspBuilder {

    fun buildLavfiChain(state: AudioEqState, boostVolumePercent: Int): String {
        val nodes = ArrayList<String>(16)
        var needsLimiter = boostVolumePercent > 100

        // 1. Studio DSP Preset shaping (strictly universal built-in FFmpeg lavfi filters only!)
        when (state.dspPreset) {
            AudioDspPreset.STUDIO_PURE -> {
                // Clean passthrough: empty filter chain unless user adds boost/EQ below
            }
            AudioDspPreset.CINEMA_SPATIAL -> {
                if (!state.monoDownmix) {
                    nodes.add("extrastereo=m=1.18")
                }
                nodes.add("equalizer=f=65:width_type=o:width=1.2:g=2.5")
                nodes.add("equalizer=f=10000:width_type=o:width=1.5:g=1.5")
                needsLimiter = true
            }
            AudioDspPreset.VOCAL_CLARITY_PRO -> {
                nodes.add("highpass=f=35")
                nodes.add("equalizer=f=2800:width_type=o:width=1.2:g=3")
                nodes.add("equalizer=f=4000:width_type=o:width=1.0:g=2")
                nodes.add("acompressor=threshold=-18dB:ratio=2.5:attack=15:release=180:makeup=1.5")
                needsLimiter = true
            }
            AudioDspPreset.DEEP_BASS_HD -> {
                nodes.add("equalizer=f=65:width_type=o:width=1.1:g=4")
                nodes.add("equalizer=f=120:width_type=o:width=1.0:g=1.5")
                nodes.add("equalizer=f=12000:width_type=o:width=1.4:g=2.5")
                needsLimiter = true
            }
            AudioDspPreset.NIGHT_MODE -> {
                nodes.add("dynaudnorm=f=150:g=15:p=0.9:m=10.0")
                needsLimiter = true
            }
        }

        // 2. Explicit Night Mode toggle stacks safely if not already selected as preset
        if (state.nightMode && state.dspPreset != AudioDspPreset.NIGHT_MODE) {
            nodes.add("dynaudnorm=f=150:g=15:p=0.9:m=10.0")
            needsLimiter = true
        }

        // 3. Center Dialogue Boost (+3 / +6 dB speech presence band)
        if (state.dialogueBoostDb > 0) {
            val gain = state.dialogueBoostDb.coerceIn(1, 6)
            nodes.add("equalizer=f=2500:width_type=o:width=1.4:g=$gain")
            nodes.add("acompressor=threshold=-20dB:ratio=2.2:attack=12:release=140:makeup=1.2")
            needsLimiter = true
        }

        // 4. Dedicated Bass Boost slider (0..10 -> 0..+6 dB @ 60 Hz)
        if (state.bassBoost > 0) {
            val gainDb = state.bassBoost.coerceIn(0, 10) * 0.6
            nodes.add("equalizer=f=60:width_type=o:width=1.1:g=${"%.1f".format(java.util.Locale.US, gainDb)}")
            needsLimiter = true
        }

        // 5. Soundstage Width slider (0..10 -> extrastereo 1.0..1.65)
        if (state.soundstageWidth > 0 && !state.monoDownmix) {
            val mult = 1.0 + (state.soundstageWidth.coerceIn(0, 10) * 0.065)
            nodes.add("extrastereo=m=${"%.2f".format(java.util.Locale.US, mult)}")
            needsLimiter = true
        }

        // 6. Real-time Parametric Equalizer (5-band Q=1.2 + optional Preamp + legacy 10-band compatibility)
        if (state.enabled) {
            val preamp = state.preampDb.coerceIn(-12, 12)
            if (preamp != 0) {
                nodes.add("volume=${preamp}dB")
                if (preamp > 0) needsLimiter = true
            }
            val hasFiveBand = state.fiveBandDb.any { it != 0 }
            if (hasFiveBand) {
                AudioEqState.FIVE_BAND_FREQUENCIES.forEachIndexed { idx, freq ->
                    val gain = state.fiveBandDb.getOrElse(idx) { 0 }.coerceIn(-12, 12)
                    if (gain != 0) {
                        nodes.add("equalizer=f=$freq:t=q:w=1.2:g=$gain")
                        if (gain > 0) needsLimiter = true
                    }
                }
            } else {
                AudioEqState.FREQUENCIES.forEachIndexed { idx, freq ->
                    val gain = state.bandsDb.getOrElse(idx) { 0 }.coerceIn(-12, 12)
                    if (gain != 0) {
                        nodes.add("equalizer=f=$freq:width_type=o:width=1:g=$gain")
                        if (gain > 0) needsLimiter = true
                    }
                }
            }
        }

        if (nodes.isEmpty()) {
            // Even when volume boost > 100%, apply only alimiter when needed
            return if (needsLimiter) {
                "lavfi=[alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50]"
            } else {
                ""
            }
        }

        if (needsLimiter) {
            nodes.add("alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50")
        }

        return "lavfi=[${nodes.joinToString(",")}]"
    }

    /** Basic syntax validator ensuring balanced brackets and zero uncompiled/empty stages. */
    fun isValidFilterString(af: String): Boolean {
        if (af.isEmpty()) return true
        if (af.contains("bs2b", ignoreCase = true) || af.contains("soxr", ignoreCase = true)) return false
        if (!af.startsWith("lavfi=[") || !af.endsWith("]")) return false
        val inner = af.removePrefix("lavfi=[").removeSuffix("]")
        if (inner.isBlank() || inner.contains(",,") || inner.startsWith(",") || inner.endsWith(",")) return false
        return inner.all { it.isLetterOrDigit() || it in "=_.:,-+" }
    }
}
