package com.aether.player.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.core.net.toUri
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.nativebridge.AetherNativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * Guaranteed Two-Stage Automatic Chapter Detection Engine (`v4.0.0` Rocket Core):
 * - **Stage 1 (<10ms):** Check persistent disk cache first; if absent, immediately emit clean
 *   evenly-spaced chapters (`Chapter 1`, `Chapter 2`...) so ticks & `< Ch X >` work instantaneously.
 * - **Stage 2 (C++20 Native Refinement):** On `Dispatchers.IO` (`THREAD_PRIORITY_BACKGROUND`),
 *   sample `96x54` keyframes via `ParcelFileDescriptor` + `MediaMetadataRetriever` and score them
 *   directly via C++20 `AndroidBitmap_lockPixels` (`analyzeFrameLumaAndHistogram`).
 */
object AutoChapterGenerator {

    private const val TAG = "AetherPlaybackEngine"
    private const val CACHE_DIR_NAME = "auto_chapters_cache"
    const val MIN_DURATION_SEC = 180.0 // 3 minutes
    const val EDGE_IGNORE_SEC = 45.0
    private const val LONG_MOVIE_THRESHOLD_SEC = 2700.0 // 45 min
    private const val SAMPLE_W = 96
    private const val SAMPLE_H = 54
    private const val DARK_LUMA_THRESHOLD = 0.085f
    private const val HIST_SPIKE_THRESHOLD = 0.42f

    data class FrameSample(
        val timeSec: Double,
        val meanLuma: Float,
        val hist16: FloatArray,
    )

    private fun cacheDir(context: Context): File =
        File(context.applicationContext.filesDir, CACHE_DIR_NAME).apply { mkdirs() }

    private fun cacheKey(sourceKey: String, fileSizeBytes: Long, durationMs: Long): String {
        val raw = "$sourceKey|$fileSizeBytes|$durationMs"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    private fun cacheFile(context: Context, sourceKey: String, fileSizeBytes: Long, durationMs: Long): File =
        File(cacheDir(context), "${cacheKey(sourceKey, fileSizeBytes, durationMs)}.json")

    /** Instant Stage 1 evenly-spaced chapters (`6..10` segments). */
    fun uniformChapters(durationSec: Double): List<ChapterInfo> {
        if (durationSec < MIN_DURATION_SEC) return emptyList()
        val parts = when {
            durationSec > 5400.0 -> 10
            durationSec > LONG_MOVIE_THRESHOLD_SEC -> 8
            else -> 6
        }
        return splitIntoParts(durationSec, parts)
    }

    /** Instant manual chapter splitting by fixed interval in seconds (e.g. 5m, 10m, 15m). */
    fun splitByInterval(durationSec: Double, intervalSec: Double): List<ChapterInfo> {
        if (durationSec <= 10.0 || intervalSec <= 10.0) return emptyList()
        val chapters = ArrayList<ChapterInfo>()
        var t = 0.0
        var idx = 0
        while (t < durationSec - 5.0 && idx < 40) {
            chapters.add(ChapterInfo(index = idx, title = "Chapter ${idx + 1}", startSeconds = t, isSkipTarget = false))
            t += intervalSec
            idx++
        }
        return chapters
    }

    /** Instant manual chapter splitting into an exact count of equal parts. */
    fun splitIntoParts(durationSec: Double, parts: Int): List<ChapterInfo> {
        val safeParts = parts.coerceIn(2, 24)
        if (durationSec <= safeParts.toDouble()) return emptyList()
        val step = durationSec / safeParts.toDouble()
        return List(safeParts) { idx ->
            ChapterInfo(index = idx, title = "Chapter ${idx + 1}", startSeconds = idx * step, isSkipTarget = false)
        }
    }

    fun loadCached(
        context: Context,
        sourceKey: String,
        fileSizeBytes: Long,
        durationMs: Long,
    ): List<ChapterInfo> {
        val file = cacheFile(context, sourceKey, fileSizeBytes, durationMs)
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            List(arr.length()) { i ->
                val obj = arr.getJSONObject(i)
                ChapterInfo(
                    index = obj.optInt("index", i),
                    title = obj.optString("title", "Chapter ${i + 1}"),
                    startSeconds = obj.optDouble("startSeconds", 0.0),
                    isSkipTarget = false,
                )
            }
        }.getOrDefault(emptyList())
    }

    fun saveCached(
        context: Context,
        sourceKey: String,
        fileSizeBytes: Long,
        durationMs: Long,
        chapters: List<ChapterInfo>,
    ) {
        if (chapters.isEmpty()) return
        runCatching {
            val arr = JSONArray()
            for (ch in chapters) {
                arr.put(
                    JSONObject().apply {
                        put("index", ch.index)
                        put("title", ch.title)
                        put("startSeconds", ch.startSeconds)
                    },
                )
            }
            cacheFile(context, sourceKey, fileSizeBytes, durationMs).writeText(arr.toString())
        }
    }

    fun clearCache(context: Context): Int {
        val dir = cacheDir(context)
        val files = dir.listFiles() ?: return 0
        var removed = 0
        for (f in files) {
            if (f.delete()) removed++
        }
        return removed
    }

    /** Stage 2 native C++20 scene-cut refinement using `AndroidBitmap_lockPixels`. */
    suspend fun generateOrLoad(
        context: Context,
        sourceUriOrPath: String,
        filePathHint: String? = null,
        fileSizeBytes: Long = 0L,
        durationSec: Double,
        forceRescan: Boolean = false,
    ): List<ChapterInfo> = withContext(Dispatchers.IO) {
        if (durationSec < MIN_DURATION_SEC) return@withContext emptyList()
        val durationMs = (durationSec * 1000.0).toLong()
        val key = filePathHint?.takeIf { it.isNotBlank() } ?: sourceUriOrPath

        if (!forceRescan) {
            val cached = loadCached(context, key, fileSizeBytes, durationMs)
            if (cached.isNotEmpty()) return@withContext cached
        }

        val intervalSec = if (durationSec > LONG_MOVIE_THRESHOLD_SEC) 12.0 else 5.0
        val samples = ArrayList<FrameSample>((durationSec / intervalSec).toInt() + 2)
        var retriever: MediaMetadataRetriever? = null
        var prevHist: FloatArray? = null

        try {
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            retriever = MediaMetadataRetriever()
            var dataSourceSet = false

            if (sourceUriOrPath.startsWith("content://")) {
                runCatching {
                    context.applicationContext.contentResolver
                        .openFileDescriptor(sourceUriOrPath.toUri(), "r")
                        ?.use { pfd ->
                            retriever.setDataSource(pfd.fileDescriptor)
                            dataSourceSet = true
                        }
                }.onFailure { e -> Log.w(TAG, "AutoChapter openFileDescriptor failed: ${e.message}") }
            }

            if (!dataSourceSet && !filePathHint.isNullOrBlank() && File(filePathHint).isFile) {
                runCatching {
                    retriever.setDataSource(filePathHint)
                    dataSourceSet = true
                }.onFailure { e -> Log.w(TAG, "AutoChapter file path failed: ${e.message}") }
            }

            if (!dataSourceSet) {
                runCatching {
                    if (sourceUriOrPath.startsWith("content://") || sourceUriOrPath.startsWith("file://")) {
                        retriever.setDataSource(context.applicationContext, sourceUriOrPath.toUri())
                    } else {
                        retriever.setDataSource(sourceUriOrPath)
                    }
                    dataSourceSet = true
                }.onFailure { e -> Log.w(TAG, "AutoChapter URI fallback failed: ${e.message}") }
            }

            if (dataSourceSet) {
                var t = 0.0
                while (t < durationSec) {
                    coroutineContext.ensureActive()
                    val timeUs = (t * 1_000_000.0).toLong()
                    val bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, SAMPLE_W, SAMPLE_H)
                        } else {
                            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                    }.getOrNull()

                    if (bmp != null) {
                        val outHist = FloatArray(16)
                        val analysis = AetherNativeBridge.analyzeFrameLumaAndHistogram(bmp, prevHist, outHist)
                        bmp.recycle()
                        prevHist = outHist
                        samples.add(FrameSample(timeSec = t, meanLuma = analysis.meanLuma, hist16 = outHist))
                    }
                    t += intervalSec
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            Log.w(TAG, "AutoChapter Stage 2 error: ${e.message}")
        } finally {
            runCatching { retriever?.release() }
        }

        coroutineContext.ensureActive()
        val chapters = detectChaptersFromSamples(samples, durationSec)
        saveCached(context, key, fileSizeBytes, durationMs, chapters)
        chapters
    }

    fun detectChaptersFromSamples(
        samples: List<FrameSample>,
        durationSec: Double,
    ): List<ChapterInfo> {
        if (durationSec < MIN_DURATION_SEC) return emptyList()
        val isLongMovie = durationSec > LONG_MOVIE_THRESHOLD_SEC
        val minSpacingSec = if (isLongMovie) 180.0 else 90.0
        val maxCandidates = 11 // Chapter 1 is always 0.0 -> max 12 chapters

        data class Candidate(val timeSec: Double, val score: Float)
        val candidates = ArrayList<Candidate>()

        for (i in 1 until samples.size) {
            val prev = samples[i - 1]
            val cur = samples[i]
            val t = cur.timeSec
            if (t < EDGE_IGNORE_SEC || t > durationSec - EDGE_IGNORE_SEC) continue

            var histDiff = 0f
            for (b in 0 until 16) histDiff += abs(cur.hist16[b] - prev.hist16[b])
            val isDarkFade = cur.meanLuma < DARK_LUMA_THRESHOLD ||
                (prev.meanLuma < DARK_LUMA_THRESHOLD && cur.meanLuma >= DARK_LUMA_THRESHOLD)
            if (isDarkFade || histDiff >= HIST_SPIKE_THRESHOLD) {
                candidates.add(Candidate(t, histDiff + if (isDarkFade) 0.55f else 0f))
            }
        }

        val selected = ArrayList<Double>()
        for (cand in candidates.sortedByDescending { it.score }) {
            if (selected.size >= maxCandidates) break
            if (selected.none { abs(it - cand.timeSec) < minSpacingSec }) {
                selected.add(cand.timeSec)
            }
        }

        val finalTimes: List<Double> = if (selected.size < 3) {
            return uniformChapters(durationSec)
        } else {
            buildList {
                add(0.0)
                addAll(selected.sorted())
            }
        }

        return finalTimes.mapIndexed { idx, timeSec ->
            ChapterInfo(index = idx, title = "Scene ${idx + 1}", startSeconds = timeSec, isSkipTarget = false)
        }
    }
}
