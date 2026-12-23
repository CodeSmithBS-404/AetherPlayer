package com.aether.player.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aether.player.player.PlayerActivity
import com.aether.player.ui.library.LibraryScreen
import com.aether.player.ui.settings.SettingsScreen

data class ExternalPlaybackRequest(
    val uri: String,
    val title: String?,
)

private object Routes {
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
}

@Composable
fun AetherNavHost(
    externalRequest: ExternalPlaybackRequest?,
    onExternalRequestConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    val context = LocalContext.current

    LaunchedEffect(externalRequest) {
        val req = externalRequest ?: return@LaunchedEffect
        PlayerActivity.launchStream(
            context = context,
            uri = req.uri,
            title = req.title,
        )
        onExternalRequestConsumed()
    }

    NavHost(navController = navController, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                onOpenSettings = {
                    navController.navigate(Routes.SETTINGS)
                },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(onBack = { navController.popBackStack() })
        }
    }
}
