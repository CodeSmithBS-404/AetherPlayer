package com.aether.player.player

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.nativebridge.AetherNativeBridge
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import androidx.core.net.toUri
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * Automatic chapter detection engine for videos/movies without embedded chapters:
 * - Only runs for videos >= 300s (5 minutes).
 * - Samples scaled 96x54 keyframes on a cancellable Dispatchers.IO coroutine.
 * - Scores inner 65% height via C++20 [AetherNativeBridge.scoreFrameLumaAndHist]
 *   (fade-to-black + histogram spike detection) with NMS spacing and uniform fallback.
 * - Persists generated chapters in `filesDir/auto_chapters_cache/` for <5ms repeat loads.
 */
object AutoChapterGenerator {

    private const val CACHE_DIR_NAME = "auto_chapters_cache"
    const val MIN_DURATION_SEC = 300.0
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

    /** Instant cache load (<5 ms); returns empty list if not cached. */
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
                    title = obj.optString("title", "Scene ${i + 1}"),
                    startSeconds = obj.optDouble("startSeconds", 0.0),
                    isSkipTarget = false,
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun saveCached(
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

    /** Deletes all cached auto-generated chapter files; returns count removed. */
    fun clearCache(context: Context): Int {
        val dir = cacheDir(context)
        val files = dir.listFiles() ?: return 0
        var removed = 0
        for (f in files) {
            if (f.delete()) removed++
        }
        return removed
    }

    /**
     * Returns cached auto-chapters immediately, or samples scaled keyframes on Dispatchers.IO
     * to detect natural scene breaks and saves the result to disk.
     */
    suspend fun generateOrLoad(
        context: Context,
        sourceUriOrPath: String,
        filePathHint: String? = null,
        fileSizeBytes: Long = 0L,
        durationSec: Double,
    ): List<ChapterInfo> = withContext(Dispatchers.IO) {
        if (durationSec < MIN_DURATION_SEC) return@withContext emptyList()
        val durationMs = (durationSec * 1000.0).toLong()
        val key = filePathHint?.takeIf { it.isNotBlank() } ?: sourceUriOrPath

        val cached = loadCached(context, key, fileSizeBytes, durationMs)
        if (cached.isNotEmpty()) return@withContext cached

        val intervalSec = if (durationSec > LONG_MOVIE_THRESHOLD_SEC) 12.0 else 5.0
        val samples = ArrayList<FrameSample>((durationSec / intervalSec).toInt() + 2)
        val pixels = IntArray(SAMPLE_W * SAMPLE_H)
        var retriever: MediaMetadataRetriever? = null

        try {
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND) }
            retriever = MediaMetadataRetriever()
            var dataSourceSet = false

            // 1. Prefer Scoped Storage ParcelFileDescriptor for content:// URIs
            if (sourceUriOrPath.startsWith("content://")) {
                runCatching {
                    context.applicationContext.contentResolver
                        .openFileDescriptor(sourceUriOrPath.toUri(), "r")
                        ?.use { pfd ->
                            retriever.setDataSource(pfd.fileDescriptor)
                            dataSourceSet = true
                        }
                }.onFailure { e ->
                    android.util.Log.w("AetherPlaybackEngine", "AutoChapter openFileDescriptor failed: ${e.message}")
                }
            }

            // 2. Fallback to direct file path when readable
            if (!dataSourceSet && !filePathHint.isNullOrBlank() && File(filePathHint).isFile) {
                runCatching {
                    retriever.setDataSource(filePathHint)
                    dataSourceSet = true
                }.onFailure { e ->
                    android.util.Log.w("AetherPlaybackEngine", "AutoChapter file path failed: ${e.message}")
                }
            }

            // 3. Final fallback to ContentResolver URI or raw path string
            if (!dataSourceSet) {
                runCatching {
                    if (sourceUriOrPath.startsWith("content://") || sourceUriOrPath.startsWith("file://")) {
                        retriever.setDataSource(context.applicationContext, sourceUriOrPath.toUri())
                    } else {
                        retriever.setDataSource(sourceUriOrPath)
                    }
                    dataSourceSet = true
                }.onFailure { e ->
                    android.util.Log.w("AetherPlaybackEngine", "AutoChapter URI fallback failed: ${e.message}")
                }
            }

            if (dataSourceSet) {
                var t = 0.0
                while (t < durationSec) {
                    coroutineContext.ensureActive()
                    val timeUs = (t * 1_000_000.0).toLong()
                    val bmp = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                timeUs,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                SAMPLE_W,
                                SAMPLE_H,
                            )
                        } else {
                            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                    }.getOrNull()

                    if (bmp != null) {
                        val w = bmp.width.coerceAtMost(SAMPLE_W)
                        val h = bmp.height.coerceAtMost(SAMPLE_H)
                        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
                        bmp.recycle()
                        val hist = FloatArray(16)
                        val mean = AetherNativeBridge.scoreFrameLumaAndHist(pixels, w, h, hist)
                        samples.add(FrameSample(timeSec = t, meanLuma = mean, hist16 = hist))
                    }
                    t += intervalSec
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Throwable) {
            android.util.Log.w("AetherPlaybackEngine", "AutoChapter sampling error: ${e.message}")
        } finally {
            runCatching { retriever?.release() }
        }

        coroutineContext.ensureActive()
        val chapters = detectChaptersFromSamples(samples, durationSec)
        saveCached(context, key, fileSizeBytes, durationMs, chapters)
        chapters
    }

    /**
     * Pure JVM-testable chapter boundary detector:
     * - Ignores boundaries inside the first 45s and last 45s.
     * - Detects fade-to-black transitions and major histogram L1 diff spikes.
     * - Applies non-maximum suppression (`>= 180s` for >45 min movies, `>= 90s` otherwise).
     * - Falls back to clean uniform intervals (6–8 segments) when < 3 strong breaks exist.
     */
    fun detectChaptersFromSamples(
        samples: List<FrameSample>,
        durationSec: Double,
    ): List<ChapterInfo> {
        if (durationSec < MIN_DURATION_SEC) return emptyList()
        val isLongMovie = durationSec > LONG_MOVIE_THRESHOLD_SEC
        val minSpacingSec = if (isLongMovie) 180.0 else 90.0
        val maxChapters = 12
        val maxCandidates = maxChapters - 1 // Scene 1 is always at 0.0

        data class Candidate(val timeSec: Double, val score: Float)
        val candidates = ArrayList<Candidate>()

        for (i in 1 until samples.size) {
            val prev = samples[i - 1]
            val cur = samples[i]
            val t = cur.timeSec
            if (t < EDGE_IGNORE_SEC || t > durationSec - EDGE_IGNORE_SEC) continue

            var histDiff = 0f
            for (b in 0 until 16) {
                histDiff += abs(cur.hist16[b] - prev.hist16[b])
            }
            val isDarkFade = cur.meanLuma < DARK_LUMA_THRESHOLD ||
                (prev.meanLuma < DARK_LUMA_THRESHOLD && cur.meanLuma >= DARK_LUMA_THRESHOLD)
            val isSpike = histDiff >= HIST_SPIKE_THRESHOLD

            if (isDarkFade || isSpike) {
                val score = histDiff + if (isDarkFade) 0.55f else 0f
                candidates.add(Candidate(t, score))
            }
        }

        // Non-maximum suppression: pick strongest boundaries respecting minimum spacing
        val selectedTimes = ArrayList<Double>()
        for (cand in candidates.sortedByDescending { it.score }) {
            if (selectedTimes.size >= maxCandidates) break
            if (selectedTimes.none { abs(it - cand.timeSec) < minSpacingSec }) {
                selectedTimes.add(cand.timeSec)
            }
        }

        // Uniform fallback when fewer than 3 strong scene breaks were found
        val finalTimes: List<Double> = if (selectedTimes.size < 3) {
            val segments = if (isLongMovie) 8 else 6
            val step = durationSec / segments.toDouble()
            List(segments) { idx -> idx * step }
        } else {
            buildList {
                add(0.0)
                addAll(selectedTimes.sorted())
            }
        }

        return finalTimes.mapIndexed { idx, timeSec ->
            ChapterInfo(
                index = idx,
                title = "Scene ${idx + 1}",
                startSeconds = timeSec,
                isSkipTarget = false,
            )
        }
    }
}
