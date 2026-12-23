package com.aether.player.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        VideoEntity::class,
        VideoFtsEntity::class,
        VideoPlaybackStateEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AetherDatabase : RoomDatabase() {
    abstract fun videoDao(): VideoDao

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
