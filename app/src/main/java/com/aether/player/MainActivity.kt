package com.aether.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.aether.player.ui.navigation.AetherNavHost
import com.aether.player.ui.navigation.ExternalPlaybackRequest
import com.aether.player.ui.theme.AetherTheme

class MainActivity : ComponentActivity() {

    private var externalRequest by mutableStateOf<ExternalPlaybackRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )

        handleViewIntent(intent)

        setContent {
            AetherTheme {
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
        handleViewIntent(intent)
    }

    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri: Uri = intent.data ?: return
        val title = resolveDisplayName(uri)
        externalRequest = ExternalPlaybackRequest(
            uri = uri.toString(),
            title = title,
        )
    }

    private fun resolveDisplayName(uri: Uri): String? {
        if (uri.scheme == "content") {
            runCatching {
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            return cursor.getString(0)
                        }
                    }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
