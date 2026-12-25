package com.aether.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.AppSettings
import com.aether.player.player.AetherEngineHost
import com.aether.player.player.AetherMediaPlaybackService
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerActivity
import com.aether.player.ui.navigation.AetherNavHost
import com.aether.player.ui.navigation.ExternalPlaybackRequest
import com.aether.player.ui.theme.AetherTheme

class MainActivity : FragmentActivity() {

    private var externalRequest by mutableStateOf<ExternalPlaybackRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        // Request POST_NOTIFICATIONS on Android 13+ (API 33+) so Control Center / Lock Screen card shows
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }

        handleIncomingIntent(intent)

        val prefs = (application as AetherApplication).userPreferences

        setContent {
            val settings by prefs.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            val isLight = com.aether.player.ui.theme.isEffectiveLightTheme(settings.themeMode)
            androidx.compose.runtime.LaunchedEffect(isLight) {
                enableEdgeToEdge(
                    statusBarStyle = if (isLight) {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isLight) {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    },
                )
            }
            AetherTheme(accent = settings.oledAccent, themeMode = settings.themeMode) {
                AetherNavHost(
                    externalRequest = externalRequest,
                    onExternalRequestConsumed = { externalRequest = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(AetherMediaPlaybackService.EXTRA_OPEN_ACTIVE_PLAYER, false)) {
            val snap = AetherEngineHost.mediaSnapshot.value
            if (snap.isActive && snap.uri.isNotBlank()) {
                val reopen = Intent(this, PlayerActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    putExtra(PlayerActivity.EXTRA_MEDIA_KEY, snap.mediaKey)
                    putExtra(PlayerActivity.EXTRA_URI, snap.uri)
                    putExtra(PlayerActivity.EXTRA_TITLE, snap.title)
                    putExtra(PlayerActivity.EXTRA_IS_VAULT, snap.isVault)
                    putExtra(PlayerActivity.EXTRA_IS_AUDIO_ONLY, snap.isAudioOnly)
                }
                startActivity(reopen)
            } else if (AudioQueueManager.state.value.currentTrack != null) {
                AudioQueueManager.expandFullPlayer()
            }
            return
        }
        if (intent.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        val title = resolveDisplayName(uri)
        externalRequest = ExternalPlaybackRequest(uri = uri.toString(), title = title)
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) return cursor.getString(0)
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
