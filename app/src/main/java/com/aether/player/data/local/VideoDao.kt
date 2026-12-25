package com.aether.player.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class VideoWithProgressRow(
    @ColumnInfo(name = "media_key") val mediaKey: String,
    @ColumnInfo(name = "content_uri") val contentUri: String,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "folder_path") val folderPath: String,
    @ColumnInfo(name = "folder_name") val folderName: String,
    @ColumnInfo(name = "duration_ms") val durationMs: Long,
    @ColumnInfo(name = "size_bytes") val sizeBytes: Long,
    @ColumnInfo(name = "width") val width: Int,
    @ColumnInfo(name = "height") val height: Int,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "date_added_sec") val dateAddedSec: Long,
    @ColumnInfo(name = "date_modified_sec") val dateModifiedSec: Long,
    @ColumnInfo(name = "is_audio_only") val isAudioOnly: Boolean,
    @ColumnInfo(name = "artist") val artist: String,
    @ColumnInfo(name = "album") val album: String,
    @ColumnInfo(name = "album_id") val albumId: Long,
    @ColumnInfo(name = "position_ms") val positionMs: Long?,
    @ColumnInfo(name = "last_played_ms") val lastPlayedMs: Long?,
)

@Dao
interface VideoDao {

    @Query(
        """
        SELECT v.*, p.position_ms, p.last_played_ms
        FROM videos v
        LEFT JOIN video_playback_state p ON v.media_key = p.media_key
        ORDER BY v.date_modified_sec DESC
        """,
    )
    fun observeAllMedia(): Flow<List<VideoWithProgressRow>>

    @Query(
        """
        SELECT v.*, p.position_ms, p.last_played_ms
        FROM videos v
        LEFT JOIN video_playback_state p ON v.media_key = p.media_key
        WHERE v.is_audio_only = 0
        ORDER BY v.date_modified_sec DESC
        """,
    )
    fun observeVideosOnly(): Flow<List<VideoWithProgressRow>>

    @Query(
        """
        SELECT v.*, p.position_ms, p.last_played_ms
        FROM videos v
        LEFT JOIN video_playback_state p ON v.media_key = p.media_key
        WHERE v.is_audio_only = 1
        ORDER BY v.date_modified_sec DESC
        """,
    )
    fun observeMusicOnly(): Flow<List<VideoWithProgressRow>>

    @Query(
        """
        SELECT v.*, p.position_ms, p.last_played_ms
        FROM videos v
        INNER JOIN videos_fts fts ON v.rowid = fts.rowid
        LEFT JOIN video_playback_state p ON v.media_key = p.media_key
        WHERE videos_fts MATCH :ftsQuery
        ORDER BY v.date_modified_sec DESC
        """,
    )
    fun searchVideosFts(ftsQuery: String): Flow<List<VideoWithProgressRow>>

    @Query(
        """
        SELECT v.*, p.position_ms, p.last_played_ms
        FROM videos v
        INNER JOIN video_playback_state p ON v.media_key = p.media_key
        WHERE p.position_ms > 1500
          AND (v.duration_ms = 0 OR CAST(p.position_ms AS REAL) / CAST(v.duration_ms AS REAL) < 0.96)
        ORDER BY p.last_played_ms DESC
        LIMIT 20
        """,
    )
    fun observeContinueWatching(): Flow<List<VideoWithProgressRow>>

    @Query("SELECT * FROM videos WHERE media_key = :mediaKey LIMIT 1")
    suspend fun getVideoByKey(mediaKey: String): VideoEntity?

    @Query("SELECT * FROM video_playback_state WHERE media_key = :mediaKey LIMIT 1")
    suspend fun getPlaybackState(mediaKey: String): VideoPlaybackStateEntity?

    @Upsert
    suspend fun upsertPlaybackState(state: VideoPlaybackStateEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideos(videos: List<VideoEntity>)

    @Query("DELETE FROM videos WHERE media_key NOT IN (:activeKeys)")
    suspend fun deleteVideosNotIn(activeKeys: List<String>)

    @Query("DELETE FROM videos")
    suspend fun deleteAllVideos()

    @Query("DELETE FROM video_playback_state")
    suspend fun clearAllWatchHistory()

    @Query("UPDATE video_playback_state SET position_ms = 0, last_played_ms = 0 WHERE media_key = :mediaKey")
    suspend fun removeFromWatchHistory(mediaKey: String)

    @Transaction
    suspend fun replaceCatalog(videos: List<VideoEntity>) {
        if (videos.isEmpty()) {
            deleteAllVideos()
        } else {
            upsertVideos(videos)
            deleteVideosNotIn(videos.map { it.mediaKey })
        }
    }
}
