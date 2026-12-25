#include <jni.h>
#include <android/bitmap.h>
#include <android/choreographer.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <oboe/Oboe.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <vector>

namespace {
constexpr const char* kTag = "AetherNativeCore";

// Lock-free NativeSeekController coalescing drag seeks at 110ms intervals with 0ms release flush.
class NativeSeekController {
public:
    static constexpr int64_t kDragIntervalMs = 110;

    double submit(double targetSec, bool dragging, int64_t nowMs) {
        if (targetSec < 0.0) targetSec = 0.0;
        pendingTarget_.store(targetSec, std::memory_order_relaxed);
        hasPending_.store(true, std::memory_order_release);
        dragging_.store(dragging, std::memory_order_relaxed);

        if (!dragging) {
            lastDispatchMs_.store(nowMs, std::memory_order_relaxed);
            hasPending_.store(false, std::memory_order_release);
            return targetSec;
        }
        const int64_t last = lastDispatchMs_.load(std::memory_order_relaxed);
        if (last == 0 || (nowMs - last) >= kDragIntervalMs) {
            lastDispatchMs_.store(nowMs, std::memory_order_relaxed);
            hasPending_.store(false, std::memory_order_release);
            return targetSec;
        }
        return -1.0; // Coalesced; wait for next interval or drag release
    }

    double flush(int64_t nowMs) {
        dragging_.store(false, std::memory_order_relaxed);
        if (!hasPending_.exchange(false, std::memory_order_acq_rel)) {
            return -1.0;
        }
        lastDispatchMs_.store(nowMs, std::memory_order_relaxed);
        return pendingTarget_.load(std::memory_order_relaxed);
    }

    void reset() {
        pendingTarget_.store(0.0, std::memory_order_relaxed);
        hasPending_.store(false, std::memory_order_release);
        dragging_.store(false, std::memory_order_relaxed);
        lastDispatchMs_.store(0, std::memory_order_relaxed);
    }

private:
    std::atomic<double> pendingTarget_{0.0};
    std::atomic<bool> hasPending_{false};
    std::atomic<bool> dragging_{false};
    std::atomic<int64_t> lastDispatchMs_{0};
};

NativeSeekController gSeekController;

} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeIsNativeSurfaceValid(
        JNIEnv* env,
        jclass /* clazz */,
        jobject surface) {
    if (surface == nullptr) return JNI_FALSE;
    ANativeWindow* window = ANativeWindow_fromSurface(env, surface);
    if (window == nullptr) return JNI_FALSE;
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
    jlong result[3] = {0L, 0L, 0L};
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
    if (out != nullptr) env->SetLongArrayRegion(out, 0, 3, result);
    return out;
}

JNIEXPORT jintArray JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeProbeHardwareAudioProfile(
        JNIEnv* env,
        jclass /* clazz */) {
    // [sampleRateHz, framesPerBurst, aaudioSupported, powerSavingSupported, powerSavingOffloadSupported]
    jint profile[5] = {48000, 192, 0, 0, 0};

    oboe::AudioStreamBuilder lowLatencyBuilder;
    lowLatencyBuilder.setDirection(oboe::Direction::Output)
                     ->setAudioApi(oboe::AudioApi::AAudio)
                     ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
                     ->setSharingMode(oboe::SharingMode::Shared)
                     ->setFormat(oboe::AudioFormat::Float)
                     ->setChannelCount(oboe::ChannelCount::Stereo);

    std::shared_ptr<oboe::AudioStream> stream;
    if (lowLatencyBuilder.openStream(stream) == oboe::Result::OK && stream != nullptr) {
        const int32_t sr = stream->getSampleRate();
        const int32_t burst = stream->getFramesPerBurst();
        if (sr > 0) profile[0] = static_cast<jint>(sr);
        if (burst > 0) profile[1] = static_cast<jint>(burst);
        profile[2] = (stream->getAudioApi() == oboe::AudioApi::AAudio) ? 1 : 0;
        stream->close();
    }

    // Probe Oboe 1.11.2 low-power / offload paths for battery-efficient screen-off audio playback
    if (profile[2] == 1) {
        oboe::AudioStreamBuilder powerBuilder;
        powerBuilder.setDirection(oboe::Direction::Output)
                    ->setAudioApi(oboe::AudioApi::AAudio)
                    ->setPerformanceMode(oboe::PerformanceMode::PowerSaving)
                    ->setSharingMode(oboe::SharingMode::Shared)
                    ->setFormat(oboe::AudioFormat::Float)
                    ->setChannelCount(oboe::ChannelCount::Stereo);
        std::shared_ptr<oboe::AudioStream> powerStream;
        if (powerBuilder.openStream(powerStream) == oboe::Result::OK && powerStream != nullptr) {
            profile[3] = (powerStream->getPerformanceMode() == oboe::PerformanceMode::PowerSaving) ? 1 : 0;
            powerStream->close();
        }

        oboe::AudioStreamBuilder offloadBuilder;
        offloadBuilder.setDirection(oboe::Direction::Output)
                      ->setAudioApi(oboe::AudioApi::AAudio)
                      ->setPerformanceMode(oboe::PerformanceMode::PowerSavingOffloaded)
                      ->setSharingMode(oboe::SharingMode::Shared)
                      ->setFormat(oboe::AudioFormat::Float)
                      ->setChannelCount(oboe::ChannelCount::Stereo);
        std::shared_ptr<oboe::AudioStream> offloadStream;
        if (offloadBuilder.openStream(offloadStream) == oboe::Result::OK && offloadStream != nullptr) {
            profile[4] = (offloadStream->getPerformanceMode() == oboe::PerformanceMode::PowerSavingOffloaded) ? 1 : 0;
            offloadStream->close();
        }
    }

    __android_log_print(
            ANDROID_LOG_INFO, kTag,
            "Oboe 1.11.2 probed: sr=%d burst=%d aaudio=%d powerSaving=%d offload=%d",
            profile[0], profile[1], profile[2], profile[3], profile[4]);

    jintArray out = env->NewIntArray(5);
    if (out != nullptr) env->SetIntArrayRegion(out, 0, 5, profile);
    return out;
}

JNIEXPORT jfloat JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeComputeOptimalDisplayRefreshRate(
        JNIEnv* env,
        jclass /* clazz */,
        jfloat videoFps,
        jfloatArray supportedRatesArray) {
    if (videoFps <= 1.0f || supportedRatesArray == nullptr) return videoFps;
    const jsize count = env->GetArrayLength(supportedRatesArray);
    if (count <= 0) return videoFps;

    std::vector<jfloat> rates(static_cast<size_t>(count));
    env->GetFloatArrayRegion(supportedRatesArray, 0, count, rates.data());

    float bestExact = 0.0f;
    float highest = 0.0f;
    for (float r : rates) {
        if (r < videoFps - 0.5f) continue;
        highest = std::max(highest, r);
        const float rounded = std::round(r / videoFps);
        if (rounded >= 1.0f && std::abs(r - (rounded * videoFps)) <= 0.25f && r > bestExact) {
            bestExact = r;
        }
    }
    if (bestExact > 0.0f) return bestExact;
    return (highest > 0.0f) ? highest : videoFps;
}

JNIEXPORT jdouble JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeSubmitSeekTarget(
        JNIEnv* /* env */,
        jclass /* clazz */,
        jdouble targetSec,
        jboolean dragging,
        jlong nowMs) {
    return gSeekController.submit(targetSec, dragging == JNI_TRUE, nowMs);
}

JNIEXPORT jdouble JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeFlushPendingSeek(
        JNIEnv* /* env */,
        jclass /* clazz */,
        jlong nowMs) {
    return gSeekController.flush(nowMs);
}

JNIEXPORT void JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeResetSeekController(
        JNIEnv* /* env */,
        jclass /* clazz */) {
    gSeekController.reset();
}

JNIEXPORT jfloatArray JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeAnalyzeFrameBitmap(
        JNIEnv* env,
        jclass /* clazz */,
        jobject bitmap,
        jfloatArray prevHistArray,
        jfloatArray outHistArray) {
    // Returns [meanLuma, histDelta, isDarkFade(1/0)]
    jfloat result[3] = {0.0f, 0.0f, 0.0f};
    if (bitmap == nullptr || outHistArray == nullptr || env->GetArrayLength(outHistArray) < 16) {
        jfloatArray empty = env->NewFloatArray(3);
        if (empty != nullptr) env->SetFloatArrayRegion(empty, 0, 3, result);
        return empty;
    }

    AndroidBitmapInfo info{};
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.width == 0 || info.height == 0) {
        jfloatArray empty = env->NewFloatArray(3);
        if (empty != nullptr) env->SetFloatArrayRegion(empty, 0, 3, result);
        return empty;
    }

    void* addr = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &addr) != ANDROID_BITMAP_RESULT_SUCCESS || addr == nullptr) {
        jfloatArray empty = env->NewFloatArray(3);
        if (empty != nullptr) env->SetFloatArrayRegion(empty, 0, 3, result);
        return empty;
    }

    const int32_t w = static_cast<int32_t>(info.width);
    const int32_t h = static_cast<int32_t>(info.height);
    const int32_t yStart = static_cast<int32_t>(h * 0.175f);
    const int32_t yEnd = std::max(yStart + 1, h - yStart);

    float hist[16] = {};
    double lumaSum = 0.0;
    int64_t count = 0;

    if (info.format == ANDROID_BITMAP_FORMAT_RGBA_8888) {
        const auto* base = static_cast<const uint8_t*>(addr);
        for (int32_t y = yStart; y < yEnd; ++y) {
            const auto* row = reinterpret_cast<const uint32_t*>(base + static_cast<size_t>(y) * info.stride);
            for (int32_t x = 0; x < w; ++x) {
                const uint32_t px = row[x];
                const float r = static_cast<float>(px & 0xFFu) * (1.0f / 255.0f);
                const float g = static_cast<float>((px >> 8) & 0xFFu) * (1.0f / 255.0f);
                const float b = static_cast<float>((px >> 16) & 0xFFu) * (1.0f / 255.0f);
                const float luma = std::clamp(0.2126f * r + 0.7152f * g + 0.0722f * b, 0.0f, 1.0f);
                lumaSum += static_cast<double>(luma);
                hist[std::min(15, static_cast<int>(luma * 16.0f))] += 1.0f;
                ++count;
            }
        }
    } else if (info.format == ANDROID_BITMAP_FORMAT_RGB_565) {
        const auto* base = static_cast<const uint8_t*>(addr);
        for (int32_t y = yStart; y < yEnd; ++y) {
            const auto* row = reinterpret_cast<const uint16_t*>(base + static_cast<size_t>(y) * info.stride);
            for (int32_t x = 0; x < w; ++x) {
                const uint16_t px = row[x];
                const float r = static_cast<float>((px >> 11) & 0x1Fu) * (1.0f / 31.0f);
                const float g = static_cast<float>((px >> 5) & 0x3Fu) * (1.0f / 63.0f);
                const float b = static_cast<float>(px & 0x1Fu) * (1.0f / 31.0f);
                const float luma = std::clamp(0.2126f * r + 0.7152f * g + 0.0722f * b, 0.0f, 1.0f);
                lumaSum += static_cast<double>(luma);
                hist[std::min(15, static_cast<int>(luma * 16.0f))] += 1.0f;
                ++count;
            }
        }
    }

    AndroidBitmap_unlockPixels(env, bitmap);

    if (count > 0) {
        const float inv = 1.0f / static_cast<float>(count);
        for (int i = 0; i < 16; ++i) hist[i] *= inv;
        env->SetFloatArrayRegion(outHistArray, 0, 16, hist);

        const float meanLuma = static_cast<float>(lumaSum / static_cast<double>(count));
        float delta = 0.0f;
        if (prevHistArray != nullptr && env->GetArrayLength(prevHistArray) >= 16) {
            float prev[16] = {};
            env->GetFloatArrayRegion(prevHistArray, 0, 16, prev);
            for (int i = 0; i < 16; ++i) delta += std::abs(hist[i] - prev[i]);
        }
        result[0] = meanLuma;
        result[1] = delta;
        result[2] = (meanLuma < 0.085f) ? 1.0f : 0.0f;
    }

    jfloatArray out = env->NewFloatArray(3);
    if (out != nullptr) env->SetFloatArrayRegion(out, 0, 3, result);
    return out;
}

JNIEXPORT jfloat JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeScoreFrameLumaAndHist(
        JNIEnv* env,
        jclass /* clazz */,
        jintArray pixelsArray,
        jint width,
        jint height,
        jfloatArray outHistArray) {
    if (pixelsArray == nullptr || outHistArray == nullptr || width <= 0 || height <= 0) return 0.0f;
    const jsize pixelCount = env->GetArrayLength(pixelsArray);
    if (pixelCount < width * height || env->GetArrayLength(outHistArray) < 16) return 0.0f;

    std::vector<jint> pixels(static_cast<size_t>(width) * static_cast<size_t>(height));
    env->GetIntArrayRegion(pixelsArray, 0, static_cast<jsize>(pixels.size()), pixels.data());

    const int32_t yStart = static_cast<int32_t>(height * 0.175f);
    const int32_t yEnd = std::max(yStart + 1, height - yStart);
    float hist[16] = {};
    double lumaSum = 0.0;
    int64_t sampled = 0;

    for (int32_t y = yStart; y < yEnd; ++y) {
        const size_t rowOffset = static_cast<size_t>(y) * static_cast<size_t>(width);
        for (int32_t x = 0; x < width; ++x) {
            const uint32_t argb = static_cast<uint32_t>(pixels[rowOffset + static_cast<size_t>(x)]);
            const float r = static_cast<float>((argb >> 16) & 0xFFu) * (1.0f / 255.0f);
            const float g = static_cast<float>((argb >> 8) & 0xFFu) * (1.0f / 255.0f);
            const float b = static_cast<float>(argb & 0xFFu) * (1.0f / 255.0f);
            const float luma = std::clamp(0.2126f * r + 0.7152f * g + 0.0722f * b, 0.0f, 1.0f);
            lumaSum += static_cast<double>(luma);
            hist[std::min(15, static_cast<int>(luma * 16.0f))] += 1.0f;
            ++sampled;
        }
    }

    if (sampled > 0) {
        const float inv = 1.0f / static_cast<float>(sampled);
        for (int i = 0; i < 16; ++i) hist[i] *= inv;
        env->SetFloatArrayRegion(outHistArray, 0, 16, hist);
        return static_cast<jfloat>(lumaSum / static_cast<double>(sampled));
    }
    return 0.0f;
}

JNIEXPORT jint JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeScorePrefixMatch(
        JNIEnv* env,
        jclass /* clazz */,
        jstring queryStr,
        jstring candidateStr) {
    if (queryStr == nullptr || candidateStr == nullptr) return 0;
    const char* q = env->GetStringUTFChars(queryStr, nullptr);
    const char* c = env->GetStringUTFChars(candidateStr, nullptr);
    if (q == nullptr || c == nullptr) {
        if (q != nullptr) env->ReleaseStringUTFChars(queryStr, q);
        if (c != nullptr) env->ReleaseStringUTFChars(candidateStr, c);
        return 0;
    }

    const size_t qLen = std::char_traits<char>::length(q);
    const size_t cLen = std::char_traits<char>::length(c);
    int score = 0;

    if (qLen == 0) {
        score = 1;
    } else if (cLen >= qLen) {
        // Exact prefix match gets highest priority
        bool prefix = true;
        for (size_t i = 0; i < qLen; ++i) {
            if (std::tolower(static_cast<unsigned char>(q[i])) !=
                std::tolower(static_cast<unsigned char>(c[i]))) {
                prefix = false;
                break;
            }
        }
        if (prefix) {
            score = 100 - static_cast<int>(std::min<size_t>(50, cLen - qLen));
        } else {
            // Word-boundary or substring scan
            for (size_t start = 1; start + qLen <= cLen; ++start) {
                bool match = true;
                for (size_t i = 0; i < qLen; ++i) {
                    if (std::tolower(static_cast<unsigned char>(q[i])) !=
                        std::tolower(static_cast<unsigned char>(c[start + i]))) {
                        match = false;
                        break;
                    }
                }
                if (match) {
                    const char prev = c[start - 1];
                    score = (prev == ' ' || prev == '_' || prev == '-' || prev == '.') ? 70 : 40;
                    break;
                }
            }
        }
    }

    env->ReleaseStringUTFChars(queryStr, q);
    env->ReleaseStringUTFChars(candidateStr, c);
    return score;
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

JNIEXPORT jstring JNICALL
Java_com_aether_player_core_nativebridge_AetherNativeBridge_nativeGetBanner(
        JNIEnv* env,
        jclass /* clazz */) {
    return env->NewStringUTF("AetherRocket C++20 + Oboe 1.11.2 (-O3 -ffast-math)");
}

} // extern "C"
