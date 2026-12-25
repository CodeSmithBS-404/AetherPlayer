package com.aether.player.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.BookmarkItem
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

private val SubtleGlass = Color(0x990D1017)
private val SubtleBorder = Color(0x14FFFFFF)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerHud(
    state: PlayerUiState,
    positionFlow: StateFlow<Double>,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Double) -> Unit,
    onSeekFast: (Double) -> Unit,
    onSeekBy: (Double) -> Unit,
    onEnterBackgroundPlay: () -> Unit,
    onLongPressBackgroundPlay: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenSheet: (PlayerSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onSelectAudio: (Int?) -> Unit,
    onSelectDspPreset: (AudioDspPreset) -> Unit,
    onAudioDelayChange: (Long) -> Unit,
    onSaveBtProfile: () -> Unit,
    onUpdateAudioEq: (AudioEqState) -> Unit,
    onSaveCustomEq: (String) -> Unit,
    onBoostVolumeChange: (Int) -> Unit,
    onSelectSub: (Int?) -> Unit,
    onSelectSecondarySub: (Int?) -> Unit,
    onLoadDiscoveredSub: (String) -> Unit,
    onSubDelayChange: (Long) -> Unit,
    onPickExternalSub: () -> Unit,
    onSelectUpscalePreset: (UpscalePreset) -> Unit,
    onToggleCompareBypass: () -> Unit,
    onToggleDeband: () -> Unit,
    onUpdateVideoEq: (VideoEqState) -> Unit,
    onSetSpeed: (Double) -> Unit,
    onAddBookmark: () -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onPlayQueueVideo: (VideoItem) -> Unit,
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

    if (state.isHoldSpeedActive) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 18.dp), contentAlignment = Alignment.TopCenter) {
            GlassPill {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text("${state.settings.holdSpeed}x Speed", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    AnimatedVisibility(visible = state.skipChapterPrompt != null && state.screenLockMode == ScreenLockMode.NONE, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        state.skipChapterPrompt?.let { chapter ->
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 18.dp, bottom = 112.dp), contentAlignment = Alignment.BottomEnd) {
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary).clickable(onClick = onSkipIntro).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Skip ${chapter.title}", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Icon(Icons.Rounded.FastForward, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    AnimatedVisibility(visible = state.upNextVideo != null && state.screenLockMode == ScreenLockMode.NONE, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        state.upNextVideo?.let { next ->
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(18.dp), contentAlignment = Alignment.BottomEnd) {
                Column(
                    modifier = Modifier.width(264.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xEB0D1017)).border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(16.dp)).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Up Next in ${state.upNextCountdownSec}s", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary))
                    Text(next.cleanTitle.ifBlank { next.title }, style = MaterialTheme.typography.titleMedium.copy(color = Color.White), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = onPlayUpNext, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) { Text("Play Now", fontSize = 12.sp) }
                        TextButton(onClick = onDismissUpNext) { Text("Cancel", color = Color.White) }
                    }
                }
            }
        }
    }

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

    AnimatedVisibility(visible = state.isHudVisible, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxWidth().height(112.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color(0xDC000000), Color.Transparent))))
            Box(modifier = Modifier.fillMaxWidth().height(190.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000)))))

            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 8.dp, vertical = 6.dp)) {
                // Top Bar: Back, Home, Marquee Title + Status Chip, Headphones (tap=BG, long=Stay), PiP, Lock
                Row(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White)
                    }
                    IconButton(onClick = onGoHome, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Home, "Home", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.clickable { onOpenSheet(PlayerSheet.INFO) },
                        ) {
                            val isHw = state.hwdecLabel.startsWith("mediacodec")
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)))
                            Text(state.decoderBadge, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xCCFFFFFF)))
                        }
                    }
                    // Headphones button: Tap = BG play right now, Long-press = Toggle Stay in BG on Home/Screen-Off
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .combinedClickable(
                                onClick = onEnterBackgroundPlay,
                                onLongClick = onLongPressBackgroundPlay,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Headphones,
                            "Background Play (long-press to auto-keep)",
                            tint = if (state.autoBgForSession || state.isManualBgPlayArmed) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        if (state.autoBgForSession) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-6).dp, y = 6.dp)
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                    IconButton(onClick = onEnterPip, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.PictureInPictureAlt, "Picture-in-Picture", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { onSetLockMode(ScreenLockMode.STANDARD) }, modifier = Modifier.size(38.dp)) {
                        Icon(Icons.Rounded.Lock, "Lock Screen", tint = Color.White, modifier = Modifier.size(19.dp))
                    }
                }

                // Center Transport Controls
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

                // Bottom Dock: Precision Fine-Scrubbing Seekbar + Scrollable Action Strip
                Column(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FineScrubChapterSeekBar(
                        positionFlow = positionFlow,
                        durationSec = state.durationSec,
                        chapters = state.chapters,
                        bookmarks = state.bookmarks,
                        onSeekFast = onSeekFast,
                        onSeekExact = onSeekTo,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionButton(Icons.Rounded.Audiotrack, "Audio") { onOpenSheet(PlayerSheet.AUDIO) }
                        ActionButton(Icons.Rounded.Subtitles, "Sub") { onOpenSheet(PlayerSheet.SUBTITLE) }
                        ActionButton(Icons.Rounded.Speed, state.speedLabel) { onOpenSheet(PlayerSheet.SPEED) }
                        ActionButton(Icons.Rounded.AutoAwesome, "AI Upscale") { onOpenSheet(PlayerSheet.VIDEO) }
                        ActionButton(Icons.AutoMirrored.Rounded.List, "Chapters") { onOpenSheet(PlayerSheet.CHAPTERS) }
                        ActionButton(Icons.AutoMirrored.Rounded.QueueMusic, "Queue") { onOpenSheet(PlayerSheet.QUEUE) }
                        ActionButton(Icons.Rounded.AspectRatio, state.aspectMode.label, onCycleAspect)
                        ActionButton(Icons.Rounded.ScreenRotation, "Rotate", onToggleOrientation)
                        ActionButton(Icons.Rounded.Info, "Info") { onOpenSheet(PlayerSheet.INFO) }
                        ActionButton(Icons.Rounded.MoreHoriz, "Tools") { onOpenSheet(PlayerSheet.TOOLS) }
                    }
                }
            }
        }
    }

    AnimatedVisibility(visible = state.toastMessage != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 62.dp), contentAlignment = Alignment.TopCenter) {
            state.toastMessage?.let { msg ->
                GlassPill { Text(msg, color = Color.White, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) }
            }
        }
    }

    when (state.activeSheet) {
        PlayerSheet.AUDIO -> AudioSuiteSheet(state, onSelectAudio, onSelectDspPreset, onAudioDelayChange, onSaveBtProfile, onUpdateAudioEq, onSaveCustomEq, onBoostVolumeChange, onCloseSheet)
        PlayerSheet.SUBTITLE -> SubtitleSuiteSheet(state, onSelectSub, onSelectSecondarySub, onLoadDiscoveredSub, onSubDelayChange, onPickExternalSub, onCloseSheet)
        PlayerSheet.VIDEO -> VideoUpscaleSheet(state, onSelectUpscalePreset, onToggleCompareBypass, onToggleDeband, onUpdateVideoEq, onCloseSheet)
        PlayerSheet.SPEED -> SpeedSheet(state.speed, onSetSpeed, onCloseSheet)
        PlayerSheet.QUEUE -> VideoQueueSheet(state.mediaKey, { v -> onPlayQueueVideo(v) }, onCloseSheet)
        PlayerSheet.INFO -> VideoInfoSheet(state.videoInfo, onCloseSheet)
        PlayerSheet.TOOLS -> ToolsSheet(state, onSetSpeed, onAddBookmark, onFrameBack, onFrameForward, onScreenshot, onToggleAbLoop, { onOpenSheet(PlayerSheet.SLEEP_TIMER) }, { onOpenSheet(PlayerSheet.INFO) }, onSetLockMode, onResetZoom, onCloseSheet)
        PlayerSheet.SLEEP_TIMER -> SleepTimerSheet(state, onSetSleepMinutes, onToggleSleepEnd, onCloseSheet)
        PlayerSheet.CHAPTERS -> ChapterAndBookmarksSheet(state.chapters, state.bookmarks, { ch -> onSeekTo(ch.startSeconds); onCloseSheet() }, { bm -> onSeekTo(bm.timestampMs / 1000.0); onCloseSheet() }, onAddBookmark, onDeleteBookmark, onCloseSheet)
        null -> Unit
    }
}

/**
 * Precision seekbar with:
 * - Instantaneous keyframe seeking while dragging + exact seek on release
 * - Vertical Fine-Scrubbing: drag finger UP to shift sensitivity (`Normal` -> `Half` -> `Quarter` -> `Fine`)
 * - Real chapter ticks & bookmark diamond markers
 */
@Composable
private fun FineScrubChapterSeekBar(
    positionFlow: StateFlow<Double>,
    durationSec: Double,
    chapters: List<ChapterInfo>,
    bookmarks: List<BookmarkItem>,
    onSeekFast: (Double) -> Unit,
    onSeekExact: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val livePosSec by positionFlow.collectAsStateWithLifecycle()
    val safeDuration = durationSec.coerceAtLeast(1.0)
    var isDragging by remember { mutableStateOf(false) }
    var dragSec by remember { mutableFloatStateOf(0f) }
    var dragVerticalOffset by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val (sensitivityLabel, speedFactor) = when {
        dragVerticalOffset < -160f -> "Fine (10%)" to 0.10f
        dragVerticalOffset < -95f -> "Quarter (25%)" to 0.25f
        dragVerticalOffset < -40f -> "Half (50%)" to 0.50f
        else -> "Normal" to 1.0f
    }

    val displaySec = if (isDragging) dragSec.toDouble() else livePosSec
    val displayFraction = (displaySec / safeDuration).toFloat().coerceIn(0f, 1f)
    val primaryColor = MaterialTheme.colorScheme.primary

    Column(modifier = modifier) {
        if (isDragging) {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 3.dp), contentAlignment = Alignment.Center) {
                GlassPill {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Formatters.formatDurationSeconds(displaySec), style = MaterialTheme.typography.labelMedium.copy(color = primaryColor, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
                        Text(sensitivityLabel, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xCCFFFFFF)))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Formatters.formatDurationSeconds(displaySec), style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontFeatureSettings = "tnum"))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(safeDuration) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                dragVerticalOffset = 0f
                                val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                                dragSec = (frac * safeDuration).toFloat()
                                onSeekFast(dragSec.toDouble())
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragVerticalOffset = (dragVerticalOffset + dragAmount.y).coerceIn(-240f, 20f)
                                val deltaFrac = (dragAmount.x / trackWidthPx) * speedFactor
                                dragSec = (dragSec + deltaFrac * safeDuration.toFloat()).coerceIn(0f, safeDuration.toFloat())
                                onSeekFast(dragSec.toDouble())
                            },
                            onDragEnd = {
                                val target = dragSec.toDouble()
                                isDragging = false
                                dragVerticalOffset = 0f
                                onSeekExact(target)
                            },
                            onDragCancel = {
                                isDragging = false
                                dragVerticalOffset = 0f
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                    val cy = size.height / 2f
                    val trackH = 3.5.dp.toPx()
                    // Inactive track
                    drawLine(Color(0x3DFFFFFF), Offset(0f, cy), Offset(size.width, cy), strokeWidth = trackH, cap = StrokeCap.Round)
                    // Active track
                    val thumbX = (size.width * displayFraction).coerceIn(0f, size.width)
                    drawLine(primaryColor, Offset(0f, cy), Offset(thumbX, cy), strokeWidth = trackH, cap = StrokeCap.Round)
                    // Chapter ticks (only real interior chapters)
                    if (chapters.size > 1 && durationSec > 5.0) {
                        for (ch in chapters) {
                            val frac = (ch.startSeconds / durationSec).toFloat()
                            if (frac in 0.03f..0.97f) {
                                val x = size.width * frac
                                drawLine(if (ch.isSkipTarget) Color(0xFFF59E0B) else Color(0xCCFFFFFF), Offset(x, cy - 4.dp.toPx()), Offset(x, cy + 4.dp.toPx()), strokeWidth = 1.5.dp.toPx())
                            }
                        }
                    }
                    // Bookmark dots
                    for (bm in bookmarks) {
                        val frac = ((bm.timestampMs / 1000.0) / safeDuration).toFloat()
                        if (frac in 0.01f..0.99f) {
                            drawCircle(Color(0xFFA855F7), radius = 3.dp.toPx(), center = Offset(size.width * frac, cy))
                        }
                    }
                    // Crisp thumb
                    drawCircle(Color.White, radius = if (isDragging) 8.5.dp.toPx() else 6.dp.toPx(), center = Offset(thumbX, cy))
                    drawCircle(primaryColor, radius = if (isDragging) 5.dp.toPx() else 3.5.dp.toPx(), center = Offset(thumbX, cy))
                }
            }
            Text(Formatters.formatDurationSeconds(durationSec), style = MaterialTheme.typography.labelMedium.copy(color = Color(0xB8FFFFFF), fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
fun GlassPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.clip(RoundedCornerShape(50)).background(SubtleGlass).border(0.5.dp, SubtleBorder, RoundedCornerShape(50))) { content() }
}

@Composable
private fun CenterIconButton(icon: ImageVector, desc: String, size: Int, iconSize: Int, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(size.dp).clip(CircleShape).background(if (primary) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color(0x66000000)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 9.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xE0FFFFFF), fontSize = 9.5.sp), maxLines = 1)
    }
}
