package com.aether.player.player.ui

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerViewModel
import com.aether.player.ui.theme.OledBlack
import kotlin.math.abs

private const val ACTION_PIP_PLAY_PAUSE = "com.aether.player.PIP_PLAY_PAUSE"
private const val ACTION_PIP_REWIND = "com.aether.player.PIP_REWIND"
private const val ACTION_PIP_FORWARD = "com.aether.player.PIP_FORWARD"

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
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context as? Activity
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxSysVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    // Ultra-dim OLED brightness (-1.0..0.0 -> dark overlay, 0.0..1.0 -> system brightness)
    var brightnessLevel by remember { mutableFloatStateOf(0.5f) }
    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var doubleTapStackSide by remember { mutableIntStateOf(0) } // -1 left, +1 right
    var doubleTapStackSec by remember { mutableIntStateOf(0) }
    var lastDoubleTapAt by remember { mutableLongStateOf(0L) }
    var isInPipMode by remember { mutableStateOf(false) }

    val edgeRejectPx = with(density) { 24.dp.toPx() }

    // External subtitle file picker
    val subPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { pickedUri ->
        pickedUri?.let {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.addExternalSubtitle(it.toString())
        }
    }

    LaunchedEffect(mediaKey, uri) {
        viewModel.loadMedia(mediaKey = mediaKey, uri = uri, titleOverride = title)
    }

    LaunchedEffect(state.requestedOrientationDecision, state.isAudioOnly) {
        if (state.isAudioOnly) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            return@LaunchedEffect
        }
        activity?.requestedOrientation = when (state.requestedOrientationDecision) {
            com.aether.player.core.model.OrientationDecision.LANDSCAPE ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            com.aether.player.core.model.OrientationDecision.PORTRAIT ->
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            null -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Apply brightness to Window (values <= 0 trigger OLED night dimmer overlay below min system brightness)
    LaunchedEffect(brightnessLevel) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = brightnessLevel.coerceIn(0.01f, 1.0f)
        window.attributes = lp
    }

    // PiP RemoteAction BroadcastReceiver
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_PIP_PLAY_PAUSE -> viewModel.togglePlayPause()
                    ACTION_PIP_REWIND -> viewModel.seekBy(-10.0)
                    ACTION_PIP_FORWARD -> viewModel.seekBy(10.0)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_PIP_PLAY_PAUSE)
            addAction(ACTION_PIP_REWIND)
            addAction(ACTION_PIP_FORWARD)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    fun enterPip() {
        val act = activity ?: return
        val aspect = if (state.videoWidth > 0 && state.videoHeight > 0) {
            val ratio = (state.videoWidth.toFloat() / state.videoHeight.toFloat()).coerceIn(0.45f, 2.35f)
            Rational((ratio * 1000).toInt(), 1000)
        } else {
            Rational(16, 9)
        }
        val playPauseAction = RemoteAction(
            Icon.createWithResource(
                act,
                if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause,
            ),
            if (state.isPaused) "Play" else "Pause",
            if (state.isPaused) "Play" else "Pause",
            PendingIntent.getBroadcast(
                act, 1, Intent(ACTION_PIP_PLAY_PAUSE).setPackage(act.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        val rewindAction = RemoteAction(
            Icon.createWithResource(act, android.R.drawable.ic_media_rew),
            "Back 10s",
            "Back 10s",
            PendingIntent.getBroadcast(
                act, 2, Intent(ACTION_PIP_REWIND).setPackage(act.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        val forwardAction = RemoteAction(
            Icon.createWithResource(act, android.R.drawable.ic_media_ff),
            "Forward 10s",
            "Forward 10s",
            PendingIntent.getBroadcast(
                act, 3, Intent(ACTION_PIP_FORWARD).setPackage(act.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(aspect)
            .setActions(listOf(rewindAction, playPauseAction, forwardAction))
            .build()
        isInPipMode = act.enterPictureInPictureMode(params)
    }

    // Immersive bars + screen on + reset window brightness on dispose
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            window?.attributes = window.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    LaunchedEffect(state.isPaused) {
        val window = activity?.window ?: return@LaunchedEffect
        if (state.isPaused) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    val pip = activity?.isInPictureInPictureMode == true
                    isInPipMode = pip
                    viewModel.onHostPause(isInPip = pip)
                }
                Lifecycle.Event.ON_RESUME -> {
                    isInPipMode = activity?.isInPictureInPictureMode == true
                    viewModel.onHostResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Precision Gesture Modifiers (24dp edge-rejection + brightness + 200% volume + scrub + pinch zoom + hold-2x)
    val gestureModifier = if (state.settings.gesturesEnabled && state.screenLockMode == ScreenLockMode.NONE && !isInPipMode) {
        Modifier
            .pointerInput(state.settings.doubleTapSeekSec, state.settings.holdSpeed) {
                detectTapGestures(
                    onTap = { viewModel.toggleHud() },
                    onDoubleTap = { offset ->
                        val isLeft = offset.x < size.width / 2f
                        val side = if (isLeft) -1 else 1
                        val now = System.currentTimeMillis()
                        val step = state.settings.doubleTapSeekSec
                        if (side == doubleTapStackSide && now - lastDoubleTapAt < 1200L) {
                            doubleTapStackSec += step
                        } else {
                            doubleTapStackSide = side
                            doubleTapStackSec = step
                        }
                        lastDoubleTapAt = now
                        viewModel.seekBy(side * step.toDouble())
                        gestureHudText = if (isLeft) "« -${doubleTapStackSec}s" else "+${doubleTapStackSec}s »"
                    },
                    onLongPress = {
                        viewModel.startHoldSpeed()
                    },
                    onPress = {
                        tryAwaitRelease()
                        viewModel.endHoldSpeed()
                    },
                )
            }
            .pointerInput(state.settings.volumeBoostEnabled, state.durationSec) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    // 24dp edge rejection so Android's system back/recents gestures work effortlessly
                    if (down.position.x < edgeRejectPx || down.position.x > width - edgeRejectPx) {
                        return@awaitEachGesture
                    }

                    var mode = 0 // 0=none, 1=bright, 2=vol, 3=scrub, 4=pinch
                    val startX = down.position.x
                    val startY = down.position.y
                    val startBrightness = brightnessLevel
                    val startCombinedVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxSysVolume +
                        (state.boostVolumePercent - 100).coerceAtLeast(0) / 100f
                    val startPosSec = viewModel.engine.getPositionSeconds()
                    var pendingScrubSec: Double? = null
                    var zoomAccum = state.zoomScale
                    val slop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            mode = 4
                            val zoomChange = event.calculateZoom()
                            if (abs(zoomChange - 1f) > 0.005f) {
                                zoomAccum = (zoomAccum * zoomChange).coerceIn(0.5f, 4.0f)
                                viewModel.setZoomScale(zoomAccum)
                                gestureHudText = "Zoom ${(zoomAccum * 100).toInt()}%"
                            }
                            pressed.forEach { it.consume() }
                            continue
                        }

                        val change = pressed.first()
                        val dx = change.position.x - startX
                        val dy = startY - change.position.y // up = positive

                        if (mode == 0 && (abs(dx) > slop || abs(dy) > slop)) {
                            mode = when {
                                abs(dx) > abs(dy) * 1.2f -> 3
                                startX < width / 2f -> 1
                                else -> 2
                            }
                        }

                        when (mode) {
                            1 -> {
                                val delta = (dy / (height * 0.7f))
                                // Allow dragging down to -0.45f for ultra-dim OLED night overlay
                                val next = (startBrightness + delta).coerceIn(-0.45f, 1.0f)
                                brightnessLevel = next
                                val pct = (((next + 0.45f) / 1.45f) * 100).toInt()
                                gestureHudText = if (next < 0f) "Night Dim $pct%" else "Brightness ${(next * 100).toInt()}%"
                                change.consume()
                            }
                            2 -> {
                                val maxCombined = if (state.settings.volumeBoostEnabled) 2.0f else 1.0f
                                val delta = (dy / (height * 0.7f)) * maxCombined
                                val next = (startCombinedVol + delta).coerceIn(0f, maxCombined)
                                if (next <= 1.0f) {
                                    audioManager.setStreamVolume(
                                        AudioManager.STREAM_MUSIC,
                                        (next * maxSysVolume).toInt().coerceIn(0, maxSysVolume),
                                        0,
                                    )
                                    viewModel.setBoostVolumePercent(100)
                                    gestureHudText = "Volume ${(next * 100).toInt()}%"
                                } else {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxSysVolume, 0)
                                    val boostPct = (next * 100).toInt().coerceIn(100, 200)
                                    viewModel.setBoostVolumePercent(boostPct)
                                    gestureHudText = "Boost $boostPct%"
                                }
                                change.consume()
                            }
                            3 -> {
                                val deltaSec = (dx / width) * 120.0
                                val dur = state.durationSec.coerceAtLeast(1.0)
                                val target = (startPosSec + deltaSec).coerceIn(0.0, dur)
                                pendingScrubSec = target
                                val sign = if (deltaSec >= 0) "+" else "-"
                                gestureHudText = "${Formatters.formatDurationSeconds(target)} ($sign${Formatters.formatDurationSeconds(abs(deltaSec))})"
                                change.consume()
                            }
                        }
                    }

                    pendingScrubSec?.let { target -> viewModel.seekTo(target) }
                    if (mode != 0) gestureHudText = null
                }
            }
    } else {
        Modifier.pointerInput(Unit) {
            detectTapGestures(onTap = { viewModel.toggleHud() })
        }
    }

    // Auto-clear double-tap readout after 900ms
    LaunchedEffect(gestureHudText, lastDoubleTapAt) {
        if (gestureHudText != null && doubleTapStackSec > 0 && System.currentTimeMillis() - lastDoubleTapAt < 100L) {
            kotlinx.coroutines.delay(900L)
            if (System.currentTimeMillis() - lastDoubleTapAt >= 850L) {
                gestureHudText = null
                doubleTapStackSec = 0
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .then(gestureModifier),
    ) {
        // Zero-copy Android SurfaceView (NEVER TextureView)
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(
                        object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                val frame = holder.surfaceFrame
                                viewModel.onSurfaceAvailable(holder.surface, frame.width(), frame.height())
                            }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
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

        // Ultra-Dim OLED Night Overlay (below Android minimum hardware brightness)
        if (brightnessLevel < 0f) {
            val dimAlpha = ((-brightnessLevel) / 0.45f * 0.78f).coerceIn(0f, 0.78f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dimAlpha)),
            )
        }

        // Sleek OLED Now-Playing card when playing Music / Audio-only tracks
        if (state.isAudioOnly && !isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OledBlack),
                contentAlignment = Alignment.Center,
            ) {
                GlassPill {
                    Text(
                        text = "♪  ${state.title}",
                        style = MaterialTheme.typography.titleMedium.copy(color = Color.White),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
                    )
                }
            }
        }

        // Hide HUD chrome while in Picture-in-Picture mode
        if (!isInPipMode) {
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
                onEnterBackgroundPlay = {
                    viewModel.enterManualBackgroundPlay()
                    activity?.moveTaskToBack(true)
                },
                onEnterPip = { enterPip() },
                onOpenSheet = viewModel::openSheet,
                onCloseSheet = viewModel::closeSheet,
                onSelectAudio = viewModel::selectAudioTrack,
                onAudioDelayChange = { viewModel.setAudioDelayMs(it) },
                onSaveBtProfile = viewModel::saveCurrentBluetoothProfile,
                onUpdateAudioEq = viewModel::updateAudioEq,
                onBoostVolumeChange = viewModel::setBoostVolumePercent,
                onSelectSub = viewModel::selectSubTrack,
                onSelectSecondarySub = viewModel::selectSecondarySubTrack,
                onSubDelayChange = viewModel::setSubDelayMs,
                onPickExternalSub = { subPicker.launch(arrayOf("*/*")) },
                onToggleQualityMode = viewModel::toggleVideoQualityMode,
                onToggleDeband = viewModel::toggleDeband,
                onUpdateVideoEq = viewModel::updateVideoEq,
                onSetSpeed = viewModel::setSpeed,
                onFrameBack = viewModel::frameStepBackward,
                onFrameForward = viewModel::frameStepForward,
                onScreenshot = viewModel::captureScreenshot,
                onToggleAbLoop = viewModel::toggleAbLoopPoint,
                onSetSleepMinutes = viewModel::setSleepTimerMinutes,
                onToggleSleepEnd = viewModel::toggleSleepAtEndOfVideo,
                onSetLockMode = viewModel::setScreenLockMode,
                onResetZoom = { viewModel.setZoomScale(1.0f) },
                onSkipIntro = viewModel::skipActiveChapterPrompt,
                onCycleAspect = viewModel::cycleAspectMode,
                onToggleOrientation = viewModel::toggleOrientation,
            )
        }

        // Center Precision Gesture Readout (Brightness / Boost / Scrub delta / Zoom)
        gestureHudText?.let { readout ->
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GlassPill {
                    Text(
                        text = readout,
                        style = MaterialTheme.typography.titleLarge.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                        ),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                    )
                }
            }
        }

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
