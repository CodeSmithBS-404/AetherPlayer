#include <jni.h>
#include <android/choreographer.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <oboe/Oboe.h>

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {
constexpr const char* kTag = "AetherNativeCore";
}

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeIsNativeSurfaceValid(
        JNIEnv* env,
        jclass /* clazz */,
        jobject surface) {
    if (surface == nullptr) return JNI_FALSE;
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (window == nullptr) {
        __android_log_print(ANDROID_LOG_WARN, kTag, "ANativeWindow_fromSurface returned null");
        return JNI_FALSE;
    }
    const int32_t width = ANativeWindow_getWidth(window);
    const int32_t height = ANativeWindow_getHeight(window);
    ANativeWindow_release(window);
    return (width > 0 && height > 0) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jlongArray JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeValidateSurface(
        JNIEnv* env,
        jclass /* clazz */,
        jobject surface) {
    jlong result[3] = {0L, 0L, 0L}; // [isValid, width, height]

    if (surface != nullptr) {
        ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
        if (window != nullptr) {
            const int32_t width = ANativeWindow_getWidth(window);
            const int32_t height = ANativeWindow_getHeight(window);
            result[0] = (width > 0 && height > 0) ? 1L : 0L;
            result[1] = static_cast<jlong>(width);
            result[2] = static_cast<jlong>(height);
            ANativeWindow_release(window);
        }
    }

    jlongArray out = env->NewLongArray(3);
    if (out != nullptr) {
        env->SetLongArrayRegion(out, 0, 3, result);
    }
    return out;
}

JNIEXPORT jintArray JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeProbeHardwareAudioProfile(
        JNIEnv* env,
        jclass /* clazz */) {
    // [sampleRateHz, framesPerBurst, aaudioSupported(1/0)]
    jint profile[3] = {48000, 192, 0};

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setAudioApi(oboe::AudioApi::AAudio)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Shared)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo);

    std::shared_ptr<oboe::AudioStream> stream;
    const oboe::Result openResult = builder.openStream(stream);
    if (openResult == oboe::Result::OK && stream != nullptr) {
        const int32_t sr = stream->getSampleRate();
        const int32_t burst = stream->getFramesPerBurst();
        const bool isAAudio = (stream->getAudioApi() == oboe::AudioApi::AAudio);
        if (sr > 0) profile[0] = static_cast<jint>(sr);
        if (burst > 0) profile[1] = static_cast<jint>(burst);
        profile[2] = isAAudio ? 1 : 0;
        stream->close();
        __android_log_print(
                ANDROID_LOG_INFO,
                kTag,
                "Oboe probed audio profile: sr=%d burst=%d aaudio=%d",
                profile[0], profile[1], profile[2]);
    } else {
        __android_log_print(
                ANDROID_LOG_WARN,
                kTag,
                "Oboe audio probe fallback (result=%s)",
                oboe::convertToText(openResult));
    }

    jintArray out = env->NewIntArray(3);
    if (out != nullptr) {
        env->SetIntArrayRegion(out, 0, 3, profile);
    }
    return out;
}

JNIEXPORT jfloat JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeComputeOptimalDisplayRefreshRate(
        JNIEnv* env,
        jclass /* clazz */,
        jfloat videoFps,
        jfloatArray supportedRatesArray) {
    if (videoFps <= 1.0f || supportedRatesArray == nullptr) {
        return videoFps;
    }
    const jsize count = env->GetArrayLength(supportedRatesArray);
    if (count <= 0) return videoFps;

    std::vector<jfloat> rates(static_cast<size_t>(count));
    env->GetFloatArrayRegion(supportedRatesArray, 0, count, rates.data());

    float bestExactMultiple = 0.0f;
    float highestRate = 0.0f;
    for (float r : rates) {
        if (r < videoFps - 0.5f) continue;
        highestRate = std::max(highestRate, r);
        const float ratio = r / videoFps;
        const float rounded = std::round(ratio);
        if (rounded >= 1.0f) {
            const float diff = std::abs(r - (rounded * videoFps));
            // Accept exact or cinema 23.976->120/96Hz cadence lock (tolerance <= 0.25 Hz)
            if (diff <= 0.25f && r > bestExactMultiple) {
                bestExactMultiple = r;
            }
        }
    }
    if (bestExactMultiple > 0.0f) return bestExactMultiple;
    return (highestRate > 0.0f) ? highestRate : videoFps;
}

JNIEXPORT jlong JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeGetMonotonicNanos(
        JNIEnv* /* env */,
        jclass /* clazz */) {
    const auto now = std::chrono::steady_clock::now().time_since_epoch();
    return static_cast<jlong>(
            std::chrono::duration_cast<std::chrono::nanoseconds>(now).count());
}

JNIEXPORT jboolean JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeIsChoreographerAvailable(
        JNIEnv* /* env */,
        jclass /* clazz */) {
#if __ANDROID_API__ >= 24
    return JNI_TRUE;
#else
    return JNI_FALSE;
#endif
}

JNIEXPORT jfloat JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeScoreFrameLumaAndHist(
        JNIEnv* env,
        jclass /* clazz */,
        jintArray pixelsArray,
        jint width,
        jint height,
        jfloatArray outHistArray) {
    if (pixelsArray == nullptr || outHistArray == nullptr || width <= 0 || height <= 0) {
        return 0.0f;
    }
    const jsize pixelCount = env->GetArrayLength(pixelsArray);
    const jsize histBins = env->GetArrayLength(outHistArray);
    if (pixelCount < width * height || histBins < 16) {
        return 0.0f;
    }

    std::vector<jint> pixels(static_cast<size_t>(width) * static_cast<size_t>(height));
    env->GetIntArrayRegion(pixelsArray, 0, static_cast<jsize>(pixels.size()), pixels.data());

    // Crop inner 65% height (17.5% margin top/bottom) so letterbox bars never skew scores
    const int32_t yStart = static_cast<int32_t>(height * 0.175f);
    const int32_t yEnd = std::max(yStart + 1, height - yStart);

    float hist[16] = {};
    double lumaSum = 0.0;
    int64_t sampled = 0;

    for (int32_t y = yStart; y < yEnd; ++y) {
        const size_t rowOffset = static_cast<size_t>(y) * static_cast<size_t>(width);
        for (int32_t x = 0; x < width; ++x) {
            const uint32_t argb = static_cast<uint32_t>(pixels[rowOffset + static_cast<size_t>(x)]);
            const float r = static_cast<float>((argb >> 16) & 0xFFu) / 255.0f;
            const float g = static_cast<float>((argb >> 8) & 0xFFu) / 255.0f;
            const float b = static_cast<float>(argb & 0xFFu) / 255.0f;
            const float luma = std::clamp(0.2126f * r + 0.7152f * g + 0.0722f * b, 0.0f, 1.0f);
            lumaSum += static_cast<double>(luma);
            const int bin = std::min(15, static_cast<int>(luma * 16.0f));
            hist[bin] += 1.0f;
            ++sampled;
        }
    }

    if (sampled > 0) {
        const float inv = 1.0f / static_cast<float>(sampled);
        for (int i = 0; i < 16; ++i) {
            hist[i] *= inv;
        }
        env->SetFloatArrayRegion(outHistArray, 0, 16, hist);
        return static_cast<jfloat>(lumaSum / static_cast<double>(sampled));
    }
    return 0.0f;
}

JNIEXPORT jstring JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeGetBanner(
        JNIEnv* env,
        jclass /* clazz */) {
    return env->NewStringUTF("AetherNative C++20 + Oboe 1.11.2 (-O3)");
}

} // extern "C"
