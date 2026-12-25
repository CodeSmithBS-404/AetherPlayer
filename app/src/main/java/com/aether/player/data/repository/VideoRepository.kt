package com.aether.player.data.repository

import com.aether.player.core.model.AspectMode
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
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

    fun observeAllMedia(): Flow<List<VideoItem>> =
        videoDao.observeAllMedia()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    fun observeVideosOnly(): Flow<List<VideoItem>> =
        videoDao.observeVideosOnly()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    fun observeMusicOnly(): Flow<List<VideoItem>> =
        videoDao.observeMusicOnly()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    fun observeContinueWatching(): Flow<List<VideoItem>> =
        videoDao.observeContinueWatching()
            .map { rows -> rows.map(VideoWithProgressRow::toDomain) }
            .flowOn(Dispatchers.Default)

    suspend fun syncMediaStore(): Int = withContext(Dispatchers.IO) {
        val media = mediaStoreScanner.scanAllMedia()
        videoDao.replaceCatalog(media)
        media.size
    }

    suspend fun getVideoByKey(mediaKey: String): VideoItem? = withContext(Dispatchers.IO) {
        val entity = videoDao.getVideoByKey(mediaKey) ?: return@withContext null
        val state = videoDao.getPlaybackState(mediaKey)
        val posMs = state?.positionMs ?: 0L
        val durMs = entity.durationMs
        val remMs = (durMs - posMs).coerceAtLeast(0L)
        VideoItem(
            mediaKey = entity.mediaKey,
            contentUri = entity.contentUri,
            filePath = entity.filePath,
            title = entity.title,
            displayName = entity.displayName,
            folderPath = entity.folderPath,
            folderName = entity.folderName,
            durationMs = durMs,
            sizeBytes = entity.sizeBytes,
            width = entity.width,
            height = entity.height,
            mimeType = entity.mimeType,
            dateAddedSec = entity.dateAddedSec,
            dateModifiedSec = entity.dateModifiedSec,
            positionMs = posMs,
            lastPlayedMs = state?.lastPlayedMs ?: 0L,
            isAudioOnly = entity.isAudioOnly,
            artist = entity.artist,
            album = entity.album,
            albumId = entity.albumId,
            cleanTitle = if (entity.isAudioOnly) entity.title else com.aether.player.core.util.TitleCleaner.cleanTitle(entity.displayName.ifBlank { entity.title }),
            titleLower = entity.title.lowercase(),
            extension = entity.displayName.substringAfterLast('.', "").uppercase(),
            formattedDuration = Formatters.formatDurationMs(durMs),
            formattedSize = Formatters.formatFileSize(entity.sizeBytes),
            resolutionBadge = if (entity.isAudioOnly) "AUDIO" else Formatters.resolutionBadge(entity.width, entity.height).orEmpty(),
            remainingLabel = "${Formatters.formatDurationMs(remMs)} left",
            progressFraction = if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f,
            is4K = !entity.isAudioOnly && (entity.width >= 3800 || entity.height >= 2100),
        )
    }

    suspend fun getPlaybackState(mediaKey: String): VideoPlaybackStateEntity? =
        withContext(Dispatchers.IO) { videoDao.getPlaybackState(mediaKey) }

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
        externalSubPath: String? = null,
    ) = withContext(Dispatchers.IO) {
        val existing = videoDao.getPlaybackState(mediaKey)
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
                externalSubPath = externalSubPath ?: existing?.externalSubPath.orEmpty(),
            ),
        )
    }

    suspend fun saveExternalSubPath(mediaKey: String, path: String) = withContext(Dispatchers.IO) {
        val existing = videoDao.getPlaybackState(mediaKey) ?: VideoPlaybackStateEntity(mediaKey = mediaKey)
        videoDao.upsertPlaybackState(existing.copy(externalSubPath = path, lastPlayedMs = System.currentTimeMillis()))
    }

    suspend fun clearAllWatchHistory() = withContext(Dispatchers.IO) {
        videoDao.clearAllWatchHistory()
    }

    suspend fun removeFromWatchHistory(mediaKey: String) = withContext(Dispatchers.IO) {
        videoDao.removeFromWatchHistory(mediaKey)
    }
}

private fun VideoWithProgressRow.toDomain(): VideoItem {
    val pos = positionMs ?: 0L
    val remMs = (durationMs - pos).coerceAtLeast(0L)
    return VideoItem(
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
        positionMs = pos,
        lastPlayedMs = lastPlayedMs ?: 0L,
        isAudioOnly = isAudioOnly,
        artist = artist,
        album = album,
        albumId = albumId,
        cleanTitle = if (isAudioOnly) title else com.aether.player.core.util.TitleCleaner.cleanTitle(displayName.ifBlank { title }),
        titleLower = title.lowercase(),
        extension = displayName.substringAfterLast('.', "").uppercase(),
        formattedDuration = Formatters.formatDurationMs(durationMs),
        formattedSize = Formatters.formatFileSize(sizeBytes),
        resolutionBadge = if (isAudioOnly) "AUDIO" else Formatters.resolutionBadge(width, height).orEmpty(),
        remainingLabel = "${Formatters.formatDurationMs(remMs)} left",
        progressFraction = if (durationMs > 0L) (pos.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
        is4K = !isAudioOnly && (width >= 3800 || height >= 2100),
    )
}
