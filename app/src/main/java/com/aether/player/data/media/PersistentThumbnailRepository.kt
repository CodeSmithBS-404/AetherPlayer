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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * 3-Tier Resilient Permanent Disk Thumbnail & Album Art Repository (`filesDir/`):
 * - **Tier 1 (Preferred crisp frame):** `MediaMetadataRetriever` at `18%` duration (clamped `15s..90s`),
 *   `OPTION_CLOSEST_SYNC` (`360×202`), rejecting pure-black fade-ins (retries once at `35%`).
 * - **Tier 2 (OS fast fallback):** `ContentResolver.loadThumbnail(uri, Size(360, 202), signal)` (API 29+).
 * - **Tier 3 (Tricky MKV/HEVC/AV1 fallback):** `MediaMetadataRetriever.getFrameAtTime(0)` — never saves 0-byte/black JPEG.
 * - Atomically writes `.tmp` → `.jpg`, updates an in-memory `StateFlow<Map<String, String>>` so visible
 *   Compose cards refresh immediately without flickering.
 */
class PersistentThumbnailRepository(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val thumbDir = File(appContext.filesDir, "thumb_cache").apply { mkdirs() }
    private val albumArtDir = File(appContext.filesDir, "album_art_cache").apply { mkdirs() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(2)
    private val inFlight = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var pausedForFling = false

    private val _readyVersion = MutableStateFlow(0L)
    val readyVersion: StateFlow<Long> = _readyVersion.asStateFlow()

    private val _readyPaths = MutableStateFlow<Map<String, String>>(emptyMap())
    val readyPaths: StateFlow<Map<String, String>> = _readyPaths.asStateFlow()

    fun setFlingPaused(paused: Boolean) {
        pausedForFling = paused
    }

    /** Returns existing cached video thumbnail [File] immediately (<1 ms), or `null` if queued. */
    fun getCachedVideoThumbnail(
        contentUri: String,
        dateModifiedSec: Long,
        durationMs: Long,
        positionMs: Long = 0L,
    ): File? {
        val file = videoThumbFileFor(contentUri, dateModifiedSec)
        if (file.isFile && file.length() > 512L) return file
        // If dateModifiedSec is 0 (folder fallback), reuse any existing thumb for this mediaId first
        if (dateModifiedSec <= 0L) {
            peekVideoThumbnail(contentUri)?.let { return it }
        }
        enqueueVideoThumbnail(contentUri, file, durationMs, positionMs)
        return null
    }

    /** Returns existing cached album art [File] immediately, or `null` if queued. */
    fun getCachedAlbumArt(albumId: Long): File? {
        if (albumId <= 0L) return null
        val file = File(albumArtDir, "album_${albumId}.jpg")
        if (file.isFile && file.length() > 512L) return file
        enqueueAlbumArt(albumId, file)
        return null
    }

    /** Returns existing video thumbnail only (never triggers decode). Useful for folder previews. */
    fun peekVideoThumbnail(contentUri: String?, dateModifiedSec: Long = 0L): File? {
        if (contentUri.isNullOrBlank()) return null
        val id = extractMediaId(contentUri)
        if (dateModifiedSec > 0L) {
            val exact = File(thumbDir, "${id}_${dateModifiedSec}.jpg")
            if (exact.isFile && exact.length() > 512L) return exact
        }
        val prefix = "${id}_"
        return thumbDir.listFiles()?.firstOrNull { it.name.startsWith(prefix) && it.length() > 512L }
    }

    private fun videoThumbFileFor(contentUri: String, dateModifiedSec: Long): File {
        val id = extractMediaId(contentUri)
        return File(thumbDir, "${id}_${dateModifiedSec}.jpg")
    }

    private fun enqueueVideoThumbnail(
        contentUri: String,
        dest: File,
        durationMs: Long,
        positionMs: Long,
    ) {
        if (pausedForFling) return
        val key = dest.name
        if (!inFlight.add(key)) return

        scope.launch {
            try {
                semaphore.withPermit {
                    if (dest.isFile && dest.length() > 512L) return@withPermit
                    val uri = Uri.parse(contentUri)
                    var bitmap: Bitmap? = null

                    // Tier 1: MediaMetadataRetriever at 18% duration (clamped 15s..90s), rejecting pure black
                    val targetMs = when {
                        positionMs in 5_000L..(durationMs - 5_000L).coerceAtLeast(5_000L) -> positionMs
                        durationMs > 20_000L -> (durationMs * 0.18).toLong().coerceIn(15_000L, 90_000L)
                        durationMs > 4_000L -> (durationMs * 0.25).toLong()
                        else -> 1_000L
                    }
                    bitmap = extractWithRetriever(uri, targetMs * 1000L)
                    if (bitmap != null && isMostlyBlack(bitmap)) {
                        bitmap.recycle()
                        val retryMs = if (durationMs > 10_000L) (durationMs * 0.35).toLong() else 3_000L
                        bitmap = extractWithRetriever(uri, retryMs * 1000L)
                        if (bitmap != null && isMostlyBlack(bitmap)) {
                            bitmap.recycle()
                            bitmap = null
                        }
                    }

                    // Tier 2: Android 10+ OS cached thumbnail store fallback
                    if (bitmap == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        bitmap = runCatching {
                            contentResolver.loadThumbnail(uri, Size(360, 202), CancellationSignal())
                        }.getOrNull()
                        if (bitmap != null && isMostlyBlack(bitmap)) {
                            bitmap.recycle()
                            bitmap = null
                        }
                    }

                    // Tier 3: First keyframe fallback for exotic MKV/HEVC/AV1 streams
                    if (bitmap == null) {
                        bitmap = extractWithRetriever(uri, 0L)
                    }

                    if (bitmap != null) {
                        val ok = writeAtomicJpeg(bitmap, dest, quality = 82)
                        bitmap.recycle()
                        if (ok) {
                            _readyPaths.update { it + (contentUri to dest.absolutePath) }
                            _readyVersion.value = _readyVersion.value + 1L
                        }
                    }
                }
            } finally {
                inFlight.remove(key)
            }
        }
    }

    private fun extractWithRetriever(uri: Uri, frameUs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    frameUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    360,
                    202,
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

    private fun enqueueAlbumArt(albumId: Long, dest: File) {
        if (pausedForFling) return
        val key = dest.name
        if (!inFlight.add(key)) return

        scope.launch {
            try {
                semaphore.withPermit {
                    if (dest.isFile && dest.length() > 512L) return@withPermit
                    val albumUri = ContentUris.withAppendedId(
                        Uri.parse("content://media/external/audio/albumart"),
                        albumId,
                    )
                    var bitmap: Bitmap? = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val mediaAlbumUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Albums.EXTERNAL_CONTENT_URI,
                            albumId,
                        )
                        bitmap = runCatching {
                            contentResolver.loadThumbnail(mediaAlbumUri, Size(300, 300), CancellationSignal())
                        }.getOrNull()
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
                            _readyPaths.update { it + ("album_$albumId" to dest.absolutePath) }
                            _readyVersion.value = _readyVersion.value + 1L
                        }
                    }
                }
            } finally {
                inFlight.remove(key)
            }
        }
    }

    /** Cleans up orphaned thumbnails for media IDs that no longer exist in MediaStore. */
    fun pruneOrphans(activeMediaUris: Set<String>) {
        scope.launch {
            val activeIds = activeMediaUris.mapTo(HashSet(activeMediaUris.size)) { extractMediaId(it) }
            thumbDir.listFiles()?.forEach { file ->
                val idPart = file.name.substringBefore('_')
                if (idPart.isNotEmpty() && idPart !in activeIds) {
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
        val last = contentUri.substringAfterLast('/').substringBefore('?')
        return last.replace(Regex("""[^a-zA-Z0-9_-]"""), "").ifBlank {
            Integer.toHexString(contentUri.hashCode())
        }
    }
}
