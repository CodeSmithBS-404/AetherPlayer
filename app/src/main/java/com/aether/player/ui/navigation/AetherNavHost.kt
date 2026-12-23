package com.aether.player.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aether.player.player.ui.PlayerScreen
import com.aether.player.ui.library.LibraryScreen
import com.aether.player.ui.settings.SettingsScreen

data class ExternalPlaybackRequest(
    val uri: String,
    val title: String?,
)

private object Routes {
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val PLAYER = "player?mediaKey={mediaKey}&uri={uri}&title={title}"

    fun player(mediaKey: String, uri: String, title: String?): String {
        val encKey = Uri.encode(mediaKey)
        val encUri = Uri.encode(uri)
        val encTitle = Uri.encode(title.orEmpty())
        return "player?mediaKey=$encKey&uri=$encUri&title=$encTitle"
    }
}

@Composable
fun AetherNavHost(
    externalRequest: ExternalPlaybackRequest?,
    onExternalRequestConsumed: () -> Unit,
) {
    val navController = rememberNavController()

    LaunchedEffect(externalRequest) {
        val req = externalRequest ?: return@LaunchedEffect
        navController.navigate(
            Routes.player(mediaKey = req.uri, uri = req.uri, title = req.title),
        ) { launchSingleTop = true }
        onExternalRequestConsumed()
    }

    NavHost(navController = navController, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onPlayVideo = { video ->
                    navController.navigate(
                        Routes.player(mediaKey = video.mediaKey, uri = video.contentUri, title = video.title),
                    )
                },
                onPlayStream = { uri, title ->
                    navController.navigate(
                        Routes.player(mediaKey = uri, uri = uri, title = title),
                    )
                },
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS)
                },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }

        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("mediaKey") { type = NavType.StringType; defaultValue = "" },
                navArgument("uri") { type = NavType.StringType; defaultValue = "" },
                navArgument("title") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { backStackEntry ->
            val mediaKey = Uri.decode(backStackEntry.arguments?.getString("mediaKey").orEmpty())
            val uri = Uri.decode(backStackEntry.arguments?.getString("uri").orEmpty())
            val title = Uri.decode(backStackEntry.arguments?.getString("title").orEmpty()).ifBlank { null }

            PlayerScreen(
                mediaKey = mediaKey,
                uri = uri,
                title = title,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
