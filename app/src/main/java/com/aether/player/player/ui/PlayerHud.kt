package com.aether.player.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import kotlinx.coroutines.flow.StateFlow

private val SubtleGlass = Color(0x8A0B0E15)
private val SubtleBorder = Color(0x1EFFFFFF)

/**
 * Redesigned borderless-gradient cinema HUD:
 * - Translucent top/bottom scrims instead of boxy double-bordered pills
 * - Dedicated Home button, quick 1.0x Speed pill, and Screen Lock on the main HUD
 * - Clean horizontally scrollable portrait action strip so zero icons ever clip
 * - Accurate chapter ticks inside seekbar only when real chapters exist
 * - Smart Auto-Play Next 5s dismissible countdown card
 */
@Composable
fun PlayerHud(
    state: PlayerUiState,
    positionFlow: StateFlow<Double>,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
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
    onSelectUpscalePreset: (UpscalePreset) -> Unit,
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
    onPlayUpNext: () -> Unit,
    onDismissUpNext: () -> Unit,
    onCycleAspect: () -> Unit,
    onToggleOrientation: () -> Unit,
) {
    if (state.isBuffering) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp)
        }
    }

    // Hold-for-2x Speed Floating Badge
    if (state.isHoldSpeedActive) {
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 18.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            GlassPill {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
        state.skipChapterPrompt?.let { chapter ->
            Box(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 18.dp, bottom = 112.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onSkipIntro)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Skip ${chapter.title}", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Icon(Icons.Rounded.FastForward, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    // Smart Auto-Play Next Episode 5s Countdown Card
    AnimatedVisibility(
        visible = state.upNextVideo != null && state.screenLockMode == ScreenLockMode.NONE,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.upNextVideo?.let { next ->
            Box(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(18.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Column(
                    modifier = Modifier
                        .width(260.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xE60B0E15))
                        .border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Up Next in ${state.upNextCountdownSec}s", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary))
                    Text(next.cleanTitle.ifBlank { next.title }, style = MaterialTheme.typography.titleMedium.copy(color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onPlayUpNext, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                            Text("Play Now", fontSize = 12.sp)
                        }
                        TextButton(onClick = onDismissUpNext) { Text("Cancel", color = Color.White) }
                    }
                }
            }
        }
    }

    // Lock Overlay
    if (state.screenLockMode != ScreenLockMode.NONE) {
        AnimatedVisibility(visible = state.isHudVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp), contentAlignment = Alignment.TopStart) {
                GlassPill {
                    Row(
                        modifier = Modifier.clickable { onSetLockMode(ScreenLockMode.NONE) }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(if (state.screenLockMode == ScreenLockMode.KIDS) Icons.Rounded.ChildCare else Icons.Rounded.LockOpen, "Unlock", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(if (state.screenLockMode == ScreenLockMode.KIDS) "Exit Kids Lock" else "Unlock Screen", color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        return
    }

    // Main Cinema Gradient Scrim HUD
    AnimatedVisibility(
        visible = state.isHudVisible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top Gradient Scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(110.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xD9000000), Color.Transparent))),
            )
            // Bottom Gradient Scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(185.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEB000000)))),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                // --- Clean Borderless Top Bar ---
                Row(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                    }
                    IconButton(onClick = onGoHome) {
                        Icon(Icons.Rounded.Home, "Home", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.clickable { onOpenSheet(PlayerSheet.VIDEO) },
                        ) {
                            val isHw = state.hwdecLabel.startsWith("mediacodec")
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFFFB74D)))
                            Text(state.decoderBadge, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xCCFFFFFF)))
                        }
                    }
                    IconButton(onClick = onEnterBackgroundPlay) {
                        Icon(Icons.Rounded.Headphones, "Background audio play", tint = if (state.isManualBgPlayArmed) MaterialTheme.colorScheme.primary else Color.White, modifier = Modifier.size(21.dp))
                    }
                    IconButton(onClick = onEnterPip) {
                        Icon(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }

                // --- Center Transport Controls ---
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    CenterIconButton(Icons.Rounded.Replay10, "Back", 50, 30) { onSeekBy(-state.settings.doubleTapSeekSec.toDouble()) }
                    CenterIconButton(
                        icon = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        desc = if (state.isPaused) "Play" else "Pause",
                        size = 68,
                        iconSize = 38,
                        primary = true,
                        onClick = onTogglePlayPause,
                    )
                    CenterIconButton(Icons.Rounded.Forward10, "Forward", 50, 30) { onSeekBy(state.settings.doubleTapSeekSec.toDouble()) }
                }

                // --- Bottom Seekbar + Clean Two-Row Scrollable Action Strip ---
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CleanChapterSeekBar(
                        positionFlow = positionFlow,
                        durationSec = state.durationSec,
                        chapters = state.chapters,
                        onSeekTo = onSeekTo,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )

                    // Row 1: Primary quick-access controls (including Speed & Lock right on HUD!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionButton(Icons.Rounded.Audiotrack, "Audio") { onOpenSheet(PlayerSheet.AUDIO) }
                        ActionButton(Icons.Rounded.Subtitles, "Sub") { onOpenSheet(PlayerSheet.SUBTITLE) }
                        ActionButton(Icons.Rounded.AutoAwesome, "Upscale") { onOpenSheet(PlayerSheet.VIDEO) }
                        ActionButton(Icons.Rounded.Speed, state.speedLabel) { onOpenSheet(PlayerSheet.SPEED) }
                        ActionButton(Icons.Rounded.Lock, "Lock") { onSetLockMode(ScreenLockMode.STANDARD) }
                        ActionButton(Icons.Rounded.AspectRatio, state.aspectMode.label, onCycleAspect)
                        ActionButton(Icons.Rounded.ScreenRotation, "Rotate", onToggleOrientation)
                        if (state.chapters.isNotEmpty()) {
                            ActionButton(Icons.AutoMirrored.Rounded.List, "Chapters") { onOpenSheet(PlayerSheet.CHAPTERS) }
                        }
                        ActionButton(Icons.Rounded.Info, "Info") { onOpenSheet(PlayerSheet.INFO) }
                        ActionButton(Icons.Rounded.MoreHoriz, "Tools") { onOpenSheet(PlayerSheet.TOOLS) }
                    }
                }
            }
        }
    }

    // Transient Feedback Toast
    AnimatedVisibility(visible = state.toastMessage != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 62.dp), contentAlignment = Alignment.TopCenter) {
            state.toastMessage?.let { msg ->
                GlassPill { Text(msg, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) }
            }
        }
    }

    // Sheets
    when (state.activeSheet) {
        PlayerSheet.AUDIO -> AudioSuiteSheet(state, onSelectAudio, onAudioDelayChange, onSaveBtProfile, onUpdateAudioEq, onBoostVolumeChange, onCloseSheet)
        PlayerSheet.SUBTITLE -> SubtitleSuiteSheet(state, onSelectSub, onSelectSecondarySub, onSubDelayChange, onPickExternalSub, onCloseSheet)
        PlayerSheet.VIDEO -> VideoUpscaleSheet(state, onSelectUpscalePreset, onToggleDeband, onUpdateVideoEq, onCloseSheet)
        PlayerSheet.SPEED -> SpeedSheet(state.speed, onSetSpeed, onCloseSheet)
        PlayerSheet.INFO -> VideoInfoSheet(state.videoInfo, onCloseSheet)
        PlayerSheet.TOOLS -> ToolsSheet(state, onSetSpeed, onFrameBack, onFrameForward, onScreenshot, onToggleAbLoop, { onOpenSheet(PlayerSheet.SLEEP_TIMER) }, { onOpenSheet(PlayerSheet.INFO) }, onSetLockMode, onResetZoom, onCloseSheet)
        PlayerSheet.SLEEP_TIMER -> SleepTimerSheet(state, onSetSleepMinutes, onToggleSleepEnd, onCloseSheet)
        PlayerSheet.CHAPTERS -> ChapterPickerSheet(state.chapters, { ch -> onSeekTo(ch.startSeconds); onCloseSheet() }, onCloseSheet)
        null -> Unit
    }
}

@Composable
private fun CleanChapterSeekBar(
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

    Column(modifier = modifier) {
        // Floating live tooltip while dragging thumb
        if (isDragging) {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp), contentAlignment = Alignment.Center) {
                GlassPill {
                    Text(
                        text = Formatters.formatDurationSeconds(displaySec),
                        style = MaterialTheme.typography.labelMedium.copy(color = primaryColor, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Formatters.formatDurationSeconds(displaySec), style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontFeatureSettings = "tnum"))
            Box(modifier = Modifier.weight(1f).height(28.dp), contentAlignment = Alignment.Center) {
                Slider(
                    value = displayFraction,
                    onValueChange = { isDragging = true; dragFraction = it },
                    onValueChangeFinished = { val target = dragFraction * safeDuration; isDragging = false; onSeekTo(target) },
                    colors = SliderDefaults.colors(
                        thumbColor = primaryColor,
                        activeTrackColor = primaryColor,
                        inactiveTrackColor = Color(0x40FFFFFF),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                // Only draw chapter ticks inside valid interior bounds when real chapters exist
                if (chapters.size > 1 && durationSec > 5.0) {
                    Canvas(modifier = Modifier.fillMaxWidth().height(4.dp).padding(horizontal = 12.dp)) {
                        for (ch in chapters) {
                            val frac = (ch.startSeconds / durationSec).toFloat()
                            if (frac > 0.03f && frac < 0.97f) {
                                val x = size.width * frac
                                drawLine(
                                    color = if (ch.isSkipTarget) primaryColor else Color(0xCCFFFFFF),
                                    start = Offset(x, 0f),
                                    end = Offset(x, size.height),
                                    strokeWidth = 1.5.dp.toPx(),
                                )
                            }
                        }
                    }
                }
            }
            Text(Formatters.formatDurationSeconds(durationSec), style = MaterialTheme.typography.labelMedium.copy(color = Color(0xB8FFFFFF), fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
fun GlassPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(SubtleGlass)
            .border(0.5.dp, SubtleBorder, RoundedCornerShape(50)),
    ) { content() }
}

@Composable
private fun CenterIconButton(
    icon: ImageVector,
    desc: String,
    size: Int,
    iconSize: Int,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color(0x66000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xE0FFFFFF), fontSize = 10.sp), maxLines = 1)
    }
}
