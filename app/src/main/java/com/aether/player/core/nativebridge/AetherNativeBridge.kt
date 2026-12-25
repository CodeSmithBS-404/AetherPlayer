package com.aether.player.core.nativebridge

import android.graphics.Bitmap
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
    val powerSavingSupported: Boolean = false,
    val powerSavingOffloadSupported: Boolean = false,
) {
    /** Low-latency burst-tuned buffer for video/interactive playback. */
    val recommendedAudioBufferSec: Double
        get() {
            val sr = sampleRateHz.coerceAtLeast(8_000).toDouble()
            val burstSec = framesPerBurst.coerceAtLeast(64).toDouble() / sr
            return (burstSec * 8.0).coerceIn(0.16, 0.28)
        }

    /** Larger power-saving buffer for audio-only screen-off playback (minimizes CPU wakeups). */
    fun recommendedBufferFor(isAudioOnly: Boolean): Double = when {
        !isAudioOnly -> recommendedAudioBufferSec
        powerSavingOffloadSupported -> 0.55
        powerSavingSupported -> 0.45
        else -> 0.35
    }
}

data class NativeFrameAnalysis(
    val meanLuma: Float,
    val histDelta: Float,
    val isDarkFade: Boolean,
)

/**
 * JNI bridge into the C++20 + Google Oboe `aether_native` Rocket Core shared library.
 * Includes identical pure-Kotlin fallbacks for JVM unit-test hosts where `.so` is absent.
 */
object AetherNativeBridge {

    const val DRAG_SEEK_INTERVAL_MS = 110L

    val isNativeLoaded: Boolean = runCatching {
        System.loadLibrary("aether_native")
        true
    }.getOrDefault(false)

    // JVM fallback state mirroring C++20 NativeSeekController
    @Volatile private var jvmPendingTarget: Double = 0.0
    @Volatile private var jvmHasPending: Boolean = false
    @Volatile private var jvmLastDispatchMs: Long = 0L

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
                    powerSavingSupported = arr.getOrElse(3) { 0 } == 1,
                    powerSavingOffloadSupported = arr.getOrElse(4) { 0 } == 1,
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

    /**
     * Submits a seek target to the lock-free C++20 `NativeSeekController`.
     * Returns the target seconds to dispatch now, or `-1.0` if coalesced/throttled (110ms drag window).
     */
    fun submitSeekTarget(targetSec: Double, dragging: Boolean, nowMs: Long = System.currentTimeMillis()): Double {
        if (isNativeLoaded) {
            val res = runCatching { nativeSubmitSeekTarget(targetSec, dragging, nowMs) }.getOrNull()
            if (res != null) return res
        }
        val clamped = targetSec.coerceAtLeast(0.0)
        jvmPendingTarget = clamped
        jvmHasPending = true
        if (!dragging || jvmLastDispatchMs == 0L || (nowMs - jvmLastDispatchMs) >= DRAG_SEEK_INTERVAL_MS) {
            jvmLastDispatchMs = nowMs
            jvmHasPending = false
            return clamped
        }
        return -1.0
    }

    fun flushPendingSeek(nowMs: Long = System.currentTimeMillis()): Double {
        if (isNativeLoaded) {
            val res = runCatching { nativeFlushPendingSeek(nowMs) }.getOrNull()
            if (res != null) return res
        }
        if (!jvmHasPending) return -1.0
        jvmHasPending = false
        jvmLastDispatchMs = nowMs
        return jvmPendingTarget
    }

    fun resetSeekController() {
        if (isNativeLoaded) {
            runCatching { nativeResetSeekController() }
        }
        jvmPendingTarget = 0.0
        jvmHasPending = false
        jvmLastDispatchMs = 0L
    }

    /**
     * Locks and analyzes an `ARGB_8888` / `RGB_565` bitmap directly in C++20 (`AndroidBitmap_lockPixels`)
     * with zero Kotlin pixel-array allocations.
     */
    fun analyzeFrameLumaAndHistogram(
        bitmap: Bitmap,
        prevHist16: FloatArray?,
        outHist16: FloatArray,
    ): NativeFrameAnalysis {
        if (isNativeLoaded && outHist16.size >= 16) {
            val arr = runCatching { nativeAnalyzeFrameBitmap(bitmap, prevHist16, outHist16) }.getOrNull()
            if (arr != null && arr.size >= 3) {
                return NativeFrameAnalysis(arr[0], arr[1], arr[2] >= 0.5f)
            }
        }
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0 || outHist16.size < 16) return NativeFrameAnalysis(0f, 0f, false)
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val mean = scoreFrameLumaAndHist(pixels, w, h, outHist16)
        var delta = 0f
        if (prevHist16 != null && prevHist16.size >= 16) {
            for (i in 0 until 16) delta += abs(outHist16[i] - prevHist16[i])
        }
        return NativeFrameAnalysis(mean, delta, mean < 0.085f)
    }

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
                outHist16[(luma * 16f).toInt().coerceIn(0, 15)] += 1f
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

    /** Fast relevance scorer for instant 120Hz library filtering (native C++20 with Kotlin fallback). */
    fun scorePrefixMatch(query: String, candidate: String): Int {
        if (isNativeLoaded) {
            val s = runCatching { nativeScorePrefixMatch(query, candidate) }.getOrNull()
            if (s != null) return s
        }
        if (query.isEmpty()) return 1
        val q = query.lowercase()
        val c = candidate.lowercase()
        if (c.startsWith(q)) return (100 - minOf(50, c.length - q.length)).coerceAtLeast(1)
        val idx = c.indexOf(q)
        if (idx > 0) {
            val prev = c[idx - 1]
            return if (prev == ' ' || prev == '_' || prev == '-' || prev == '.') 70 else 40
        }
        return 0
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

    fun banner(): String = if (isNativeLoaded) {
        runCatching { nativeGetBanner() }.getOrDefault("AetherRocket C++20 + Oboe")
    } else {
        "JVM Fallback (No Native NDK)"
    }

    @JvmStatic private external fun nativeIsNativeSurfaceValid(surface: Surface): Boolean
    @JvmStatic private external fun nativeValidateSurface(surface: Surface): LongArray?
    @JvmStatic private external fun nativeProbeHardwareAudioProfile(): IntArray?
    @JvmStatic private external fun nativeComputeOptimalDisplayRefreshRate(videoFps: Float, supportedRates: FloatArray): Float
    @JvmStatic private external fun nativeSubmitSeekTarget(targetSec: Double, dragging: Boolean, nowMs: Long): Double
    @JvmStatic private external fun nativeFlushPendingSeek(nowMs: Long): Double
    @JvmStatic private external fun nativeResetSeekController()
    @JvmStatic private external fun nativeAnalyzeFrameBitmap(bitmap: Bitmap, prevHist: FloatArray?, outHist: FloatArray): FloatArray?
    @JvmStatic private external fun nativeScoreFrameLumaAndHist(pixels: IntArray, width: Int, height: Int, outHist: FloatArray): Float
    @JvmStatic private external fun nativeScorePrefixMatch(query: String, candidate: String): Int
    @JvmStatic private external fun nativeGetMonotonicNanos(): Long
    @JvmStatic private external fun nativeIsChoreographerAvailable(): Boolean
    @JvmStatic private external fun nativeGetBanner(): String
}
