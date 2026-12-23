package com.aether.player.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import kotlinx.coroutines.flow.StateFlow

private val GlassFill = Color(0xAA0A0E14)
private val GlassBorder = Color(0x2BFFFFFF)

@Composable
fun PlayerHud(
    state: PlayerUiState,
    positionFlow: StateFlow<Double>,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Double) -> Unit,
    onSeekBy: (Double) -> Unit,
    onEnterBackgroundPlay: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onSelectAudio: (Int?) -> Unit,
    onAudioDelayChange: (Long) -> Unit,
    onSaveBtProfile: () -> Unit,
    onUpdateAudioEq: (AudioEqState) -> Unit,
    onBoostVolumeChange: (Int) -> Unit,
    onSelectSub: (Int?) -> Unit,
    onSelectSecondarySub: (Int?) -> Unit,
    onSubDelayChange: (Long) -> Unit,
    onPickExternalSub: () -> Unit,
    onToggleQualityMode: () -> Unit,
    onToggleDeband: () -> Unit,
    onUpdateVideoEq: (VideoEqState) -> Unit,
    onSetSpeed: (Double) -> Unit,
    onFrameBack: () -> Unit,
    onFrameForward: () -> Unit,
    onScreenshot: (Boolean) -> Unit,
    onToggleAbLoop: () -> Unit,
    onSetSleepMinutes: (Int?) -> Unit,
    onToggleSleepEnd: () -> Unit,
    onSetLockMode: (ScreenLockMode) -> Unit,
    onResetZoom: () -> Unit,
    onSkipIntro: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleOrientation: () -> Unit,
) {
    // Center buffering spinner
    if (state.isBuffering) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
        }
    }

    // Floating Hold-for-2x Speed Badge
    if (state.isHoldSpeedActive) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            GlassPill {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("${state.settings.holdSpeed}x Speed", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    // Non-intrusive 5s Floating "Skip Intro / Outro" Chip
    AnimatedVisibility(
        visible = state.skipChapterPrompt != null && state.screenLockMode == ScreenLockMode.NONE,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        val chapter = state.skipChapterPrompt
        if (chapter != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(end = 18.dp, bottom = 92.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.92f))
                        .clickable(onClick = onSkipIntro)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Skip ${chapter.title}",
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                    )
                    Icon(Icons.Rounded.FastForward, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    // Locked Mode Overlay (only shows unlock pill when tapped)
    if (state.screenLockMode != ScreenLockMode.NONE) {
        AnimatedVisibility(visible = state.isHudVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(24.dp),
                contentAlignment = Alignment.TopStart,
            ) {
                GlassPill {
                    Row(
                        modifier = Modifier
                            .clickable { onSetLockMode(ScreenLockMode.NONE) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (state.screenLockMode == ScreenLockMode.KIDS) Icons.Rounded.ChildCare else Icons.Rounded.LockOpen,
                            contentDescription = "Unlock",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (state.screenLockMode == ScreenLockMode.KIDS) "Tap to exit Kids Lock" else "Unlock",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
        return
    }

    // Main Frosted-Glass Floating Pill HUD
    AnimatedVisibility(
        visible = state.isHudVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xB3000000),
                        0.28f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1.0f to Color(0xCC000000),
                    ),
                )
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassPill(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 10.dp),
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                        }
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontSize = 14.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Live Decoder & FPS Pill
                GlassPill {
                    Row(
                        modifier = Modifier
                            .clickable { onOpenSheet(PlayerSheet.VIDEO) }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val isHw = state.hwdecLabel.startsWith("mediacodec")
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFFFB74D)),
                        )
                        Text(
                            text = state.decoderBadge,
                            style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                        )
                    }
                }

                // Quick Top Controls: Background Play + PiP
                GlassPill {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onEnterBackgroundPlay, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.Headphones, "Background audio play", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = onEnterPip, modifier = Modifier.size(38.dp)) {
                            Icon(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            // Center Transport Controls
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                TransportButton(Icons.Rounded.Replay10, "Back 10s", 48, 26, onClick = { onSeekBy(-state.settings.doubleTapSeekSec.toDouble()) })
                TransportButton(
                    icon = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (state.isPaused) "Play" else "Pause",
                    size = 66,
                    iconSize = 36,
                    accent = true,
                    onClick = onTogglePlayPause,
                )
                TransportButton(Icons.Rounded.Forward10, "Forward 10s", 48, 26, onClick = { onSeekBy(state.settings.doubleTapSeekSec.toDouble()) })
            }

            // Bottom Seekbar & Action Pills
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassPill(modifier = Modifier.fillMaxWidth()) {
                    ChapterAwareSeekBar(
                        positionFlow = positionFlow,
                        durationSec = state.durationSec,
                        chapters = state.chapters,
                        onSeekTo = onSeekTo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPill {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                            HudActionChip(Icons.Rounded.Audiotrack, "Audio") { onOpenSheet(PlayerSheet.AUDIO) }
                            HudActionChip(Icons.Rounded.Subtitles, "Sub") { onOpenSheet(PlayerSheet.SUBTITLE) }
                            HudActionChip(Icons.Rounded.Tune, "Video") { onOpenSheet(PlayerSheet.VIDEO) }
                            if (state.chapters.isNotEmpty()) {
                                HudActionChip(Icons.AutoMirrored.Rounded.List, "Ch") { onOpenSheet(PlayerSheet.CHAPTERS) }
                            }
                            HudActionChip(Icons.Rounded.MoreHoriz, "Tools") { onOpenSheet(PlayerSheet.TOOLS) }
                        }
                    }

                    GlassPill {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                            HudActionChip(Icons.Rounded.AspectRatio, state.aspectMode.label, onCycleAspect)
                            IconButton(onClick = onToggleOrientation, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.ScreenRotation, "Rotate", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    // Transient Floating Feedback Toast (e.g., lip-sync applied, screenshot saved)
    AnimatedVisibility(
        visible = state.toastMessage != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = 64.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            state.toastMessage?.let { msg ->
                GlassPill {
                    Text(
                        text = msg,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }

    // Modal Bottom Sheets
    when (state.activeSheet) {
        PlayerSheet.AUDIO -> AudioSuiteSheet(
            state = state,
            onSelectAudio = onSelectAudio,
            onAudioDelayChange = onAudioDelayChange,
            onSaveBtProfile = onSaveBtProfile,
            onUpdateAudioEq = onUpdateAudioEq,
            onBoostVolumeChange = onBoostVolumeChange,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.SUBTITLE -> SubtitleSuiteSheet(
            state = state,
            onSelectPrimary = onSelectSub,
            onSelectSecondary = onSelectSecondarySub,
            onSubDelayChange = onSubDelayChange,
            onPickExternalSub = onPickExternalSub,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.VIDEO -> VideoPipelineSheet(
            state = state,
            onToggleQualityMode = onToggleQualityMode,
            onToggleDeband = onToggleDeband,
            onUpdateVideoEq = onUpdateVideoEq,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.TOOLS -> ToolsSheet(
            state = state,
            onSetSpeed = onSetSpeed,
            onFrameBack = onFrameBack,
            onFrameForward = onFrameForward,
            onScreenshot = onScreenshot,
            onToggleAbLoop = onToggleAbLoop,
            onOpenSleepTimer = { onOpenSheet(PlayerSheet.SLEEP_TIMER) },
            onLockMode = onSetLockMode,
            onResetZoom = onResetZoom,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.SLEEP_TIMER -> SleepTimerSheet(
            state = state,
            onSelectMinutes = onSetSleepMinutes,
            onToggleEndOfVideo = onToggleSleepEnd,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.CHAPTERS -> ChapterPickerSheet(
            chapters = state.chapters,
            onSelectChapter = { ch -> onSeekTo(ch.startSeconds); onCloseSheet() },
            onDismiss = onCloseSheet,
        )
        null -> Unit
    }
}

@Composable
private fun ChapterAwareSeekBar(
    positionFlow: StateFlow<Double>,
    durationSec: Double,
    chapters: List<ChapterInfo>,
    onSeekTo: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val livePosSec by positionFlow.collectAsStateWithLifecycle()
    val safeDuration = durationSec.coerceAtLeast(1.0)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val displayFraction = if (isDragging) dragFraction else (livePosSec / safeDuration).toFloat().coerceIn(0f, 1f)
    val displaySec = if (isDragging) dragFraction * safeDuration else livePosSec
    val primaryColor = MaterialTheme.colorScheme.primary

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = Formatters.formatDurationSeconds(displaySec),
            style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontFeatureSettings = "tnum"),
        )
        Box(modifier = Modifier.weight(1f).height(28.dp), contentAlignment = Alignment.Center) {
            Slider(
                value = displayFraction,
                onValueChange = { isDragging = true; dragFraction = it },
                onValueChangeFinished = { val target = dragFraction * safeDuration; isDragging = false; onSeekTo(target) },
                colors = SliderDefaults.colors(thumbColor = primaryColor, activeTrackColor = primaryColor, inactiveTrackColor = Color(0x44FFFFFF)),
                modifier = Modifier.fillMaxWidth(),
            )
            if (chapters.isNotEmpty() && durationSec > 0.0) {
                Canvas(modifier = Modifier.fillMaxWidth().height(6.dp).padding(horizontal = 10.dp)) {
                    chapters.forEach { chapter ->
                        val frac = (chapter.startSeconds / durationSec).toFloat().coerceIn(0f, 1f)
                        if (frac > 0.01f && frac < 0.99f) {
                            val x = size.width * frac
                            drawLine(
                                color = if (chapter.isSkipTarget) primaryColor else Color(0xEEFFFFFF),
                                start = Offset(x, 0f),
                                end = Offset(x, size.height),
                                strokeWidth = 2.dp.toPx(),
                            )
                        }
                    }
                }
            }
        }
        Text(
            text = Formatters.formatDurationSeconds(durationSec),
            style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFFC8D1DE), fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
fun GlassPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(GlassFill)
            .border(0.75.dp, GlassBorder, RoundedCornerShape(50)),
    ) { content() }
}

@Composable
private fun TransportButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    size: Int,
    iconSize: Int,
    onClick: () -> Unit,
    accent: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else GlassFill)
            .border(if (accent) 1.25.dp else 0.75.dp, if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else GlassBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription, tint = Color.White, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun HudActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(17.dp))
        Text(label, style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontSize = 11.sp), maxLines = 1)
    }
}
