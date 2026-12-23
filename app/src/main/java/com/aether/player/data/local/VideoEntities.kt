package com.aether.player.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

@Entity(tableName = "videos")
data class VideoEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_key")
    val mediaKey: String,
    @ColumnInfo(name = "content_uri")
    val contentUri: String,
    @ColumnInfo(name = "file_path")
    val filePath: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "folder_path")
    val folderPath: String,
    @ColumnInfo(name = "folder_name")
    val folderName: String,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "width")
    val width: Int,
    @ColumnInfo(name = "height")
    val height: Int,
    @ColumnInfo(name = "mime_type")
    val mimeType: String,
    @ColumnInfo(name = "date_added_sec")
    val dateAddedSec: Long,
    @ColumnInfo(name = "date_modified_sec")
    val dateModifiedSec: Long,
    @ColumnInfo(name = "is_audio_only", defaultValue = "0")
    val isAudioOnly: Boolean = false,
    @ColumnInfo(name = "artist", defaultValue = "")
    val artist: String = "",
)

@Fts4(contentEntity = VideoEntity::class)
@Entity(tableName = "videos_fts")
data class VideoFtsEntity(
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "display_name")
    val displayName: String,
    @ColumnInfo(name = "folder_name")
    val folderName: String,
)

@Entity(tableName = "video_playback_state")
data class VideoPlaybackStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_key")
    val mediaKey: String,
    @ColumnInfo(name = "position_ms")
    val positionMs: Long = 0L,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,
    @ColumnInfo(name = "last_played_ms")
    val lastPlayedMs: Long = 0L,
    @ColumnInfo(name = "audio_track_id")
    val audioTrackId: Int? = null,
    @ColumnInfo(name = "sub_track_id")
    val subTrackId: Int? = null,
    @ColumnInfo(name = "secondary_sub_track_id")
    val secondarySubTrackId: Int? = null,
    @ColumnInfo(name = "audio_delay_ms")
    val audioDelayMs: Long = 0L,
    @ColumnInfo(name = "sub_delay_ms")
    val subDelayMs: Long = 0L,
    @ColumnInfo(name = "aspect_mode")
    val aspectMode: String = "FIT",
    @ColumnInfo(name = "speed")
    val speed: Double = 1.0,
)
