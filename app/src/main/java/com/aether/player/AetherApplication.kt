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
import coil3.video.VideoFrameDecoder
import com.aether.player.core.crash.CrashLogger
import com.aether.player.core.model.AppSettings
import com.aether.player.core.shader.ShaderAssets
import com.aether.player.data.local.AetherDatabase
import com.aether.player.data.media.MediaStoreScanner
import com.aether.player.data.prefs.UserPreferences
import com.aether.player.data.repository.VideoRepository
import com.aether.player.data.vault.VaultRepository
import com.aether.player.player.AetherPlaybackEngine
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

    /**
     * In-memory snapshot updated by DataStore flow so `PlayerActivity.onCreate()`
     * can read `defaultOrientation` / `upscalePreset` in 0 ms before Frame 1.
     */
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

        // Pre-extract bundled GLSL shaders & pre-warm AetherPlaybackEngine off main thread
        // so Frame 1 launches instantaneously with zero cold-start delay!
        appScope.launch {
            ShaderAssets.ensureExtracted(this@AetherApplication)
            val initial = runCatching { userPreferences.settings.first() }.getOrDefault(AppSettings())
            latestSettings = initial
            val engine = AetherPlaybackEngine.getOrCreateEngine(this@AetherApplication)
            if (!engine.isReady) {
                engine.initialize(initial)
            }
        }
        appScope.launch {
            userPreferences.settings.collect { latestSettings = it }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("video_thumbs"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
