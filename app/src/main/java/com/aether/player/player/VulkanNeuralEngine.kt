package com.aether.player.player

import androidx.compose.runtime.Immutable
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.nativebridge.AetherNativeBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

@Immutable
data class NeuralEngineTelemetry(
    val computeApi: String = "Vulkan (gpu-next) / GLSL fallback",
    val nativeBridge: String = AetherNativeBridge.banner(),
    val activePreset: UpscalePreset = UpscalePreset.AI_AUTO,
    val upscaleLabel: String = "Standby",
    val upscaleMultiplier: String = "1.0x",
    val frameRenderTimeMs: Float = 0f,
    val debandStrength: String = "2-pass / thr 48",
    val hdrToneMapping: String = "hable",
    val prefetchActive: Boolean = false,
    val cacheHeadroomMb: Int = 128,
)

/**
 * Aether Vulkan Neural Engine (VNE v3):
 * - Publishes live GPU pipeline telemetry for the Neural Engine Dashboard.
 * - Computes exact upscale multipliers (e.g. `720p -> 2160p (3.0x)`).
 * - Coordinates AI Smart Predictive Prefetch when viewing reaches > 85%
 *   and adapts cache headroom cleanly under thermal throttling.
 */
object VulkanNeuralEngine {

    const val PREFETCH_PROGRESS_THRESHOLD = 0.85

    private val _telemetry = MutableStateFlow(NeuralEngineTelemetry())
    val telemetry: StateFlow<NeuralEngineTelemetry> = _telemetry.asStateFlow()

    fun updateTelemetry(
        computeApi: String,
        activePreset: UpscalePreset,
        sourceWidth: Int,
        sourceHeight: Int,
        displayWidth: Int = 2400,
        displayHeight: Int = 1080,
        frameRenderTimeMs: Float = _telemetry.value.frameRenderTimeMs,
        debandEnabled: Boolean = true,
        hdrToneMapping: String = _telemetry.value.hdrToneMapping,
        prefetchActive: Boolean = _telemetry.value.prefetchActive,
        cacheHeadroomMb: Int = _telemetry.value.cacheHeadroomMb,
    ) {
        val targetH = maxOf(displayHeight, displayWidth).takeIf { it > 0 } ?: 1080
        val srcH = sourceHeight.takeIf { it > 0 } ?: 0
        val mult = if (srcH > 0) (targetH.toDouble() / srcH.toDouble()).coerceAtLeast(1.0) else 1.0
        val label = if (srcH > 0 && sourceWidth > 0) {
            val outLabel = if (mult >= 1.5) "${(srcH * mult).toInt()}p" else "${srcH}p"
            "${srcH}p → $outLabel"
        } else {
            "Native"
        }
        val debandLabel = if (debandEnabled) "2-pass / thr 48" else "Bypassed"
        _telemetry.value = NeuralEngineTelemetry(
            computeApi = computeApi,
            nativeBridge = AetherNativeBridge.banner(),
            activePreset = activePreset,
            upscaleLabel = label,
            upscaleMultiplier = String.format(Locale.US, "%.1fx", mult),
            frameRenderTimeMs = frameRenderTimeMs,
            debandStrength = debandLabel,
            hdrToneMapping = hdrToneMapping,
            prefetchActive = prefetchActive,
            cacheHeadroomMb = cacheHeadroomMb,
        )
    }

    /** Returns true when viewing exceeds 85% and next episode/chapter prefetch should run. */
    fun shouldPrefetchNext(positionSec: Double, durationSec: Double): Boolean {
        if (durationSec <= 15.0 || positionSec <= 0.0) return false
        return (positionSec / durationSec) >= PREFETCH_PROGRESS_THRESHOLD
    }

    /** Adapts RAM read-ahead cache ceiling based on thermal state. */
    fun recommendedCacheMb(baseMb: Int, isThermalHot: Boolean): Int {
        val clamped = baseMb.coerceIn(128, 512)
        return if (isThermalHot) (clamped / 2).coerceAtLeast(64) else clamped
    }
}
