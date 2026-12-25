package com.aether.player.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault_items ORDER BY date_hidden_ms DESC")
    suspend fun getAll(): List<VaultItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: VaultItemEntity)

    @Query("DELETE FROM vault_items WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE media_key = :mediaKey ORDER BY timestamp_ms ASC")
    fun observeForMedia(mediaKey: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE media_key = :mediaKey ORDER BY timestamp_ms ASC")
    suspend fun getForMedia(mediaKey: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface FolderSortDao {
    @Query("SELECT * FROM folder_sort_overrides")
    fun observeAll(): Flow<List<FolderSortOverrideEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(override: FolderSortOverrideEntity)

    @Query("DELETE FROM folder_sort_overrides WHERE folder_key = :folderKey")
    suspend fun delete(folderKey: String)
}

@Dao
interface UpscaleCacheDao {
    @Query("SELECT * FROM video_upscale_cache WHERE media_key = :mediaKey LIMIT 1")
    suspend fun get(mediaKey: String): VideoUpscaleCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: VideoUpscaleCacheEntity)
}

@Database(
    entities = [
        VideoEntity::class,
        VideoFtsEntity::class,
        VideoPlaybackStateEntity::class,
        VaultItemEntity::class,
        BookmarkEntity::class,
        FolderSortOverrideEntity::class,
        VideoUpscaleCacheEntity::class,
    ],
    version = 7,
    exportSchema = true,
)
abstract class AetherDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao
    abstract fun vaultDao(): VaultDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun folderSortDao(): FolderSortDao
    abstract fun upscaleCacheDao(): UpscaleCacheDao

    companion object {
        private const val DB_NAME = "aether_player.db"

        fun create(context: Context): AetherDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AetherDatabase::class.java,
                DB_NAME,
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
