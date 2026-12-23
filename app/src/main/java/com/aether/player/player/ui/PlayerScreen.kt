package com.aether.player.player.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aether.player.player.PlayerViewModel
import com.aether.player.ui.theme.OledBlack

@Composable
fun PlayerScreen(
    mediaKey: String,
    uri: String,
    title: String?,
    onBack: () -> Unit,
    viewModel: PlayerViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context as? Activity

    LaunchedEffect(mediaKey, uri) {
        viewModel.loadMedia(mediaKey = mediaKey, uri = uri, titleOverride = title)
    }

    // Apply requested orientation cleanly without tearing down Activity
    LaunchedEffect(state.isLandscapeForced) {
        activity?.requestedOrientation = if (state.isLandscapeForced) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Immersive edge-to-edge bars + FLAG_KEEP_SCREEN_ON during active playback
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(state.isPaused) {
        val window = activity?.window ?: return@LaunchedEffect
        if (state.isPaused) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Pause and persist timestamp when host leaves foreground in Phase 1
    // (Phase 2 replaces this with true zero-video background play MediaSessionService)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                viewModel.onHostPause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { viewModel.toggleHud() },
                )
            },
    ) {
        // Zero-copy Android SurfaceView (NEVER TextureView)
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(
                        object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                val frame = holder.surfaceFrame
                                viewModel.onSurfaceAvailable(
                                    surface = holder.surface,
                                    width = frame.width(),
                                    height = frame.height(),
                                )
                            }

                            override fun surfaceChanged(
                                holder: SurfaceHolder,
                                format: Int,
                                width: Int,
                                height: Int,
                            ) {
                                viewModel.onSurfaceSizeChanged(width, height)
                            }

                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                viewModel.onSurfaceDestroyed()
                            }
                        },
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        PlayerHud(
            state = state,
            positionFlow = viewModel.positionSec,
            onBack = {
                viewModel.persistPlaybackState()
                onBack()
            },
            onTogglePlayPause = viewModel::togglePlayPause,
            onSeekTo = viewModel::seekTo,
            onSeekBy = viewModel::seekBy,
            onOpenSheet = viewModel::openSheet,
            onCloseSheet = viewModel::closeSheet,
            onSelectAudio = viewModel::selectAudioTrack,
            onSelectSub = viewModel::selectSubTrack,
            onCycleAspect = viewModel::cycleAspectMode,
            onToggleOrientation = viewModel::toggleOrientation,
        )

        state.errorMessage?.let { message ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xCC000000))
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.titleMedium.copy(color = Color(0xFFFF8A80)),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
