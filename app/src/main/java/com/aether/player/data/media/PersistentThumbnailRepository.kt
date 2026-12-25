package com.aether.player.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * High-Speed Persistent Disk Thumbnail & Album Art Repository (`filesDir/thumb_cache/`):
 * - **4 bounded IO workers** with a **priority queue** so visible folders & cards decode FIRST.
 * - **Per-file `2500 ms` timeout** on both `loadThumbnail` and `MediaMetadataRetriever` so a single
 *   multi-GB MKV can never stall the thumbnail queue.
 * - **Fast-first pipeline:**
 *   - **Tier 1 (Android 10+):** `ContentResolver.loadThumbnail(uri, Size(360, 202), cancelSignal)` (ms, zero full scan).
 *   - **Tier 2 (Fallback):** `MediaMetadataRetriever.getScaledFrameAtTime(frameUs, OPTION_CLOSEST_SYNC, 360, 202)`
 *     (mid-video `18%` clamped `15s..90s`, retrying at `35%` if pure black).
 *   - **Tier 3:** First keyframe (`0L`) fallback for exotic MKV/HEVC/AV1 streams.
 * - Pre-indexes existing disk JPEGs into an O(1) memory map so Folder & Video cards show cached
 *   thumbnails instantaneously with zero `listFiles()` I/O on the UI thread.
 */
class PersistentThumbnailRepository(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val thumbDir = File(appContext.filesDir, "thumb_cache").apply { mkdirs() }
    private val albumArtDir = File(appContext.filesDir, "album_art_cache").apply { mkdirs() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Dedicated bounded executor for MediaMetadataRetriever so hung native calls respect the 2500 ms timeout
    private val retrieverExecutor = Executors.newFixedThreadPool(4) { r ->
        Thread(r, "AetherThumbRetriever").apply { isDaemon = true }
    }

    private data class ThumbJob(
        val contentUri: String,
        val mediaId: String,
        val dest: File,
        val durationMs: Long,
        val positionMs: Long,
        val priority: Boolean,
        val albumId: Long = 0L,
    )

    private val queueLock = Any()
    private val pendingQueue = ArrayDeque<ThumbJob>()
    private val workerWake = Channel<Unit>(Channel.CONFLATED)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    // O(1) in-memory index mapping mediaId (or "album_<id>") -> cached JPEG File (zero main-thread stat/alloc)
    private val diskIndexByMediaId = ConcurrentHashMap<String, File>()
    private val mediaIdCache = ConcurrentHashMap<String, String>()

    @Volatile
    private var pausedForFling = false

    private val readyNotifyScheduled = AtomicBoolean(false)

    // Batched global version (coalesced 150ms) for lightweight observers such as AudioPlayerOverlay
    private val _readyVersion = MutableStateFlow(0L)
    val readyVersion: StateFlow<Long> = _readyVersion.asStateFlow()

    // Per-item completion signal so only the single matching card recomposes
    private val _readyIds = MutableSharedFlow<String>(
        extraBufferCapacity = 256,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val readyIds: SharedFlow<String> = _readyIds.asSharedFlow()

    // Bumped once when a fling settles so visible uncached cards enqueue without flooding during scroll
    private val _scrollIdleVersion = MutableStateFlow(0L)
    val scrollIdleVersion: StateFlow<Long> = _scrollIdleVersion.asStateFlow()

    init {
        // Warm O(1) memory index off main thread
        scope.launch {
            thumbDir.listFiles()?.forEach { file ->
                if (file.isFile && file.length() > 512L && file.name.endsWith(".jpg")) {
                    val mediaId = file.name.substringBefore('_')
                    if (mediaId.isNotEmpty()) {
                        diskIndexByMediaId[mediaId] = file
                    }
                }
            }
            albumArtDir.listFiles()?.forEach { file ->
                if (file.isFile && file.length() > 512L && file.name.endsWith(".jpg")) {
                    val albumKey = file.name.removeSuffix(".jpg")
                    if (albumKey.isNotEmpty()) {
                        diskIndexByMediaId[albumKey] = file
                    }
                }
            }
            if (diskIndexByMediaId.isNotEmpty()) {
                _readyVersion.value = _readyVersion.value + 1L
            }
        }
        // Start 4 bounded IO workers consuming the priority deque
        repeat(WORKER_COUNT) {
            scope.launch { workerLoop() }
        }
    }

    fun setFlingPaused(paused: Boolean) {
        val wasPaused = pausedForFling
        pausedForFling = paused
        if (!paused) {
            workerWake.trySend(Unit)
            if (wasPaused) {
                _scrollIdleVersion.value = _scrollIdleVersion.value + 1L
                if (readyNotifyScheduled.compareAndSet(false, true)) {
                    scope.launch {
                        delay(READY_BATCH_MS)
                        readyNotifyScheduled.set(false)
                        if (!pausedForFling) {
                            _readyVersion.value = _readyVersion.value + 1L
                        }
                    }
                }
            }
        }
    }

    private fun scheduleReadyVersionBump() {
        if (pausedForFling) return
        if (readyNotifyScheduled.compareAndSet(false, true)) {
            scope.launch {
                delay(READY_BATCH_MS)
                readyNotifyScheduled.set(false)
                if (!pausedForFling) {
                    _readyVersion.value = _readyVersion.value + 1L
                }
            }
        }
    }

    fun mediaIdFor(contentUri: String): String = extractMediaId(contentUri)

    /** Stable Coil memory/disk cache key for a video thumbnail file. */
    fun cacheKeyFor(contentUri: String?, dateModifiedSec: Long): String =
        if (contentUri.isNullOrBlank()) "" else "thumb_${extractMediaId(contentUri)}_${dateModifiedSec}"

    /** Stable Coil memory/disk cache key for an album art thumbnail file. */
    fun albumCacheKey(albumId: Long): String = "album_$albumId"

    /** Returns existing cached video thumbnail [File] via O(1) memory index (zero main-thread disk I/O), or `null` if queued. */
    fun getCachedVideoThumbnail(
        contentUri: String,
        dateModifiedSec: Long,
        durationMs: Long,
        positionMs: Long = 0L,
        priority: Boolean = false,
    ): File? {
        val id = extractMediaId(contentUri)
        diskIndexByMediaId[id]?.let { return it }
        if (!pausedForFling) {
            val file = File(thumbDir, "${id}_${dateModifiedSec}.jpg")
            enqueueVideoThumbnail(contentUri, id, file, durationMs, positionMs, priority = priority)
        }
        return null
    }

    /**
     * Instant folder thumbnail lookup:
     * 1. Checks ALL candidate video URIs in the folder against the O(1) in-memory map for ANY existing JPEG.
     * 2. If none cached yet (and not actively flinging), prioritizes generating `previewUri` at the front of the 4-worker queue.
     */
    fun getCachedFolderThumbnail(
        candidateUris: List<String>,
        previewUri: String?,
        previewDateModifiedSec: Long,
        previewDurationMs: Long,
    ): File? {
        if (!previewUri.isNullOrBlank()) {
            diskIndexByMediaId[extractMediaId(previewUri)]?.let { return it }
        }
        for (uri in candidateUris) {
            diskIndexByMediaId[extractMediaId(uri)]?.let { return it }
        }
        if (!pausedForFling && !previewUri.isNullOrBlank()) {
            val id = extractMediaId(previewUri)
            val dest = File(thumbDir, "${id}_${previewDateModifiedSec}.jpg")
            enqueueVideoThumbnail(previewUri, id, dest, previewDurationMs, 0L, priority = true)
        }
        return null
    }

    /** Returns existing cached album art [File] via O(1) memory index (zero main-thread disk I/O), or `null` if queued. */
    fun getCachedAlbumArt(albumId: Long): File? {
        if (albumId <= 0L) return null
        val key = "album_$albumId"
        diskIndexByMediaId[key]?.let { return it }
        if (!pausedForFling) {
            val file = File(albumArtDir, "$key.jpg")
            enqueueAlbumArt(albumId, key, file)
        }
        return null
    }

    /** O(1) non-blocking memory-only lookup of an existing cached video thumbnail (zero main-thread disk I/O). */
    fun peekVideoThumbnail(contentUri: String?, dateModifiedSec: Long = 0L): File? {
        if (contentUri.isNullOrBlank()) return null
        return diskIndexByMediaId[extractMediaId(contentUri)]
    }

    private fun enqueueVideoThumbnail(
        contentUri: String,
        mediaId: String,
        dest: File,
        durationMs: Long,
        positionMs: Long,
        priority: Boolean,
    ) {
        val key = dest.name
        if (!inFlight.add(key)) return

        val job = ThumbJob(contentUri, mediaId, dest, durationMs, positionMs, priority)
        synchronized(queueLock) {
            if (priority) {
                pendingQueue.addFirst(job)
            } else {
                pendingQueue.addLast(job)
            }
        }
        workerWake.trySend(Unit)
    }

    private fun enqueueAlbumArt(albumId: Long, key: String, dest: File) {
        if (!inFlight.add(key)) return
        val job = ThumbJob(contentUri = "", mediaId = key, dest = dest, durationMs = 0L, positionMs = 0L, priority = false, albumId = albumId)
        synchronized(queueLock) {
            pendingQueue.addLast(job)
        }
        workerWake.trySend(Unit)
    }

    private suspend fun workerLoop() {
        while (true) {
            if (pausedForFling) {
                workerWake.receive()
                continue
            }
            val job: ThumbJob?
            val hasMore: Boolean
            synchronized(queueLock) {
                job = if (pendingQueue.isEmpty()) null else pendingQueue.removeFirst()
                hasMore = pendingQueue.isNotEmpty()
            }
            if (job == null) {
                workerWake.receive()
                continue
            }
            // Keep all 4 workers busy while queue has work
            if (hasMore && !pausedForFling) workerWake.trySend(Unit)
            try {
                if (job.albumId > 0L) {
                    processAlbumArtJob(job)
                } else {
                    processVideoJob(job)
                }
            } finally {
                inFlight.remove(if (job.albumId > 0L) job.mediaId else job.dest.name)
            }
        }
    }

    private fun processVideoJob(job: ThumbJob) {
        val dest = job.dest
        if (dest.isFile && dest.length() > 512L) {
            diskIndexByMediaId[job.mediaId] = dest
            _readyIds.tryEmit(job.mediaId)
            scheduleReadyVersionBump()
            return
        }
        val uri = Uri.parse(job.contentUri)
        var bitmap: Bitmap? = null

        // Tier 1 (FASTEST): Android 10+ OS cached thumbnail store (milliseconds, zero full-file scan)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bitmap = loadSystemThumbnailWithTimeout(uri, THUMB_TIMEOUT_MS)
            if (bitmap != null && isMostlyBlack(bitmap)) {
                bitmap.recycle()
                bitmap = null
            }
        }

        // Tier 2: MediaMetadataRetriever mid-video frame (with strict 2500 ms per-file timeout)
        if (bitmap == null) {
            val targetMs = when {
                job.positionMs in 5_000L..(job.durationMs - 5_000L).coerceAtLeast(5_000L) -> job.positionMs
                job.durationMs > 20_000L -> (job.durationMs * 0.18).toLong().coerceIn(15_000L, 90_000L)
                job.durationMs > 4_000L -> (job.durationMs * 0.25).toLong()
                else -> 1_000L
            }
            bitmap = extractWithRetrieverTimeout(uri, targetMs * 1000L, THUMB_TIMEOUT_MS)
            if (bitmap != null && isMostlyBlack(bitmap)) {
                bitmap.recycle()
                val retryMs = if (job.durationMs > 10_000L) (job.durationMs * 0.35).toLong() else 3_000L
                bitmap = extractWithRetrieverTimeout(uri, retryMs * 1000L, THUMB_TIMEOUT_MS)
                if (bitmap != null && isMostlyBlack(bitmap)) {
                    bitmap.recycle()
                    bitmap = null
                }
            }
        }

        // Tier 3: First keyframe fallback for exotic MKV/HEVC/AV1 streams
        if (bitmap == null) {
            bitmap = extractWithRetrieverTimeout(uri, 0L, THUMB_TIMEOUT_MS)
        }

        if (bitmap != null) {
            val ok = writeAtomicJpeg(bitmap, dest, quality = 82)
            bitmap.recycle()
            if (ok) {
                diskIndexByMediaId[job.mediaId] = dest
                _readyIds.tryEmit(job.mediaId)
                scheduleReadyVersionBump()
            }
        }
    }

    private fun processAlbumArtJob(job: ThumbJob) {
        val dest = job.dest
        if (dest.isFile && dest.length() > 512L) {
            diskIndexByMediaId[job.mediaId] = dest
            _readyIds.tryEmit(job.mediaId)
            scheduleReadyVersionBump()
            return
        }
        val albumUri = ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            job.albumId,
        )
        var bitmap: Bitmap? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaAlbumUri = ContentUris.withAppendedId(
                MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                job.albumId,
            )
            bitmap = loadSystemThumbnailWithTimeout(mediaAlbumUri, THUMB_TIMEOUT_MS)
        }
        if (bitmap == null) {
            bitmap = runCatching {
                contentResolver.openInputStream(albumUri)?.use { input ->
                    BitmapFactory.decodeStream(input)
                }
            }.getOrNull()
        }
        if (bitmap != null) {
            val ok = writeAtomicJpeg(bitmap, dest, quality = 82)
            bitmap.recycle()
            if (ok) {
                diskIndexByMediaId[job.mediaId] = dest
                _readyIds.tryEmit(job.mediaId)
                scheduleReadyVersionBump()
            }
        }
    }

    private fun loadSystemThumbnailWithTimeout(uri: Uri, timeoutMs: Long): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val signal = CancellationSignal()
        val future = retrieverExecutor.submit<Bitmap?> {
            runCatching {
                contentResolver.loadThumbnail(uri, Size(THUMB_W, THUMB_H), signal)
            }.getOrNull()
        }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            runCatching { signal.cancel() }
            future.cancel(true)
            null
        } catch (_: Throwable) {
            runCatching { signal.cancel() }
            null
        }
    }

    private fun extractWithRetrieverTimeout(uri: Uri, frameUs: Long, timeoutMs: Long): Bitmap? {
        val future = retrieverExecutor.submit<Bitmap?> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        frameUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        THUMB_W,
                        THUMB_H,
                    )
                } else {
                    retriever.getFrameAtTime(frameUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
        return try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            null
        } catch (_: Throwable) {
            null
        }
    }

    /** Samples an 8×8 grid of pixels to detect pure-black fade-in frames in <0.1 ms. */
    private fun isMostlyBlack(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return true
        var brightSamples = 0
        var total = 0
        for (gx in 1..7) {
            for (gy in 1..7) {
                val px = bitmap.getPixel((w * gx) / 8, (h * gy) / 8)
                val lum = (Color.red(px) * 3 + Color.green(px) * 6 + Color.blue(px)) / 10
                if (lum > 18) brightSamples++
                total++
            }
        }
        return brightSamples <= (total / 12)
    }

    /** Cleans up orphaned thumbnails for media IDs that no longer exist in MediaStore. */
    fun pruneOrphans(activeMediaUris: Set<String>) {
        scope.launch {
            val activeIds = activeMediaUris.mapTo(HashSet(activeMediaUris.size)) { extractMediaId(it) }
            thumbDir.listFiles()?.forEach { file ->
                val idPart = file.name.substringBefore('_')
                if (idPart.isNotEmpty() && idPart !in activeIds) {
                    diskIndexByMediaId.remove(idPart)
                    runCatching { file.delete() }
                }
            }
        }
    }

    private fun writeAtomicJpeg(bitmap: Bitmap, dest: File, quality: Int): Boolean {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        return runCatching {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            if (tmp.length() > 512L) {
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
            } else {
                tmp.delete()
                false
            }
        }.getOrElse {
            runCatching { tmp.delete() }
            false
        }
    }

    private fun extractMediaId(contentUri: String): String {
        mediaIdCache[contentUri]?.let { return it }
        val qIdx = contentUri.indexOf('?')
        val end = if (qIdx >= 0) qIdx else contentUri.length
        val slash = contentUri.lastIndexOf('/', end - 1)
        val raw = contentUri.substring(slash + 1, end)
        var allSafe = raw.isNotEmpty()
        for (i in raw.indices) {
            val c = raw[i]
            val safe = (c in '0'..'9') || (c in 'a'..'z') || (c in 'A'..'Z') || c == '_' || c == '-'
            if (!safe) {
                allSafe = false
                break
            }
        }
        val id = if (allSafe) {
            raw
        } else {
            INVALID_ID_CHARS.replace(raw, "").ifBlank { Integer.toHexString(contentUri.hashCode()) }
        }
        if (mediaIdCache.size < 4096) mediaIdCache[contentUri] = id
        return id
    }

    private companion object {
        const val WORKER_COUNT = 4
        const val THUMB_TIMEOUT_MS = 2500L
        const val READY_BATCH_MS = 150L
        const val THUMB_W = 360
        const val THUMB_H = 202
        val INVALID_ID_CHARS = Regex("""[^a-zA-Z0-9_-]""")
    }
}
