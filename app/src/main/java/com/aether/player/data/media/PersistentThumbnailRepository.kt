package com.aether.player.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Permanent disk thumbnail & album-art repository stored inside `filesDir/`
 * (NEVER volatile `cacheDir`), so thumbnails load in <2 ms on every app open
 * without ever re-decoding `content://` URIs via Coil's `VideoFrameDecoder`.
 *
 * - Video thumbnails: `filesDir/thumb_cache/<mediaId>_<dateModified>.jpg` (360×202, JPEG q80)
 * - Album art:        `filesDir/album_art_cache/album_<albumId>.jpg`
 * - Bounded concurrency: max 2 parallel IO extractions, paused during rapid list flings.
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
        if (file.isFile && file.length() > 256L) return file
        enqueueVideoThumbnail(contentUri, file, durationMs, positionMs)
        return null
    }

    /** Returns existing cached album art [File] immediately, or `null` if queued. */
    fun getCachedAlbumArt(albumId: Long): File? {
        if (albumId <= 0L) return null
        val file = File(albumArtDir, "album_${albumId}.jpg")
        if (file.isFile && file.length() > 256L) return file
        enqueueAlbumArt(albumId, file)
        return null
    }

    /** Returns existing video thumbnail only (never triggers decode). Useful for folder previews. */
    fun peekVideoThumbnail(contentUri: String?, dateModifiedSec: Long = 0L): File? {
        if (contentUri.isNullOrBlank()) return null
        val id = extractMediaId(contentUri)
        if (dateModifiedSec > 0L) {
            val exact = File(thumbDir, "${id}_${dateModifiedSec}.jpg")
            if (exact.isFile && exact.length() > 256L) return exact
        }
        // Fallback match by mediaId prefix if modifiedSec wasn't provided
        val prefix = "${id}_"
        return thumbDir.listFiles()?.firstOrNull { it.name.startsWith(prefix) && it.length() > 256L }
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
                    if (dest.isFile && dest.length() > 256L) return@withPermit
                    val uri = Uri.parse(contentUri)
                    var bitmap: Bitmap? = null

                    // Fast path (Android 10+): system pre-cached thumbnail store
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        bitmap = runCatching {
                            contentResolver.loadThumbnail(uri, Size(360, 202), CancellationSignal())
                        }.getOrNull()
                    }

                    // Fallback: MediaMetadataRetriever scaled sync frame
                    if (bitmap == null) {
                        val frameUs = when {
                            positionMs > 3000L -> positionMs * 1000L
                            durationMs > 8000L -> (durationMs * 180L) // ~18% into video
                            else -> 2_000_000L
                        }
                        val retriever = MediaMetadataRetriever()
                        try {
                            retriever.setDataSource(appContext, uri)
                            bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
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
                            bitmap = null
                        } finally {
                            runCatching { retriever.release() }
                        }
                    }

                    if (bitmap != null) {
                        writeAtomicJpeg(bitmap, dest, quality = 80)
                        bitmap.recycle()
                        _readyVersion.value = _readyVersion.value + 1L
                    }
                }
            } finally {
                inFlight.remove(key)
            }
        }
    }

    private fun enqueueAlbumArt(albumId: Long, dest: File) {
        if (pausedForFling) return
        val key = dest.name
        if (!inFlight.add(key)) return

        scope.launch {
            try {
                semaphore.withPermit {
                    if (dest.isFile && dest.length() > 256L) return@withPermit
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
                                android.graphics.BitmapFactory.decodeStream(input)
                            }
                        }.getOrNull()
                    }
                    if (bitmap != null) {
                        writeAtomicJpeg(bitmap, dest, quality = 82)
                        bitmap.recycle()
                        _readyVersion.value = _readyVersion.value + 1L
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

    private fun writeAtomicJpeg(bitmap: Bitmap, dest: File, quality: Int) {
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        runCatching {
            FileOutputStream(tmp).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            }
            if (tmp.length() > 256L) {
                if (dest.exists()) dest.delete()
                tmp.renameTo(dest)
            } else {
                tmp.delete()
            }
        }.onFailure {
            runCatching { tmp.delete() }
        }
    }

    private fun extractMediaId(contentUri: String): String {
        val last = contentUri.substringAfterLast('/').substringBefore('?')
        return last.replace(Regex("""[^a-zA-Z0-9_-]"""), "").ifBlank {
            Integer.toHexString(contentUri.hashCode())
        }
    }
}
