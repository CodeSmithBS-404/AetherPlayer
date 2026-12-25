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
    @ColumnInfo(name = "album", defaultValue = "")
    val album: String = "",
    @ColumnInfo(name = "album_id", defaultValue = "0")
    val albumId: Long = 0L,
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
    @ColumnInfo(name = "external_sub_path", defaultValue = "")
    val externalSubPath: String = "",
)

/**
 * Encrypted Private Vault catalog table. Human-readable title, original filename,
 * and mime type are AES-256-GCM encrypted via hardware-backed AndroidKeyStore.
 */
@Entity(tableName = "vault_items")
data class VaultItemEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "encrypted_meta")
    val encryptedMeta: String,
    @ColumnInfo(name = "vlt_path")
    val vltPath: String,
    @ColumnInfo(name = "thumb_path")
    val thumbPath: String,
    @ColumnInfo(name = "size_bytes")
    val sizeBytes: Long,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long,
    @ColumnInfo(name = "width")
    val width: Int,
    @ColumnInfo(name = "height")
    val height: Int,
    @ColumnInfo(name = "date_hidden_ms")
    val dateHiddenMs: Long,
)

/**
 * Per-video timestamp markers (Scene Bookmarks) stored in Room DB.
 */
@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,
    @ColumnInfo(name = "media_key")
    val mediaKey: String,
    @ColumnInfo(name = "timestamp_ms")
    val timestampMs: Long,
    @ColumnInfo(name = "label")
    val label: String,
    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long,
)

/**
 * Independent persistent local sort override per folder so sorting inside one folder
 * never mutates the Global Sort setting.
 */
@Entity(tableName = "folder_sort_overrides")
data class FolderSortOverrideEntity(
    @PrimaryKey
    @ColumnInfo(name = "folder_key")
    val folderKey: String,
    @ColumnInfo(name = "sort_field")
    val sortField: String,
    @ColumnInfo(name = "ascending")
    val ascending: Boolean,
)

/**
 * Cached AI upscale resolution profile per video so reopening a video restores
 * its exact proven preset on Frame 1 without recomputing.
 */
@Entity(tableName = "video_upscale_cache")
data class VideoUpscaleCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "media_key")
    val mediaKey: String,
    @ColumnInfo(name = "preset")
    val preset: String,
    @ColumnInfo(name = "sharpness")
    val sharpness: Float,
    @ColumnInfo(name = "last_verified_fps")
    val lastVerifiedFps: Double,
)
