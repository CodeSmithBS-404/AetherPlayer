package com.aether.player

import android.app.Application
import android.graphics.Bitmap
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.aether.player.core.crash.CrashLogger
import com.aether.player.core.model.AppSettings
import com.aether.player.core.shader.ShaderAssets
import com.aether.player.core.util.FontAssets
import com.aether.player.data.local.AetherDatabase
import com.aether.player.data.media.MediaStoreScanner
import com.aether.player.data.media.PersistentThumbnailRepository
import com.aether.player.data.prefs.UserPreferences
import com.aether.player.data.repository.VideoRepository
import com.aether.player.data.vault.VaultRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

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

    lateinit var thumbnailRepository: PersistentThumbnailRepository
        private set

    @Volatile
    var latestSettings: AppSettings = AppSettings()
        private set

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)

        database = AetherDatabase.create(this)
        videoRepository = VideoRepository(
            videoDao = database.videoDao(),
            mediaStoreScanner = MediaStoreScanner(contentResolver),
        )
        userPreferences = UserPreferences(this)
        vaultRepository = VaultRepository(this, database.vaultDao())
        thumbnailRepository = PersistentThumbnailRepository(this)

        // Zero blocking main-thread work! Only extract shaders, fonts & hydrate latestSettings asynchronously.
        // Do NOT call MPVLib.create() during Application.onCreate() so Frame 1 opens in <100 ms.
        appScope.launch {
            ShaderAssets.ensureExtracted(this@AetherApplication)
            FontAssets.ensureExtracted(this@AetherApplication)
            latestSettings = runCatching { userPreferences.settings.first() }.getOrDefault(AppSettings())
        }
        appScope.launch {
            userPreferences.settings.collect { latestSettings = it }
        }
        // Lazily pre-warm the singleton Rocket Core engine in background after Frame 1
        com.aether.player.player.AetherEngineHost.prewarmAsync(this, appScope) { latestSettings }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // Thumbnails are decoded once into filesDir/thumb_cache/*.jpg by PersistentThumbnailRepository,
        // so Coil simply loads instant local JPEG files with zero VideoFrameDecoder overhead!
        return ImageLoader.Builder(context)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(filesDir.resolve("coil_img_cache"))
                    .maxSizeBytes(100L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
