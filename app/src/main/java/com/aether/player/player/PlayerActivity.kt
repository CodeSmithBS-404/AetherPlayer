package com.aether.player.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.AetherApplication
import com.aether.player.core.model.AppSettings
import com.aether.player.core.model.DefaultOrientation
import com.aether.player.core.model.VideoItem
import com.aether.player.player.ui.PlayerScreen
import com.aether.player.ui.theme.AetherTheme
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Dedicated zero-recreate `singleTask` Player Activity (`android:configChanges` prevents
 * tearing down `libmpv` on rotation). Sets solid `#000000` window background and orientation
 * before `setContent {}` with disabled cross-orientation window animations to eliminate
 * split portrait/landscape launch glitches.
 */
class PlayerActivity : ComponentActivity() {

    private val _volumeKeyEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val volumeKeyEvents = _volumeKeyEvents.asSharedFlow()

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as AetherApplication
        val settings = app.latestSettings
        val isVault = intent.getBooleanExtra(EXTRA_IS_VAULT, false)
        val isAudioOnly = intent.getBooleanExtra(EXTRA_IS_AUDIO_ONLY, false)
        val width = intent.getIntExtra(EXTRA_WIDTH, 0)
        val height = intent.getIntExtra(EXTRA_HEIGHT, 0)
        val rotation = intent.getIntExtra(EXTRA_ROTATION, 0)

        volumeControlStream = AudioManager.STREAM_MUSIC
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))

        if (isVault) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }

        requestedOrientation = if (isAudioOnly) {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        } else {
            resolvePreLaunchOrientation(settings.defaultOrientation, width, height, rotation)
        }

        super.onCreate(savedInstanceState)
        disableTransitionAnimation(open = true)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )

        val uri = resolveIncomingUri(intent)
        val mediaKey = intent.getStringExtra(EXTRA_MEDIA_KEY)?.takeIf { it.isNotBlank() } ?: uri
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
            ?: resolveDisplayName(intent.data)

        setContent {
            val liveSettings by app.userPreferences.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            AetherTheme(accent = liveSettings.oledAccent, themeMode = com.aether.player.core.model.AppThemeMode.OLED_BLACK) {
                PlayerScreen(
                    mediaKey = mediaKey,
                    uri = uri,
                    title = title,
                    isVault = isVault,
                    volumeKeyEvents = volumeKeyEvents,
                    onBack = { finish() },
                    onGoHome = { finish() },
                )
            }
        }
    }

    override fun finish() {
        super.finish()
        disableTransitionAnimation(open = false)
    }

    private fun disableTransitionAnimation(open: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (open) OVERRIDE_TRANSITION_OPEN else OVERRIDE_TRANSITION_CLOSE
            overrideActivityTransition(type, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                _volumeKeyEvents.tryEmit(1)
                true
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                _volumeKeyEvents.tryEmit(-1)
                true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    private fun resolvePreLaunchOrientation(
        pref: DefaultOrientation,
        width: Int,
        height: Int,
        rotation: Int,
    ): Int = when (pref) {
        DefaultOrientation.FORCE_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        DefaultOrientation.FORCE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        DefaultOrientation.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
        DefaultOrientation.AUTO_BY_RATIO -> {
            if (width > 0 && height > 0) {
                val rot = ((rotation % 360) + 360) % 360
                val effW = if (rot == 90 || rot == 270) height else width
                val effH = if (rot == 90 || rot == 270) width else height
                if (effW > effH) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    private fun resolveIncomingUri(intent: Intent): String =
        intent.getStringExtra(EXTRA_URI)?.takeIf { it.isNotBlank() }
            ?: intent.data?.toString().orEmpty()

    private fun resolveDisplayName(uri: Uri?): String? {
        uri ?: return null
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) return it.getString(0) }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }

    companion object {
        const val EXTRA_MEDIA_KEY = "extra_media_key"
        const val EXTRA_URI = "extra_uri"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_WIDTH = "extra_width"
        const val EXTRA_HEIGHT = "extra_height"
        const val EXTRA_ROTATION = "extra_rotation"
        const val EXTRA_IS_AUDIO_ONLY = "extra_is_audio_only"
        const val EXTRA_IS_VAULT = "extra_is_vault"

        fun launchVideo(context: Context, video: VideoItem) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_MEDIA_KEY, video.mediaKey)
                putExtra(EXTRA_URI, video.contentUri)
                putExtra(EXTRA_TITLE, video.cleanTitle.ifBlank { video.title })
                putExtra(EXTRA_WIDTH, video.width)
                putExtra(EXTRA_HEIGHT, video.height)
                putExtra(EXTRA_IS_AUDIO_ONLY, video.isAudioOnly)
                putExtra(EXTRA_IS_VAULT, false)
            }
            context.startActivity(intent)
        }

        fun launchStream(
            context: Context,
            uri: String,
            title: String?,
            width: Int = 0,
            height: Int = 0,
            isVault: Boolean = false,
            isAudioOnly: Boolean = false,
            mediaKey: String = uri,
        ) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_MEDIA_KEY, mediaKey)
                putExtra(EXTRA_URI, uri)
                putExtra(EXTRA_TITLE, title.orEmpty())
                putExtra(EXTRA_WIDTH, width)
                putExtra(EXTRA_HEIGHT, height)
                putExtra(EXTRA_IS_AUDIO_ONLY, isAudioOnly)
                putExtra(EXTRA_IS_VAULT, isVault)
            }
            context.startActivity(intent)
        }
    }
}
