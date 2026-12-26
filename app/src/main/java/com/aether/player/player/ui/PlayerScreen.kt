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
import android.util.Rational
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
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
import com.aether.player.core.model.OrientationDecision
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.util.Formatters
import com.aether.player.player.AetherPlaybackEngine
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerViewModel
import com.aether.player.ui.theme.OledBlack
import androidx.compose.ui.platform.LocalConfiguration
import androidx.activity.compose.BackHandler
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

private const val ACTION_PIP_PLAY_PAUSE = "com.aether.player.PIP_PLAY_PAUSE"
private const val ACTION_PIP_REWIND = "com.aether.player.PIP_REWIND"
private const val ACTION_PIP_FORWARD = "com.aether.player.PIP_FORWARD"

@Composable
fun PlayerScreen(
    mediaKey: String,
    uri: String,
    title: String?,
    isVault: Boolean = false,
    volumeKeyEvents: SharedFlow<Int>? = null,
    onBack: () -> Unit,
    onGoHome: () -> Unit = onBack,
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

    // Default strictly to device Adaptive Brightness (BRIGHTNESS_OVERRIDE_NONE = -1f)
    var brightnessLevel by remember { mutableFloatStateOf(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) }
    var extraDimFraction by remember { mutableFloatStateOf(0f) }
    var manualBrightnessActive by remember { mutableStateOf(false) }
    var showBrightnessBar by remember { mutableStateOf(false) }
    var lastBrightnessEventAt by remember { mutableLongStateOf(0L) }

    var volumeDisplayPercent by remember {
        val sys = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        mutableIntStateOf((sys * 100) / maxSysVolume)
    }
    var showVolumeBar by remember { mutableStateOf(false) }
    var lastVolumeEventAt by remember { mutableLongStateOf(0L) }

    var scrubHudText by remember { mutableStateOf<String?>(null) }
    var doubleTapSide by remember { mutableIntStateOf(0) }
    var doubleTapStackSec by remember { mutableIntStateOf(0) }
    var lastDoubleTapAt by remember { mutableLongStateOf(0L) }
    var isInPipMode by remember { mutableStateOf(false) }
    var hasEntered by remember { mutableStateOf(false) }
    var isExiting by remember { mutableStateOf(false) }
    val transitionScope = rememberCoroutineScope()

    val showScreen = hasEntered && !isExiting
    val screenAlpha by animateFloatAsState(
        targetValue = if (showScreen) 1f else 0f,
        animationSpec = tween(durationMillis = if (isExiting) 200 else 220, easing = FastOutSlowInEasing),
        label = "player_screen_alpha",
    )
    val screenScale by animateFloatAsState(
        targetValue = if (showScreen) 1f else 0.96f,
        animationSpec = tween(durationMillis = if (isExiting) 200 else 220, easing = FastOutSlowInEasing),
        label = "player_screen_scale",
    )

    val edgeRejectPx = with(density) { 28.dp.toPx() }

    val subPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { pickedUri ->
        pickedUri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            viewModel.addExternalSubtitle(it.toString())
        }
    }

    val configuration = LocalConfiguration.current

    fun exitWithTransition(onDone: () -> Unit) {
        if (isExiting) return
        isExiting = true
        viewModel.onExplicitExit()
        transitionScope.launch {
            delay(200L)
            onDone()
        }
    }

    LaunchedEffect(Unit) { hasEntered = true }

    BackHandler {
        exitWithTransition(onBack)
    }

    LaunchedEffect(mediaKey, uri) {
        if (!AetherPlaybackEngine.isSameMediaLoaded(uri, mediaKey) || state.mediaKey != mediaKey) {
            viewModel.loadMedia(mediaKey = mediaKey, uri = uri, titleOverride = title, isVault = isVault)
        }
    }

    // Dynamically lift subtitles above the thick seekbar whenever HUD visibility or orientation changes
    LaunchedEffect(state.isHudVisible, state.screenLockMode, configuration.orientation) {
        viewModel.applySubMarginForHud(state.isHudVisible && state.screenLockMode == ScreenLockMode.NONE)
    }

    // Physical Volume Up / Down hardware keys update system volume / boost and show right-side vertical capsule
    LaunchedEffect(volumeKeyEvents, state.settings.volumeBoostEnabled) {
        (volumeKeyEvents ?: emptyFlow()).collect { dir ->
            val maxCombined = if (state.settings.volumeBoostEnabled) 200 else 100
            val curSys = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            val curBoost = state.boostVolumePercent
            val curTotal = if (curSys >= maxSysVolume && curBoost > 100) curBoost else ((curSys * 100) / maxSysVolume)
            val step = if (curTotal >= 100 && dir > 0) 10 else if (curTotal > 100 && dir < 0) 10 else (100 / maxSysVolume).coerceAtLeast(6)
            val next = (curTotal + dir * step).coerceIn(0, maxCombined)

            if (next <= 100) {
                val targetSys = ((next * maxSysVolume) / 100f).toInt().coerceIn(0, maxSysVolume)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetSys, 0)
                viewModel.setBoostVolumePercent(100)
                volumeDisplayPercent = (targetSys * 100) / maxSysVolume
            } else {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxSysVolume, 0)
                viewModel.setBoostVolumePercent(next)
                volumeDisplayPercent = next
            }
            showVolumeBar = true
            lastVolumeEventAt = System.currentTimeMillis()
        }
    }

    LaunchedEffect(lastVolumeEventAt) {
        if (lastVolumeEventAt > 0L) {
            delay(900L)
            if (System.currentTimeMillis() - lastVolumeEventAt >= 850L) showVolumeBar = false
        }
    }

    LaunchedEffect(lastBrightnessEventAt) {
        if (lastBrightnessEventAt > 0L) {
            delay(900L)
            if (System.currentTimeMillis() - lastBrightnessEventAt >= 850L) showBrightnessBar = false
        }
    }

    LaunchedEffect(state.requestedOrientationDecision) {
        val decision = state.requestedOrientationDecision ?: return@LaunchedEffect
        val target = if (state.isAudioOnly) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        } else {
            when (decision) {
                OrientationDecision.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                OrientationDecision.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            }
        }
        if (activity?.requestedOrientation != target) {
            activity?.requestedOrientation = target
        }
    }

    // Audio Player ALWAYS uses device Adaptive Brightness; Video only overrides after explicit left-side swipe
    LaunchedEffect(brightnessLevel, manualBrightnessActive, state.isAudioOnly) {
        val window = activity?.window ?: return@LaunchedEffect
        val lp = window.attributes
        lp.screenBrightness = if (state.isAudioOnly || !manualBrightnessActive) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            brightnessLevel.coerceIn(0.01f, 1.0f)
        }
        window.attributes = lp
    }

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
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    fun enterPip() {
        val act = activity ?: return
        val aspect = if (state.videoWidth > 0 && state.videoHeight > 0) {
            val ratio = (state.videoWidth.toFloat() / state.videoHeight.toFloat()).coerceIn(0.45f, 2.35f)
            Rational((ratio * 1000).toInt(), 1000)
        } else Rational(16, 9)

        val playPauseAction = RemoteAction(
            Icon.createWithResource(act, if (state.isPaused) android.R.drawable.ic_media_play else android.R.drawable.ic_media_pause),
            if (state.isPaused) "Play" else "Pause", if (state.isPaused) "Play" else "Pause",
            PendingIntent.getBroadcast(act, 1, Intent(ACTION_PIP_PLAY_PAUSE).setPackage(act.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
        val rewindAction = RemoteAction(
            Icon.createWithResource(act, android.R.drawable.ic_media_rew), "Back 10s", "Back 10s",
            PendingIntent.getBroadcast(act, 2, Intent(ACTION_PIP_REWIND).setPackage(act.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
        val forwardAction = RemoteAction(
            Icon.createWithResource(act, android.R.drawable.ic_media_ff), "Forward 10s", "Forward 10s",
            PendingIntent.getBroadcast(act, 3, Intent(ACTION_PIP_FORWARD).setPackage(act.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
        )
        val params = PictureInPictureParams.Builder().setAspectRatio(aspect).setActions(listOf(rewindAction, playPauseAction, forwardAction)).build()
        isInPipMode = act.enterPictureInPictureMode(params)
    }

    DisposableEffect(activity, view, isVault) {
        val window = activity?.window
        if (isVault) window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (isVault) window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            window?.attributes = window.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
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
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    val pip = activity?.isInPictureInPictureMode == true
                    val changingConfig = activity?.isChangingConfigurations == true
                    isInPipMode = pip
                    viewModel.onHostPause(isInPip = pip, isChangingConfig = changingConfig)
                }
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    isInPipMode = activity?.isInPictureInPictureMode == true
                    viewModel.onHostResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                        if (side == doubleTapSide && now - lastDoubleTapAt < 1100L) doubleTapStackSec += step
                        else { doubleTapSide = side; doubleTapStackSec = step }
                        lastDoubleTapAt = now
                        viewModel.seekBy(side * step.toDouble())
                    },
                    onLongPress = { viewModel.startHoldSpeed() },
                    onPress = { tryAwaitRelease(); viewModel.endHoldSpeed() },
                )
            }
            .pointerInput(state.settings.volumeBoostEnabled, state.durationSec) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    if (down.position.x < edgeRejectPx || down.position.x > width - edgeRejectPx) return@awaitEachGesture

                    var mode = 0
                    val startX = down.position.x
                    val startY = down.position.y
                    val startBrightness = if (manualBrightnessActive) {
                        brightnessLevel - extraDimFraction
                    } else {
                        runCatching {
                            android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
                        }.getOrDefault(0.5f).coerceIn(0.05f, 1.0f)
                    }
                    val startSysNorm = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxSysVolume
                    val startCombinedVol = startSysNorm + (state.boostVolumePercent - 100).coerceAtLeast(0) / 100f
                    val startPosSec = viewModel.positionSec.value
                    var pendingScrubSec: Double? = null
                    var zoomAccum = state.zoomScale
                    var pinchToFillAnnounced = false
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
                                if (!pinchToFillAnnounced) {
                                    pinchToFillAnnounced = true
                                    viewModel.showToast(if (zoomAccum > 1.05f) "Zoomed to fill" else "Original")
                                }
                                scrubHudText = "Zoom ${(zoomAccum * 100).toInt()}%"
                            }
                            pressed.forEach { it.consume() }
                            continue
                        }

                        val change = pressed.first()
                        val dx = change.position.x - startX
                        val dy = startY - change.position.y
                        if (mode == 0 && (abs(dx) > slop || abs(dy) > slop)) {
                            mode = when { abs(dx) > abs(dy) * 1.2f -> 3; startX < width / 2f -> 1; else -> 2 }
                        }
                        when (mode) {
                            1 -> {
                                manualBrightnessActive = true
                                val raw = (startBrightness + dy / (height * 0.7f)).coerceIn(-0.45f, 1.0f)
                                if (raw >= 0.01f) {
                                    brightnessLevel = raw
                                    extraDimFraction = 0f
                                } else {
                                    brightnessLevel = 0.01f
                                    extraDimFraction = (-raw).coerceIn(0f, 0.45f)
                                }
                                showBrightnessBar = true
                                lastBrightnessEventAt = System.currentTimeMillis()
                                change.consume()
                            }
                            2 -> {
                                val maxCombined = if (state.settings.volumeBoostEnabled) 2.0f else 1.0f
                                val next = (startCombinedVol + (dy / (height * 0.7f)) * maxCombined).coerceIn(0f, maxCombined)
                                if (next <= 1.0f) {
                                    val targetSys = (next * maxSysVolume).toInt().coerceIn(0, maxSysVolume)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetSys, 0)
                                    viewModel.setBoostVolumePercent(100)
                                    volumeDisplayPercent = (next * 100).toInt().coerceIn(0, 100)
                                } else {
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, maxSysVolume, 0)
                                    val boostPct = (next * 100).toInt().coerceIn(100, 200)
                                    viewModel.setBoostVolumePercent(boostPct)
                                    volumeDisplayPercent = boostPct
                                }
                                showVolumeBar = true
                                lastVolumeEventAt = System.currentTimeMillis()
                                change.consume()
                            }
                            3 -> {
                                val deltaSec = (dx / width) * 120.0
                                val dur = state.durationSec.coerceAtLeast(1.0)
                                val target = (startPosSec + deltaSec).coerceIn(0.0, dur)
                                pendingScrubSec = target
                                viewModel.seekFastKeyframe(target)
                                val sign = if (deltaSec >= 0) "+" else "-"
                                scrubHudText = "${Formatters.formatDurationSeconds(target)} ($sign${Formatters.formatDurationSeconds(abs(deltaSec))})"
                                change.consume()
                            }
                        }
                    }
                    pendingScrubSec?.let { viewModel.seekTo(it) }
                    if (mode == 3 || mode == 4) scrubHudText = null
                }
            }
    } else {
        Modifier.pointerInput(Unit) { detectTapGestures(onTap = { viewModel.toggleHud() }) }
    }

    LaunchedEffect(lastDoubleTapAt) {
        if (lastDoubleTapAt > 0L) {
            delay(850L)
            if (System.currentTimeMillis() - lastDoubleTapAt >= 800L) {
                doubleTapSide = 0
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
        // Optional subtle Ambient Mode glow behind letterboxed videos (off by default to keep True OLED black)
        if (state.settings.ambientModeEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), OledBlack),
                        ),
                    ),
            )
        }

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

        // Solid #000000 curtain held for 180 ms until orientation settles and SurfaceView renders its first frame
        // to eliminate black flashes, rotation twists, or floating subtitles on launch and background resume
        AnimatedVisibility(
            visible = !showScreen || (!state.isAudioOnly && !state.firstFrameRendered),
            enter = fadeIn(tween(140, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        ) {
            Box(modifier = Modifier.fillMaxSize().background(OledBlack))
        }

        if (!state.isAudioOnly && extraDimFraction > 0f) {
            val dimAlpha = (extraDimFraction / 0.45f * 0.78f).coerceIn(0f, 0.78f)
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = dimAlpha)))
        }

        // Smooth fade/scale layer for HUD and playback overlays without recreating SurfaceView
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = screenAlpha
                    scaleX = screenScale
                    scaleY = screenScale
                },
        ) {

        // Animated Double-Tap Seek Ripples (Left / Right curved zones)
        AnimatedVisibility(
            visible = doubleTapSide == -1,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
            modifier = Modifier.align(Alignment.CenterStart).fillMaxWidth(0.38f).fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topEnd = 180.dp, bottomEnd = 180.dp)).background(Color(0x55000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.FastRewind, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    Text("« ${doubleTapStackSec}s", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
        AnimatedVisibility(
            visible = doubleTapSide == 1,
            enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.38f).fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(topStart = 180.dp, bottomStart = 180.dp)).background(Color(0x55000000)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    Text("${doubleTapStackSec}s »", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }

        if (!isInPipMode && state.isAudioOnly) {
            val artist by viewModel.audioArtist.collectAsStateWithLifecycle()
            val album by viewModel.audioAlbum.collectAsStateWithLifecycle()
            AudioPlayerView(
                state = state,
                positionFlow = viewModel.positionSec,
                artworkFlow = viewModel.audioArtwork,
                artistText = artist,
                albumText = album,
                onMinimize = { exitWithTransition(onBack) },
                onOpenQueue = { viewModel.openSheet(PlayerSheet.QUEUE) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onSeekBy = viewModel::seekBy,
                onPrev = { viewModel.playAdjacentVideo(-1) },
                onNext = { viewModel.playAdjacentVideo(1) },
                onOpenSheet = viewModel::openSheet,
            )
            when (state.activeSheet) {
                PlayerSheet.AUDIO -> AudioSuiteSheet(
                    state = state,
                    onSelectAudio = viewModel::selectAudioTrack,
                    onSelectDspPreset = viewModel::setAudioDspPreset,
                    onAudioDelayChange = { viewModel.setAudioDelayMs(it) },
                    onSaveBtProfile = viewModel::saveCurrentBluetoothProfile,
                    onUpdateAudioEq = viewModel::updateAudioEq,
                    onSaveCustomEq = viewModel::saveCustomEqPreset,
                    onBoostVolumeChange = viewModel::setBoostVolumePercent,
                    onDismiss = viewModel::closeSheet,
                )
                PlayerSheet.SPEED -> SpeedSheet(state.speed, viewModel::setSpeed, viewModel::closeSheet)
                PlayerSheet.QUEUE -> VideoQueueSheet(state.mediaKey, { v -> viewModel.playVideoFromQueue(v) }, viewModel::closeSheet)
                PlayerSheet.SLEEP_TIMER -> SleepTimerSheet(state, viewModel::setSleepTimerMinutes, viewModel::toggleSleepAtEndOfVideo, viewModel::closeSheet)
                else -> Unit
            }
        } else if (!isInPipMode) {
            PlayerHud(
                state = state,
                positionFlow = viewModel.positionSec,
                onBack = { exitWithTransition(onBack) },
                onGoHome = { exitWithTransition(onGoHome) },
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onSeekFast = viewModel::seekFastKeyframe,
                onSeekBy = viewModel::seekBy,
                onPrevChapter = viewModel::skipToPreviousChapter,
                onNextChapter = viewModel::skipToNextChapter,
                onPrevVideo = { viewModel.playAdjacentVideo(-1) },
                onNextVideo = { viewModel.playAdjacentVideo(1) },
                onEnterBackgroundPlay = {
                    // Toggle-armed mode: NEVER auto-exit or switch to audio-only when tapped!
                    viewModel.toggleBackgroundPlayArmed()
                },
                onLongPressBackgroundPlay = viewModel::toggleAutoBgForSession,
                onEnterPip = { enterPip() },
                onOpenSheet = viewModel::openSheet,
                onCloseSheet = viewModel::closeSheet,
                onSelectAudio = viewModel::selectAudioTrack,
                onSelectDspPreset = viewModel::setAudioDspPreset,
                onAudioDelayChange = { viewModel.setAudioDelayMs(it) },
                onSaveBtProfile = viewModel::saveCurrentBluetoothProfile,
                onUpdateAudioEq = viewModel::updateAudioEq,
                onSaveCustomEq = viewModel::saveCustomEqPreset,
                onBoostVolumeChange = viewModel::setBoostVolumePercent,
                onSelectSub = viewModel::selectSubTrack,
                onSelectSecondarySub = viewModel::selectSecondarySubTrack,
                onLoadDiscoveredSub = { path -> viewModel.addExternalSubtitle(path) },
                onSubDelayChange = viewModel::setSubDelayMs,
                onPickExternalSub = { subPicker.launch(arrayOf("*/*")) },
                onUpdateSubStyle = { size, pos, border, color, bg -> viewModel.updateSubtitleStyle(size, pos, border, color, bg) },
                onSelectSubFont = viewModel::setSubtitleFont,
                onToggleSubAssOverride = viewModel::setSubAssOverride,
                onSetPreferredSubLang = viewModel::setPreferredSubLanguage,
                onSearchOnlineSubs = viewModel::searchOnlineSubtitles,
                onDownloadOnlineSub = viewModel::downloadAndApplyOnlineSubtitle,
                onSelectUpscalePreset = viewModel::setUpscalePreset,
                onSelectUpscaleStrength = viewModel::setUpscaleStrength,
                onJumpToChapter = viewModel::jumpToChapter,
                onSeekDragStateChanged = viewModel::onSeekDragStateChanged,
                scrubPreviewBitmapFlow = viewModel.scrubPreviewBitmap,
                onRequestScrubPreview = viewModel::requestScrubPreview,
                onGenerateSmartChapters = viewModel::generateSmartChaptersNow,
                onSplitChapterMinutes = viewModel::applyChapterIntervalMinutes,
                onSplitChapterParts = viewModel::applyChapterParts,
                onToggleCompareBypass = viewModel::toggleCompareBypass,
                onSetCompareBypass = viewModel::setCompareBypass,
                onToggleDeband = viewModel::toggleDeband,
                onUpdateVideoEq = viewModel::updateVideoEq,
                onSetSpeed = viewModel::setSpeed,
                onAddBookmark = { viewModel.addBookmarkAtCurrentPosition() },
                onDeleteBookmark = viewModel::deleteBookmark,
                onPlayQueueVideo = viewModel::playVideoFromQueue,
                onFrameBack = viewModel::frameStepBackward,
                onFrameForward = viewModel::frameStepForward,
                onScreenshot = viewModel::captureScreenshot,
                onToggleAbLoop = viewModel::toggleAbLoopPoint,
                onSetSleepMinutes = viewModel::setSleepTimerMinutes,
                onToggleSleepEnd = viewModel::toggleSleepAtEndOfVideo,
                onSetLockMode = viewModel::setScreenLockMode,
                onResetZoom = { viewModel.setZoomScale(1.0f); viewModel.showToast("Original") },
                onSkipIntro = viewModel::skipActiveChapterPrompt,
                onPlayUpNext = viewModel::playUpNextNow,
                onDismissUpNext = viewModel::dismissUpNext,
                onCycleAspect = viewModel::cycleAspectMode,
                onToggleOrientation = viewModel::toggleOrientation,
            )
        }

        // --- UPPER-CENTER Frosted Thick-Bar Brightness Overlay (above center controls, never blocks Play/Pause or subs) ---
        AnimatedVisibility(
            visible = showBrightnessBar && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 82.dp),
        ) {
            val combined = if (extraDimFraction > 0f) -extraDimFraction else brightnessLevel.coerceAtLeast(0f)
            val pct = (((combined + 0.45f) / 1.45f) * 100).toInt().coerceIn(0, 100)
            UpperCenterThickBarOverlay(
                label = "Brightness",
                percentText = "$pct%",
                fraction = pct / 100f,
                fillColor = MaterialTheme.colorScheme.primary,
                icon = Icons.Rounded.BrightnessHigh,
            )
        }

        // --- UPPER-CENTER Frosted Thick-Bar Volume / Boost Overlay (Cyan 0-100%, Amber 101-200%) ---
        AnimatedVisibility(
            visible = showVolumeBar && !isInPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 82.dp),
        ) {
            val isBoost = volumeDisplayPercent > 100
            val barColor = if (isBoost) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary
            val icon = if (volumeDisplayPercent == 0) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
            UpperCenterThickBarOverlay(
                label = if (isBoost) "Boost" else "Volume",
                percentText = "$volumeDisplayPercent%",
                fraction = (volumeDisplayPercent / 200f).coerceIn(0f, 1f),
                fillColor = barColor,
                icon = icon,
            )
        }

        // Center pill strictly for horizontal scrubbing / pinch zoom readouts
        scrubHudText?.let { readout ->
            Box(modifier = Modifier.fillMaxSize().padding(bottom = 148.dp), contentAlignment = Alignment.BottomCenter) {
                GlassPill {
                    Text(readout, style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp), modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                }
            }
        }

        state.errorMessage?.let { message ->
            Box(modifier = Modifier.fillMaxSize().background(Color(0xCC000000)).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(message, style = MaterialTheme.typography.titleMedium.copy(color = Color(0xFFFF8A80)), textAlign = TextAlign.Center)
            }
        }
        }
    }
}

@Composable
private fun UpperCenterThickBarOverlay(
    label: String,
    percentText: String,
    fraction: Float,
    fillColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Column(
        modifier = Modifier
            .width(232.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xCC0B101B))
            .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, label, tint = fillColor, modifier = Modifier.size(18.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = percentText,
                style = MaterialTheme.typography.titleMedium.copy(
                    color = fillColor,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(11.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0x36FFFFFF)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(fillColor),
            )
        }
    }
}

@Composable
private fun VerticalCapsuleSlider(
    label: String,
    fraction: Float,
    percentText: String,
    fillColor: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xD80B101B))
            .border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(26.dp))
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = Color.White.copy(alpha = 0.85f), fontSize = 10.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false,
        )
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(126.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0x33FFFFFF)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // Fills cleanly upward from the bottom edge
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(fraction.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(50))
                    .background(fillColor),
            )
        }
        Text(
            text = percentText,
            style = MaterialTheme.typography.labelMedium.copy(color = fillColor, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            maxLines = 1,
            softWrap = false,
        )
        Icon(icon, null, tint = fillColor, modifier = Modifier.size(18.dp))
    }
}
