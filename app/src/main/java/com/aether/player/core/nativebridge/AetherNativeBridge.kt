package com.aether.player.core.nativebridge

import android.view.Surface

data class NativeSurfaceInfo(
    val isValid: Boolean,
    val width: Int,
    val height: Int,
)

/**
 * Lightweight JNI bridge into the C++20 `aether_native` shared library.
 * Provides zero-allocation ANativeWindow surface verification prior to libmpv
 * surface attachment and high-precision monotonic timing (`std::chrono::steady_clock`).
 * Falls back safely on JVM unit-test hosts where the `.so` is absent.
 */
object AetherNativeBridge {

    val isNativeLoaded: Boolean = runCatching {
        System.loadLibrary("aether_native")
        true
    }.getOrDefault(false)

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
        runCatching { nativeGetBanner() }.getOrDefault("AetherNative C++20")
    } else {
        "JVM Fallback (No Native NDK)"
    }

    @JvmStatic
    private external fun nativeValidateSurface(surface: Surface): LongArray?

    @JvmStatic
    private external fun nativeGetMonotonicNanos(): Long

    @JvmStatic
    private external fun nativeIsChoreographerAvailable(): Boolean

    @JvmStatic
    private external fun nativeGetBanner(): String
}
