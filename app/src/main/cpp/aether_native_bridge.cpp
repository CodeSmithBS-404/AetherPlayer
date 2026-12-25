#include <jni.h>
#include <android/choreographer.h>
#include <android/log.h>
#include <android/native_window_jni.h>

#include <chrono>
#include <cstdint>

namespace {
constexpr const char* kTag = "AetherNativeBridge";
}

extern "C" {

JNIEXPORT jlongArray JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeValidateSurface(
        JNIEnv* env,
        jobject /* thiz */,
        jobject surface) {
    jlong result[3] = {0L, 0L, 0L}; // [isValid, width, height]

    if (surface != nullptr) {
        ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
        if (window != nullptr) {
            const int32_t width = ANativeWindow_getWidth(window);
            const int32_t height = ANativeWindow_getHeight(window);
            const bool valid = (width > 0 && height > 0);
            result[0] = valid ? 1L : 0L;
            result[1] = static_cast<jlong>(width);
            result[2] = static_cast<jlong>(height);
            ANativeWindow_release(window);
        } else {
            __android_log_print(ANDROID_LOG_WARN, kTag, "ANativeWindow_fromSurface returned null");
        }
    }

    jlongArray out = env->NewLongArray(3);
    if (out != nullptr) {
        env->SetLongArrayRegion(out, 0, 3, result);
    }
    return out;
}

JNIEXPORT jlong JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeGetMonotonicNanos(
        JNIEnv* /* env */,
        jobject /* thiz */) {
    const auto now = std::chrono::steady_clock::now().time_since_epoch();
    return static_cast<jlong>(
            std::chrono::duration_cast<std::chrono::nanoseconds>(now).count());
}

JNIEXPORT jboolean JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeIsChoreographerAvailable(
        JNIEnv* /* env */,
        jobject /* thiz */) {
#if __ANDROID_API__ >= 24
    // Only safe to call AChoreographer_getInstance() on a thread with an active ALooper;
    // return true for API >= 24 where native frame-pacing APIs are linked.
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jstring JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeGetBanner(
        JNIEnv* env,
        jobject /* thiz */) {
    return env->NewStringUTF("AetherNative C++20 (-O3)");
}

} // extern "C"
