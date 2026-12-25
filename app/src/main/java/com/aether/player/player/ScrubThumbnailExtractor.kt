package com.aether.player.player

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Extracts lightweight ~240x135 keyframe scrubbing preview thumbnails off the main thread
 * using a single-threaded IO dispatcher, 2-second bucket quantization, and a ~16 MB LRU cache.
 */
class ScrubThumbnailExtractor(private val context: Context) {

    private val appContext = context.applicationContext
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val singleIoDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + singleIoDispatcher)

    private val cache = object : LruCache<Long, Bitmap>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: Long, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    private var retriever: MediaMetadataRetriever? = null
    private var preparedSourceKey: String? = null
    private var activeJob: Job? = null

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _activeBucketSec = MutableStateFlow<Long>(-1L)

    fun prepare(sourceUriOrPath: String, filePathHint: String? = null) {
        val key = filePathHint?.takeIf { it.isNotBlank() && File(it).isFile } ?: sourceUriOrPath
        if (key == preparedSourceKey && retriever != null) return
        resetSource()
        preparedSourceKey = key
        scope.launch {
            runCatching {
                val r = MediaMetadataRetriever()
                if (filePathHint != null && File(filePathHint).isFile) {
                    r.setDataSource(filePathHint)
                } else if (sourceUriOrPath.startsWith("content://") || sourceUriOrPath.startsWith("file://")) {
                    r.setDataSource(appContext, Uri.parse(sourceUriOrPath))
                } else {
                    r.setDataSource(sourceUriOrPath)
                }
                retriever = r
            }.onFailure {
                runCatching { retriever?.release() }
                retriever = null
            }
        }
    }

    fun requestFrame(positionSec: Double) {
        val bucket = bucketForSeconds(positionSec)
        if (bucket == _activeBucketSec.value && _previewBitmap.value != null) return
        _activeBucketSec.value = bucket

        cache.get(bucket)?.let { cached ->
            activeJob?.cancel()
            _previewBitmap.value = cached
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                val r = retriever ?: return@launch
                val timeUs = bucket * 1_000_000L
                val bmp = runCatching {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                        r.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            THUMB_WIDTH,
                            THUMB_HEIGHT,
                        )
                    } else {
                        r.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { raw ->
                            Bitmap.createScaledBitmap(raw, THUMB_WIDTH, THUMB_HEIGHT, true)
                        }
                    }
                }.getOrNull()
                if (bmp != null) {
                    cache.put(bucket, bmp)
                    if (_activeBucketSec.value == bucket) {
                        _previewBitmap.value = bmp
                    }
                }
            } catch (_: CancellationException) {
                // Superseded by a newer drag bucket
            }
        }
    }

    fun clearPreview() {
        activeJob?.cancel()
        _activeBucketSec.value = -1L
        _previewBitmap.value = null
    }

    fun resetSource() {
        activeJob?.cancel()
        activeJob = null
        preparedSourceKey = null
        _activeBucketSec.value = -1L
        _previewBitmap.value = null
        cache.evictAll()
        val old = retriever
        retriever = null
        if (old != null) {
            scope.launch { runCatching { old.release() } }
        }
    }

    fun release() {
        activeJob?.cancel()
        val old = retriever
        retriever = null
        preparedSourceKey = null
        _previewBitmap.value = null
        cache.evictAll()
        runCatching { old?.release() }
        scope.cancel()
    }

    companion object {
        const val THUMB_WIDTH = 240
        const val THUMB_HEIGHT = 135
        const val BUCKET_SECONDS = 2L
        private const val MAX_CACHE_BYTES = 16 * 1024 * 1024

        /** Quantizes any timestamp in seconds to a 2-second LRU cache bucket. */
        fun bucketForSeconds(positionSec: Double): Long {
            val safe = positionSec.coerceAtLeast(0.0)
            return (safe / BUCKET_SECONDS.toDouble()).toLong() * BUCKET_SECONDS
        }
    }
}
