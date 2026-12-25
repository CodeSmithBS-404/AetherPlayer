package com.aether.player.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class AudioTrackMetadata(
    val title: String,
    val artist: String,
    val album: String,
    val artwork: Bitmap? = null,
)

/**
 * Extracts embedded album artwork & ID3/Vorbis tags on [Dispatchers.IO] with full
 * Android Scoped Storage safety (`openFileDescriptor` -> file path -> URI fallback).
 * Also extracts scaled video frame posters for Control Center / Lock Screen cards.
 */
object AudioArtworkExtractor {

    private val FOLDER_ART_NAMES = listOf("cover.jpg", "cover.png", "folder.jpg", "folder.png", "album.jpg", "album.png")

    suspend fun extractAudioMetadata(
        context: Context,
        uriString: String,
        filePathHint: String? = null,
        fallbackTitle: String = "",
    ): AudioTrackMetadata = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var title = ""
        var artist = ""
        var album = ""
        var artBytes: ByteArray? = null

        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            val ready = configureDataSource(appCtx, retriever, uriString, filePathHint)
            if (ready) {
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
                artBytes = runCatching { retriever.embeddedPicture }.getOrNull()
            }
        } catch (_: Throwable) {
            // Fall through to folder art / cleaned filename fallback
        } finally {
            runCatching { retriever?.release() }
        }

        val artwork: Bitmap? = decodeDownsampled(artBytes, 512)
            ?: loadFolderArt(filePathHint)

        val resolvedTitle = title.ifBlank { fallbackTitle.substringBeforeLast('.').ifBlank { "Now Playing" } }
        AudioTrackMetadata(
            title = resolvedTitle,
            artist = artist,
            album = album,
            artwork = artwork,
        )
    }

    suspend fun extractVideoPoster(
        context: Context,
        uriString: String,
        filePathHint: String? = null,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            if (!configureDataSource(appCtx, retriever, uriString, filePathHint)) return@withContext null
            val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val targetUs = if (durMs > 10_000L) (durMs / 5L) * 1000L else 1_000_000L
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 512, 288)
            } else {
                retriever.getFrameAtTime(targetUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever?.release() }
        }
    }

    private fun configureDataSource(
        context: Context,
        retriever: MediaMetadataRetriever,
        uriString: String,
        filePathHint: String?,
    ): Boolean {
        if (uriString.startsWith("content://")) {
            val ok = runCatching {
                context.contentResolver.openFileDescriptor(uriString.toUri(), "r")?.use { pfd ->
                    retriever.setDataSource(pfd.fileDescriptor)
                    true
                } ?: false
            }.getOrDefault(false)
            if (ok) return true
        }
        if (!filePathHint.isNullOrBlank() && File(filePathHint).isFile) {
            val ok = runCatching { retriever.setDataSource(filePathHint); true }.getOrDefault(false)
            if (ok) return true
        }
        return runCatching {
            if (uriString.startsWith("content://") || uriString.startsWith("file://")) {
                retriever.setDataSource(context, uriString.toUri())
            } else {
                retriever.setDataSource(uriString)
            }
            true
        }.getOrDefault(false)
    }

    private fun decodeDownsampled(bytes: ByteArray?, maxDim: Int): Bitmap? {
        if (bytes == null || bytes.isEmpty()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            val largest = maxOf(bounds.outWidth, bounds.outHeight)
            while (largest / sample > maxDim) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        }.getOrNull()
    }

    private fun loadFolderArt(filePathHint: String?): Bitmap? {
        if (filePathHint.isNullOrBlank()) return null
        val parent = File(filePathHint).parentFile ?: return null
        if (!parent.isDirectory) return null
        for (name in FOLDER_ART_NAMES) {
            val candidate = File(parent, name)
            if (candidate.isFile && candidate.canRead()) {
                val bmp = runCatching {
                    val bytes = candidate.readBytes()
                    decodeDownsampled(bytes, 512)
                }.getOrNull()
                if (bmp != null) return bmp
            }
        }
        return null
    }
}
