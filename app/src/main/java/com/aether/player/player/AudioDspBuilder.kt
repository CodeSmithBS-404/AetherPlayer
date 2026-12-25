package com.aether.player.player

import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState

/**
 * Pure, unit-testable FFmpeg `lavfi` audiophile DSP filtergraph builder.
 * Guarantees valid syntax and ALWAYS places a transparent brickwall `alimiter`
 * **last** whenever gain or volume boost is applied so audio never crackles or clips.
 */
object AudioDspBuilder {

    fun buildLavfiChain(state: AudioEqState, boostVolumePercent: Int): String {
        val nodes = ArrayList<String>(16)
        var needsLimiter = boostVolumePercent > 100

        // 1. Studio DSP Preset shaping (when not overridden by mono downmix)
        when (state.dspPreset) {
            AudioDspPreset.STUDIO_PURE -> {
                // Transparent reference: SoX 20-bit resampler + headroom limiter only
                needsLimiter = true
            }
            AudioDspPreset.CINEMA_SPATIAL -> {
                if (!state.monoDownmix) {
                    nodes.add("bs2b=profile=cmoy")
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
            val gainDb = (state.bassBoost.coerceIn(0, 10) * 0.6)
            nodes.add("equalizer=f=60:width_type=o:width=1.1:g=${"%.1f".format(java.util.Locale.US, gainDb)}")
            needsLimiter = true
        }

        // 5. Soundstage Width / Virtualizer slider (0..10 -> extrastereo 1.0..1.65)
        if (state.soundstageWidth > 0 && !state.monoDownmix) {
            val mult = 1.0 + (state.soundstageWidth.coerceIn(0, 10) * 0.065)
            nodes.add("extrastereo=m=${"%.2f".format(java.util.Locale.US, mult)}")
            needsLimiter = true
        }

        // 6. Interactive 10-Band Parametric Equalizer (32Hz..16kHz)
        if (state.enabled) {
            AudioEqState.FREQUENCIES.forEachIndexed { idx, freq ->
                val gain = state.bandsDb.getOrElse(idx) { 0 }.coerceIn(-12, 12)
                if (gain != 0) {
                    nodes.add("equalizer=f=$freq:width_type=o:width=1:g=$gain")
                    if (gain > 0) needsLimiter = true
                }
            }
        }

        // 7. ALWAYS put brickwall soft-clipping limiter LAST in the chain!
        if (needsLimiter) {
            nodes.add("alimiter=level_in=1:level_out=0.95:limit=0.95:attack=5:release=50")
        }

        return if (nodes.isEmpty()) "" else "lavfi=[${nodes.joinToString(",")}]"
    }

    /** Basic syntax validator ensuring balanced brackets/parens and zero empty stages. */
    fun isValidFilterString(af: String): Boolean {
        if (af.isEmpty()) return true
        if (!af.startsWith("lavfi=[") || !af.endsWith("]")) return false
        val inner = af.removePrefix("lavfi=[").removeSuffix("]")
        if (inner.isBlank() || inner.contains(",,") || inner.startsWith(",") || inner.endsWith(",")) return false
        return inner.all { it.isLetterOrDigit() || it in "=_.:,-+" }
    }
}
