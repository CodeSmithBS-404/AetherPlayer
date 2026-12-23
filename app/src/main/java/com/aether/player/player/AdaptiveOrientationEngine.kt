package com.aether.player.player

import com.aether.player.core.dsa.FrameAspectRingBuffer
import com.aether.player.core.dsa.MediaLruCache
import com.aether.player.core.model.AdaptiveOrientationWeights
import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.OrientationDecision
import com.aether.player.core.util.SeriesParser
import kotlin.math.exp

data class VideoGeometryParams(
    val width: Int,
    val height: Int,
    val aspect: Float,
    val rotateDeg: Int,
) {
    /**
     * Effective display aspect ratio respecting rotation metadata (`90` / `270` swap axes).
     */
    val effectiveAspect: Float
        get() {
            val raw = when {
                aspect.isFinite() && aspect > 0.1f -> aspect
                width > 0 && height > 0 -> width.toFloat() / height.toFloat()
                else -> 16f / 9f
            }
            val rotated = ((rotateDeg % 360) + 360) % 360
            return if (rotated == 90 || rotated == 270) {
                if (raw > 0.05f) 1f / raw else 1f
            } else {
                raw
            }
        }
}

data class OrientationFeatures(
    val effectiveAspect: Float,
    val activeContentAspect: Float,
    val blackBarRatio: Float,
    val durationSec: Double,
    val folderPortraitHint: Boolean,
) {
    val durationNorm: Float
        get() = (durationSec / 600.0).toFloat().coerceIn(0f, 1f)

    val aspectBucket: String
        get() = when {
            activeContentAspect < 0.72f -> "tall_portrait"
            activeContentAspect < 0.95f -> "portrait"
            activeContentAspect <= 1.05f -> "square"
            activeContentAspect <= 1.40f -> "classic_4_3"
            activeContentAspect <= 1.90f -> "wide_16_9"
            else -> "ultrawide"
        }
}

data class AdaptiveOrientationResult(
    val decision: OrientationDecision,
    val landscapeConfidence: Float,
    val recommendedAspectMode: AspectMode,
    val activeContentAspect: Float,
    val blackBarRatio: Float,
    val features: OrientationFeatures,
)

/**
 * Two-stage, low-battery Adaptive Frame-Ratio & Orientation Engine:
 * - **Stage 1 (<1 ms on `file-loaded`):** Instant metadata orientation from `video-params`.
 * - **Stage 2 (Async off main thread):** Smooths early non-black active-frame crop samples
 *   in a zero-allocation [FrameAspectRingBuffer] and scores `[effectiveAspect, activeAspect,
 *   blackBarRatio, duration, folderHint]` with a lightweight persisted linear perceptron.
 * - **Online Adaptation:** Updates local perceptron weights & aspect-bucket bias when the
 *   user manually rotates within the first 10 seconds of playback.
 */
class AdaptiveOrientationEngine {

    private val ringBuffer = FrameAspectRingBuffer(capacity = 12)
    private val resultCache = MediaLruCache<String, AdaptiveOrientationResult>(capacity = 128)

    var isLockedByUserForSession: Boolean = false
        private set

    var lastFeatures: OrientationFeatures? = null
        private set

    private var sessionStartMs: Long = 0L

    fun onNewVideoSession() {
        isLockedByUserForSession = false
        lastFeatures = null
        ringBuffer.clear()
        sessionStartMs = System.currentTimeMillis()
    }

    fun lockForSession() {
        isLockedByUserForSession = true
    }

    fun canAdaptFromManualRotate(nowMs: Long = System.currentTimeMillis()): Boolean =
        (nowMs - sessionStartMs) in 0..10_000L && lastFeatures != null

    fun getCachedResult(mediaKey: String): AdaptiveOrientationResult? = resultCache.get(mediaKey)

    /**
     * Stage 1 (<1 ms synchronous metadata pass).
     */
    fun evaluateStage1(
        params: VideoGeometryParams,
        durationSec: Double,
        folderNameOrPath: String,
        weights: AdaptiveOrientationWeights,
    ): AdaptiveOrientationResult {
        val eff = params.effectiveAspect
        val features = OrientationFeatures(
            effectiveAspect = eff,
            activeContentAspect = eff,
            blackBarRatio = 0f,
            durationSec = durationSec,
            folderPortraitHint = SeriesParser.isPortraitFolderHint(folderNameOrPath),
        )
        lastFeatures = features

        val decision = when {
            eff < 0.95f -> OrientationDecision.PORTRAIT
            eff > 1.05f -> OrientationDecision.LANDSCAPE
            else -> scoreDecision(features, weights).first
        }
        val confidence = scoreDecision(features, weights).second
        return AdaptiveOrientationResult(
            decision = decision,
            landscapeConfidence = confidence,
            recommendedAspectMode = AspectMode.FIT,
            activeContentAspect = eff,
            blackBarRatio = 0f,
            features = features,
        )
    }

    /**
     * Records a non-black active-frame sample from Stage 2 probing into the circular buffer.
     */
    fun pushActiveFrameSample(activeWidth: Int, activeHeight: Int, frameWidth: Int, frameHeight: Int) {
        if (activeWidth <= 0 || activeHeight <= 0 || frameWidth <= 0 || frameHeight <= 0) return
        val activeArea = activeWidth.toFloat() * activeHeight.toFloat()
        val frameArea = frameWidth.toFloat() * frameHeight.toFloat()
        if (frameArea <= 0f) return
        val blackRatio = (1f - (activeArea / frameArea)).coerceIn(0f, 0.95f)
        val activeAspect = activeWidth.toFloat() / activeHeight.toFloat()
        ringBuffer.push(activeAspect, blackRatio)
    }

    /**
     * Stage 2 evaluation combining the smoothed ring buffer median with the on-device perceptron.
     */
    fun evaluateStage2(
        mediaKey: String,
        params: VideoGeometryParams,
        durationSec: Double,
        folderNameOrPath: String,
        weights: AdaptiveOrientationWeights,
    ): AdaptiveOrientationResult {
        val eff = params.effectiveAspect
        val medianActive = ringBuffer.medianAspect() ?: eff
        val medianBlackBar = ringBuffer.medianBlackBarRatio()
        val features = OrientationFeatures(
            effectiveAspect = eff,
            activeContentAspect = medianActive,
            blackBarRatio = medianBlackBar,
            durationSec = durationSec,
            folderPortraitHint = SeriesParser.isPortraitFolderHint(folderNameOrPath),
        )
        lastFeatures = features

        val (decision, confidence) = scoreDecision(features, weights)
        val recommendedCrop = if (medianBlackBar >= 0.22f && kotlin.math.abs(medianActive - eff) >= 0.18f) {
            AspectMode.CROP
        } else {
            AspectMode.FIT
        }

        val result = AdaptiveOrientationResult(
            decision = decision,
            landscapeConfidence = confidence,
            recommendedAspectMode = recommendedCrop,
            activeContentAspect = medianActive,
            blackBarRatio = medianBlackBar,
            features = features,
        )
        resultCache.put(mediaKey, result)
        return result
    }

    /**
     * Lightweight online perceptron score: returns `(decision, P(landscape))`.
     */
    fun scoreDecision(
        features: OrientationFeatures,
        weights: AdaptiveOrientationWeights,
    ): Pair<OrientationDecision, Float> {
        val folderVal = if (features.folderPortraitHint) 1f else 0f
        val bucketBias = readBucketBias(weights.bucketBiasJson, features.aspectBucket)
        val logit = weights.wEffectiveAspect * features.effectiveAspect +
            weights.wActiveAspect * features.activeContentAspect +
            weights.wBlackBarRatio * features.blackBarRatio +
            weights.wDurationNorm * features.durationNorm +
            weights.wFolderPortraitHint * folderVal +
            weights.bias +
            bucketBias

        val probLandscape = sigmoid(logit)
        val decision = if (probLandscape >= 0.5f) OrientationDecision.LANDSCAPE else OrientationDecision.PORTRAIT
        return decision to probLandscape
    }

    /**
     * Online adaptation step when the user manually overrides orientation within the first 10 seconds.
     */
    fun adaptWeights(
        current: AdaptiveOrientationWeights,
        features: OrientationFeatures,
        userChose: OrientationDecision,
        learningRate: Float = 0.18f,
    ): AdaptiveOrientationWeights {
        val target = if (userChose == OrientationDecision.LANDSCAPE) 1f else 0f
        val predicted = scoreDecision(features, current).second
        val error = target - predicted
        val folderVal = if (features.folderPortraitHint) 1f else 0f

        val nextBucketBias = updateBucketBias(
            json = current.bucketBiasJson,
            bucket = features.aspectBucket,
            delta = (learningRate * error * 1.5f).coerceIn(-0.6f, 0.6f),
        )

        return current.copy(
            wEffectiveAspect = (current.wEffectiveAspect + learningRate * error * features.effectiveAspect).coerceIn(0.2f, 6f),
            wActiveAspect = (current.wActiveAspect + learningRate * error * features.activeContentAspect).coerceIn(0.2f, 8f),
            wBlackBarRatio = (current.wBlackBarRatio + learningRate * error * features.blackBarRatio).coerceIn(-3f, 3f),
            wDurationNorm = (current.wDurationNorm + learningRate * error * features.durationNorm).coerceIn(-2f, 2f),
            wFolderPortraitHint = (current.wFolderPortraitHint + learningRate * error * folderVal).coerceIn(-4f, 2f),
            bias = (current.bias + learningRate * error).coerceIn(-12f, 4f),
            bucketBiasJson = nextBucketBias,
        )
    }

    private fun sigmoid(x: Float): Float {
        val clamped = x.coerceIn(-16f, 16f)
        return (1.0 / (1.0 + exp(-clamped.toDouble()))).toFloat()
    }

    private fun readBucketBias(json: String, bucket: String): Float {
        if (json.isBlank() || json == "{}") return 0f
        return parseBucketMap(json)[bucket] ?: 0f
    }

    private fun updateBucketBias(json: String, bucket: String, delta: Float): String {
        val map = parseBucketMap(json).toMutableMap()
        val prev = map[bucket] ?: 0f
        map[bucket] = (prev + delta).coerceIn(-4.0f, 4.0f)
        return map.entries.joinToString(prefix = "{", postfix = "}", separator = ",") { (k, v) ->
            "\"$k\":$v"
        }
    }

    private fun parseBucketMap(json: String): Map<String, Float> {
        val trimmed = json.trim().removePrefix("{").removeSuffix("}").trim()
        if (trimmed.isEmpty()) return emptyMap()
        val out = HashMap<String, Float>()
        for (entry in trimmed.split(',')) {
            val parts = entry.split(':', limit = 2)
            if (parts.size != 2) continue
            val k = parts[0].trim().trim('"')
            val v = parts[1].trim().toFloatOrNull() ?: continue
            if (k.isNotEmpty()) out[k] = v
        }
        return out
    }
}
