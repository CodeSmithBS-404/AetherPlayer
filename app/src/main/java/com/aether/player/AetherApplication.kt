package com.aether.player

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.video.VideoFrameDecoder
import com.aether.player.data.local.AetherDatabase
import com.aether.player.data.media.MediaStoreScanner
import com.aether.player.data.prefs.UserPreferences
import com.aether.player.data.repository.VideoRepository
import com.aether.player.data.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AetherApplication : Application(), SingletonImageLoader.Factory {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: AetherDatabase
        private set

    lateinit var videoRepository: VideoRepository
        private set

    lateinit var userPreferences: UserPreferences
        private set

    lateinit var vaultRepository: VaultRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = AetherDatabase.create(this)
        videoRepository = VideoRepository(
            videoDao = database.videoDao(),
            mediaStoreScanner = MediaStoreScanner(contentResolver),
        )
        userPreferences = UserPreferences(this)
        vaultRepository = VaultRepository(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.15)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("video_thumbs"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
