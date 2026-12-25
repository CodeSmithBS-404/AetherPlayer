package com.aether.player.core.nativebridge

import android.view.Surface
import kotlin.math.abs
import kotlin.math.round

data class NativeSurfaceInfo(
    val isValid: Boolean,
    val width: Int,
    val height: Int,
)

data class HardwareAudioProfile(
    val sampleRateHz: Int = 48_000,
    val framesPerBurst: Int = 192,
    val aaudioSupported: Boolean = false,
) {
    /** Safe underrun-free audio buffer in seconds tuned from Oboe burst size (clamped 0.16..0.28s). */
    val recommendedAudioBufferSec: Double
        get() {
            val sr = sampleRateHz.coerceAtLeast(8_000).toDouble()
            val burstSec = framesPerBurst.coerceAtLeast(64).toDouble() / sr
            return (burstSec * 8.0).coerceIn(0.16, 0.28)
        }
}

/**
 * Lightweight JNI bridge into the C++20 + Google Oboe `aether_native` shared library.
 * Falls back safely on JVM unit-test hosts where the `.so` is absent.
 */
object AetherNativeBridge {

    val isNativeLoaded: Boolean = runCatching {
        System.loadLibrary("aether_native")
        true
    }.getOrDefault(false)

    fun isNativeSurfaceValid(surface: Surface?): Boolean {
        if (surface == null) return false
        if (!isNativeLoaded) return runCatching { surface.isValid }.getOrDefault(false)
        return runCatching { nativeIsNativeSurfaceValid(surface) }
            .getOrElse { runCatching { surface.isValid }.getOrDefault(false) }
    }

    fun validateSurface(surface: Surface?): NativeSurfaceInfo {
        if (surface == null) return NativeSurfaceInfo(false, 0, 0)
        if (!isNativeLoaded) {
            val valid = runCatching { surface.isValid }.getOrDefault(false)
            return NativeSurfaceInfo(valid, 0, 0)
        }
        return runCatching {
            val out = nativeValidateSurface(surface)
            if (out != null && out.size >= 3) {
                NativeSurfaceInfo(
                    isValid = out[0] == 1L,
                    width = out[1].toInt().coerceAtLeast(0),
                    height = out[2].toInt().coerceAtLeast(0),
                )
            } else {
                NativeSurfaceInfo(surface.isValid, 0, 0)
            }
        }.getOrElse {
            NativeSurfaceInfo(runCatching { surface.isValid }.getOrDefault(false), 0, 0)
        }
    }

    fun probeHardwareAudioProfile(): HardwareAudioProfile {
        if (!isNativeLoaded) return HardwareAudioProfile()
        return runCatching {
            val arr = nativeProbeHardwareAudioProfile()
            if (arr != null && arr.size >= 3) {
                HardwareAudioProfile(
                    sampleRateHz = arr[0].coerceAtLeast(8_000),
                    framesPerBurst = arr[1].coerceAtLeast(64),
                    aaudioSupported = arr[2] == 1,
                )
            } else {
                HardwareAudioProfile()
            }
        }.getOrDefault(HardwareAudioProfile())
    }

    fun computeOptimalDisplayRefreshRate(videoFps: Float, supportedRates: FloatArray): Float {
        if (videoFps <= 1f || supportedRates.isEmpty()) return videoFps
        if (isNativeLoaded) {
            val nativeRate = runCatching {
                nativeComputeOptimalDisplayRefreshRate(videoFps, supportedRates)
            }.getOrNull()
            if (nativeRate != null && nativeRate > 0f) return nativeRate
        }
        var bestExactMultiple = 0f
        var highestRate = 0f
        for (rate in supportedRates) {
            if (rate < videoFps - 0.5f) continue
            if (rate > highestRate) highestRate = rate
            val rounded = round(rate / videoFps)
            if (rounded >= 1f && abs(rate - (rounded * videoFps)) <= 0.25f && rate > bestExactMultiple) {
                bestExactMultiple = rate
            }
        }
        return if (bestExactMultiple > 0f) bestExactMultiple else if (highestRate > 0f) highestRate else videoFps
    }

    fun monotonicNanos(): Long = if (isNativeLoaded) {
        runCatching { nativeGetMonotonicNanos() }.getOrElse { System.nanoTime() }
    } else {
        System.nanoTime()
    }

    fun isChoreographerAvailable(): Boolean = if (isNativeLoaded) {
        runCatching { nativeIsChoreographerAvailable() }.getOrDefault(false)
    } else {
        false
    }

    /**
     * Scores a sampled ARGB frame across its inner 65% height (cropping 17.5% top/bottom
     * letterbox bars), writing a normalized 16-bin luma histogram into [outHist16] and
     * returning the mean Rec.709 luma in `[0, 1]`.
     */
    fun scoreFrameLumaAndHist(
        pixels: IntArray,
        width: Int,
        height: Int,
        outHist16: FloatArray,
    ): Float {
        if (width <= 0 || height <= 0 || pixels.size < width * height || outHist16.size < 16) return 0f
        if (isNativeLoaded) {
            val nativeMean = runCatching {
                nativeScoreFrameLumaAndHist(pixels, width, height, outHist16)
            }.getOrNull()
            if (nativeMean != null && nativeMean >= 0f) return nativeMean
        }
        val yStart = (height * 0.175f).toInt()
        val yEnd = maxOf(yStart + 1, height - yStart)
        outHist16.fill(0f, 0, 16)
        var lumaSum = 0.0
        var sampled = 0L
        for (y in yStart until yEnd) {
            val rowOffset = y * width
            for (x in 0 until width) {
                val argb = pixels[rowOffset + x]
                val r = ((argb ushr 16) and 0xFF) / 255f
                val g = ((argb ushr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f
                val luma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)
                lumaSum += luma
                val bin = (luma * 16f).toInt().coerceIn(0, 15)
                outHist16[bin] += 1f
                sampled++
            }
        }
        if (sampled > 0L) {
            val inv = 1f / sampled.toFloat()
            for (i in 0 until 16) outHist16[i] *= inv
            return (lumaSum / sampled.toDouble()).toFloat()
        }
        return 0f
    }

    fun banner(): String = if (isNativeLoaded) {
        runCatching { nativeGetBanner() }.getOrDefault("AetherNative C++20 + Oboe")
    } else {
        "JVM Fallback (No Native NDK)"
    }

    @JvmStatic
    private external fun nativeIsNativeSurfaceValid(surface: Surface): Boolean

    @JvmStatic
    private external fun nativeValidateSurface(surface: Surface): LongArray?

    @JvmStatic
    private external fun nativeProbeHardwareAudioProfile(): IntArray?

    @JvmStatic
    private external fun nativeComputeOptimalDisplayRefreshRate(videoFps: Float, supportedRates: FloatArray): Float

    @JvmStatic
    private external fun nativeScoreFrameLumaAndHist(
        pixels: IntArray,
        width: Int,
        height: Int,
        outHist16: FloatArray,
    ): Float

    @JvmStatic
    private external fun nativeGetMonotonicNanos(): Long

    @JvmStatic
    private external fun nativeIsChoreographerAvailable(): Boolean

    @JvmStatic
    private external fun nativeGetBanner(): String
}
