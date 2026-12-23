package com.aether.player.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.os.Build
import android.provider.MediaStore
import com.aether.player.data.local.VideoEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaStoreScanner(private val contentResolver: ContentResolver) {

    suspend fun scanVideos(): List<VideoEntity> = withContext(Dispatchers.IO) {
        val results = ArrayList<VideoEntity>(128)
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.MIME_TYPE)
            add(MediaStore.Video.Media.DATE_ADDED)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            @Suppress("DEPRECATION")
            add(MediaStore.Video.Media.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
                add(MediaStore.Video.Media.IS_PENDING)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.Video.Media.IS_TRASHED)
            }
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.TITLE)
            val displayNameIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val durationIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val widthIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val heightIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val dateAddedIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val dateModifiedIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val bucketIdx = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            @Suppress("DEPRECATION")
            val dataIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATA)
            val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                -1
            }
            val pendingIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.IS_PENDING)
            } else {
                -1
            }
            val trashedIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                cursor.getColumnIndex(MediaStore.Video.Media.IS_TRASHED)
            } else {
                -1
            }

            while (cursor.moveToNext()) {
                if (pendingIdx >= 0 && cursor.getInt(pendingIdx) != 0) continue
                if (trashedIdx >= 0 && cursor.getInt(trashedIdx) != 0) continue

                val size = cursor.getLong(sizeIdx)
                if (size <= 0L) continue

                val id = cursor.getLong(idIdx)
                val uri = ContentUris.withAppendedId(collection, id).toString()
                val filePath = if (dataIdx >= 0) cursor.getString(dataIdx).orEmpty() else ""
                val displayName = cursor.getString(displayNameIdx)
                    ?: filePath.substringAfterLast('/', "Video $id")
                val rawTitle = cursor.getString(titleIdx).orEmpty()
                val title = if (rawTitle.isNotBlank()) {
                    rawTitle
                } else {
                    displayName.substringBeforeLast('.')
                }
                val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx).orEmpty() else ""
                val folderPath = when {
                    filePath.isNotBlank() -> File(filePath).parent ?: relPath.trimEnd('/')
                    relPath.isNotBlank() -> relPath.trimEnd('/')
                    else -> "Internal Storage"
                }
                val bucketName = if (bucketIdx >= 0) cursor.getString(bucketIdx).orEmpty() else ""
                val folderName = when {
                    bucketName.isNotBlank() -> bucketName
                    folderPath.isNotBlank() -> folderPath.substringAfterLast('/').ifBlank { "Root" }
                    else -> "Root"
                }

                // Stable mediaKey: prefer content URI for MediaStore items so re-scans
                // keep playback history attached seamlessly.
                results.add(
                    VideoEntity(
                        mediaKey = uri,
                        contentUri = uri,
                        filePath = filePath,
                        title = title,
                        displayName = displayName,
                        folderPath = folderPath,
                        folderName = folderName,
                        durationMs = cursor.getLong(durationIdx).coerceAtLeast(0L),
                        sizeBytes = size,
                        width = cursor.getInt(widthIdx).coerceAtLeast(0),
                        height = cursor.getInt(heightIdx).coerceAtLeast(0),
                        mimeType = cursor.getString(mimeIdx) ?: "video/*",
                        dateAddedSec = cursor.getLong(dateAddedIdx),
                        dateModifiedSec = cursor.getLong(dateModifiedIdx),
                    ),
                )
            }
        }
        results
    }
}
