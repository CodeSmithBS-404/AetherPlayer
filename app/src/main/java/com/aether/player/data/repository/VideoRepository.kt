package com.aether.player.data.repository

import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.data.local.VideoDao
import com.aether.player.data.local.VideoPlaybackStateEntity
import com.aether.player.data.local.VideoWithProgressRow
import com.aether.player.data.media.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class VideoRepository(
    private val videoDao: VideoDao,
    private val mediaStoreScanner: MediaStoreScanner,
) {

    fun observeAllVideos(): Flow<List<VideoItem>> =
        videoDao.observeAllVideos()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    fun observeContinueWatching(): Flow<List<VideoItem>> =
        videoDao.observeContinueWatching()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    fun searchVideos(rawQuery: String): Flow<List<VideoItem>> {
        val ftsQuery = buildFtsPrefixQuery(rawQuery)
        if (ftsQuery.isEmpty()) return observeAllVideos()
        return videoDao.searchVideosFts(ftsQuery)
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)
    }

    suspend fun syncMediaStore(): Int = withContext(Dispatchers.IO) {
        val videos = mediaStoreScanner.scanVideos()
        videoDao.replaceCatalog(videos)
        videos.size
    }

    suspend fun getVideoByKey(mediaKey: String): VideoItem? = withContext(Dispatchers.IO) {
        val entity = videoDao.getVideoByKey(mediaKey) ?: return@withContext null
        val state = videoDao.getPlaybackState(mediaKey)
        VideoItem(
            mediaKey = entity.mediaKey,
            contentUri = entity.contentUri,
            filePath = entity.filePath,
            title = entity.title,
            displayName = entity.displayName,
            folderPath = entity.folderPath,
            folderName = entity.folderName,
            durationMs = entity.durationMs,
            sizeBytes = entity.sizeBytes,
            width = entity.width,
            height = entity.height,
            mimeType = entity.mimeType,
            dateAddedSec = entity.dateAddedSec,
            dateModifiedSec = entity.dateModifiedSec,
            positionMs = state?.positionMs ?: 0L,
            lastPlayedMs = state?.lastPlayedMs ?: 0L,
        )
    }

    suspend fun getPlaybackState(mediaKey: String): VideoPlaybackStateEntity? =
        withContext(Dispatchers.IO) {
            videoDao.getPlaybackState(mediaKey)
        }

    suspend fun savePlaybackState(
        mediaKey: String,
        positionMs: Long,
        durationMs: Long,
        audioTrackId: Int?,
        subTrackId: Int?,
        audioDelayMs: Long,
        subDelayMs: Long,
        aspectMode: AspectMode,
        speed: Double,
    ) = withContext(Dispatchers.IO) {
        val existing = videoDao.getPlaybackState(mediaKey)
        // Reset resume point to 0 if playback reached the very end (>98%)
        val sanitizedPosition = if (durationMs > 0L && positionMs > (durationMs * 0.98).toLong()) {
            0L
        } else {
            positionMs.coerceAtLeast(0L)
        }
        videoDao.upsertPlaybackState(
            VideoPlaybackStateEntity(
                mediaKey = mediaKey,
                positionMs = sanitizedPosition,
                durationMs = durationMs.coerceAtLeast(existing?.durationMs ?: 0L),
                lastPlayedMs = System.currentTimeMillis(),
                audioTrackId = audioTrackId,
                subTrackId = subTrackId,
                secondarySubTrackId = existing?.secondarySubTrackId,
                audioDelayMs = audioDelayMs,
                subDelayMs = subDelayMs,
                aspectMode = aspectMode.name,
                speed = speed,
            ),
        )
    }

    companion object {
        /**
         * Builds a safe SQLite FTS4 prefix query so arbitrary punctuation from the
         * user never triggers MATCH syntax errors.
         * Example: "dune 4k" -> "\"dune\"* \"4k\"*"
         */
        fun buildFtsPrefixQuery(rawQuery: String): String {
            val tokens = rawQuery.trim()
                .split(Regex("\\s+"))
                .map { it.replace(Regex("[^\\p{L}\\p{N}_]"), "") }
                .filter { it.isNotEmpty() }
            if (tokens.isEmpty()) return ""
            return tokens.joinToString(" ") { "$it*" }
        }

        fun groupIntoFolders(videos: List<VideoItem>): List<FolderGroup> {
            return videos
                .groupBy { it.folderPath }
                .map { (path, items) ->
                    val newest = items.maxByOrNull { it.dateModifiedSec }
                    FolderGroup(
                        folderPath = path,
                        folderName = items.first().folderName,
                        videoCount = items.size,
                        totalSizeBytes = items.sumOf { it.sizeBytes },
                        newestDateSec = newest?.dateModifiedSec ?: 0L,
                        previewUri = newest?.contentUri,
                    )
                }
                .sortedByDescending { it.newestDateSec }
        }
    }
}

private fun VideoWithProgressRow.toDomain(): VideoItem = VideoItem(
    mediaKey = mediaKey,
    contentUri = contentUri,
    filePath = filePath,
    title = title,
    displayName = displayName,
    folderPath = folderPath,
    folderName = folderName,
    durationMs = durationMs,
    sizeBytes = sizeBytes,
    width = width,
    height = height,
    mimeType = mimeType,
    dateAddedSec = dateAddedSec,
    dateModifiedSec = dateModifiedSec,
    positionMs = positionMs ?: 0L,
    lastPlayedMs = lastPlayedMs ?: 0L,
)
