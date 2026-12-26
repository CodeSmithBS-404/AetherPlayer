package com.aether.player.player.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.QueueRepeatMode
import com.aether.player.core.util.Formatters
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import com.aether.player.ui.components.AetherLogoMark
import com.aether.player.ui.theme.AuroraCyan
import com.aether.player.ui.theme.NebulaViolet
import com.aether.player.ui.theme.QuantumCardBg
import com.aether.player.ui.theme.QuantumCardBorder
import com.aether.player.ui.theme.QuantumObsidianBlack
import kotlinx.coroutines.flow.StateFlow

/**
 * Dedicated Quantum Obsidian full-screen portrait Audio Player UI.
 * Shown exclusively when `isAudioOnly == true` so the video HUD remains untouched.
 */
@Composable
fun AudioPlayerView(
    state: PlayerUiState,
    positionFlow: StateFlow<Double>,
    artworkFlow: StateFlow<android.graphics.Bitmap?>,
    artistText: String,
    albumText: String,
    onMinimize: () -> Unit,
    onOpenQueue: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Double) -> Unit,
    onSeekBy: (Double) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
) {
    val livePos by positionFlow.collectAsStateWithLifecycle()
    val artwork by artworkFlow.collectAsStateWithLifecycle()
    val queueState by AudioQueueManager.state.collectAsStateWithLifecycle()

    var dragging by remember { mutableStateOf(false) }
    var dragPosSec by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val dismissThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    val dragOffsetY = remember { Animatable(0f) }

    val safeDur = state.durationSec.coerceAtLeast(1.0)
    val displayPos = if (dragging) dragPosSec.toDouble() else livePos.coerceIn(0.0, safeDur)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value.coerceAtLeast(0f)
                val progress = (dragOffsetY.value / (dismissThresholdPx * 3f)).coerceIn(0f, 0.25f)
                alpha = 1f - progress
            }
            .pointerInput(dismissThresholdPx) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dragOffsetY.value >= dismissThresholdPx) {
                            onMinimize()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(
                                    0f,
                                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch { dragOffsetY.animateTo(0f, spring()) }
                    },
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { dragOffsetY.snapTo(next) }
                    },
                )
            }
            .background(QuantumObsidianBlack)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Soft ambient radial glow tinted behind the album art poster
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            AuroraCyan.copy(alpha = 0.22f),
                            NebulaViolet.copy(alpha = 0.16f),
                            QuantumObsidianBlack,
                        ),
                        radius = 780f,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar: Minimize chevron, Now Playing label, Queue button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onMinimize) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Text(
                    "Now Playing",
                    style = MaterialTheme.typography.titleMedium.copy(
                        color = Color.White.copy(alpha = 0.9f),
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
                IconButton(onClick = onOpenQueue) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", tint = Color.White, modifier = Modifier.size(24.dp))
                }
            }

            Spacer(Modifier.weight(1f))

            // Rounded-square Album Art Poster Card (or Quantum Obsidian Æ emblem fallback)
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(QuantumCardBg)
                    .border(1.dp, QuantumCardBorder, RoundedCornerShape(28.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (artwork != null && !artwork!!.isRecycled) {
                    Image(
                        bitmap = artwork!!.asImageBitmap(),
                        contentDescription = "Album Art",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AetherLogoMark(size = 86.dp)
                        Text(
                            "AETHER AUDIO",
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = AuroraCyan.copy(alpha = 0.85f),
                                letterSpacing = 2.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(26.dp))

            // Title + Artist / Album subtitle
            Text(
                text = state.title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            val subtitle = listOf(artistText, albumText).filter { it.isNotBlank() }.joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.5.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(Modifier.weight(1f))

            // Full-width scrubbable seek bar with timestamps
            Slider(
                value = displayPos.toFloat().coerceIn(0f, safeDur.toFloat()),
                onValueChange = {
                    dragging = true
                    dragPosSec = it
                },
                onValueChangeFinished = {
                    val target = dragPosSec.toDouble()
                    dragging = false
                    onSeekTo(target)
                },
                valueRange = 0f..safeDur.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = AuroraCyan,
                    activeTrackColor = AuroraCyan,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    Formatters.formatDurationSeconds(displayPos),
                    style = MaterialTheme.typography.labelMedium.copy(color = Color.White.copy(alpha = 0.85f)),
                )
                Text(
                    Formatters.formatDurationSeconds(state.durationSec),
                    style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                )
            }

            Spacer(Modifier.height(16.dp))

            // Transport controls: Prev / -10s / Play-Pause / +10s / Next
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                }
                IconButton(onClick = { onSeekBy(-10.0) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Replay10, "Back 10s", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(28.dp))
                }
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(AuroraCyan, NebulaViolet)))
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        if (state.isPaused) "Play" else "Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(38.dp),
                    )
                }
                IconButton(onClick = { onSeekBy(10.0) }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Forward10, "Forward 10s", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                }
            }

            Spacer(Modifier.height(22.dp))

            // Quick-action pills: Equalizer, Speed, Repeat/Shuffle, Sleep Timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AudioQuickPill(Icons.Rounded.Equalizer, "EQ") { onOpenSheet(PlayerSheet.AUDIO) }
                AudioQuickPill(Icons.Rounded.Speed, state.speedLabel) { onOpenSheet(PlayerSheet.SPEED) }
                val repeatIcon = when (queueState.repeatMode) {
                    QueueRepeatMode.LOOP_ONE -> Icons.Rounded.RepeatOne
                    else -> Icons.Rounded.Repeat
                }
                AudioQuickPill(
                    icon = if (queueState.shuffleEnabled) Icons.Rounded.Shuffle else repeatIcon,
                    label = when {
                        queueState.shuffleEnabled -> "Shuffle"
                        queueState.repeatMode == QueueRepeatMode.LOOP_ONE -> "One"
                        queueState.repeatMode == QueueRepeatMode.LOOP_ALL -> "All"
                        else -> "Repeat"
                    },
                    active = queueState.shuffleEnabled || queueState.repeatMode != QueueRepeatMode.NONE,
                ) {
                    if (queueState.repeatMode == QueueRepeatMode.NONE && !queueState.shuffleEnabled) {
                        AudioQueueManager.toggleShuffle()
                    } else if (queueState.shuffleEnabled) {
                        AudioQueueManager.toggleShuffle()
                        AudioQueueManager.cycleRepeatMode()
                    } else {
                        AudioQueueManager.cycleRepeatMode()
                    }
                }
                AudioQuickPill(
                    Icons.Rounded.Bedtime,
                    state.sleepTimerMinutesLeft?.let { "${it}m" } ?: "Sleep",
                    active = state.sleepTimerMinutesLeft != null || state.sleepAtEndOfVideo,
                ) { onOpenSheet(PlayerSheet.SLEEP_TIMER) }
            }
        }
    }
}

@Composable
private fun AudioQuickPill(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val accent = if (active) AuroraCyan else Color.White.copy(alpha = 0.85f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) AuroraCyan.copy(alpha = 0.14f) else QuantumCardBg)
            .border(1.dp, if (active) AuroraCyan.copy(alpha = 0.5f) else QuantumCardBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, label, tint = accent, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(color = accent, fontSize = 10.sp), maxLines = 1)
    }
}
