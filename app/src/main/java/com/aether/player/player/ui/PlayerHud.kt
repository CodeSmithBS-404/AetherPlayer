package com.aether.player.player.ui

import android.os.SystemClock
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
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChildCare
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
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
import androidx.compose.runtime.mutableLongStateOf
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

// Sleek high-contrast Frosted-Pill style (#B30B0F19 + subtle 1dp hairline border)
private val FrostedPillBg = Color(0xB30B0F19)
private val FrostedPillBorder = Color(0x28FFFFFF)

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
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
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

    // Hold-anywhere for 2.0x Speed floating top-center pill
    if (state.isHoldSpeedActive) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 18.dp), contentAlignment = Alignment.TopCenter) {
            GlassPill {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${state.settings.holdSpeed}x", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    AnimatedVisibility(visible = state.skipChapterPrompt != null && state.screenLockMode == ScreenLockMode.NONE, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        state.skipChapterPrompt?.let { chapter ->
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(end = 18.dp, bottom = 128.dp), contentAlignment = Alignment.BottomEnd) {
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
                    modifier = Modifier.width(264.dp).clip(RoundedCornerShape(16.dp)).background(FrostedPillBg).border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(16.dp)).padding(14.dp),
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
            // Subtle edge scrims for extra contrast over bright HDR/white frames
            Box(modifier = Modifier.fillMaxWidth().height(92.dp).align(Alignment.TopCenter).background(Brush.verticalGradient(listOf(Color(0x99000000), Color.Transparent))))
            Box(modifier = Modifier.fillMaxWidth().height(175.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC2000000)))))

            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 10.dp, vertical = 8.dp)) {
                // --- Top Bar: Frosted Pill Containers ---
                Row(
                    modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Left Pill: [← Home | Clean Title]
                    GlassPill(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.padding(end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(20.dp))
                            }
                            IconButton(onClick = onGoHome, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Rounded.Home, "Home", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                            Text(
                                text = state.title,
                                style = MaterialTheme.typography.titleMedium.copy(color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                modifier = Modifier.weight(1f).padding(start = 4.dp).basicMarquee(),
                            )
                        }
                    }

                    // Status Pill: [• HW • 24fps]
                    GlassPill(modifier = Modifier.clickable { onOpenSheet(PlayerSheet.INFO) }) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            val isHw = state.hwdecLabel.startsWith("mediacodec")
                            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)))
                            Text(state.decoderBadge, style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontSize = 10.5.sp), maxLines = 1)
                        }
                    }

                    // Action Pill: [Headphones | PiP | Lock]
                    GlassPill {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .combinedClickable(onClick = onEnterBackgroundPlay, onLongClick = onLongPressBackgroundPlay),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Headphones,
                                    "Background Play",
                                    tint = if (state.autoBgForSession || state.isManualBgPlayArmed) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                                if (state.autoBgForSession) {
                                    Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = (-6).dp, y = 6.dp).size(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                                }
                            }
                            IconButton(onClick = onEnterPip, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.PictureInPictureAlt, "PiP", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onSetLockMode(ScreenLockMode.STANDARD) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Rounded.Lock, "Lock", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }

                // --- Center Transport Controls: High-Contrast Dark Circular Buttons + Cyan Ring ---
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                ) {
                    CenterCircleButton(Icons.Rounded.Replay10, "Back", 56, 28, primary = false) { onSeekBy(-state.settings.doubleTapSeekSec.toDouble()) }
                    CenterCircleButton(
                        icon = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        desc = if (state.isPaused) "Play" else "Pause",
                        size = 72,
                        iconSize = 38,
                        primary = true,
                        onClick = onTogglePlayPause,
                    )
                    CenterCircleButton(Icons.Rounded.Forward10, "Forward", 56, 28, primary = false) { onSeekBy(state.settings.doubleTapSeekSec.toDouble()) }
                }

                // --- Bottom Dock: Frosted Seekbar Pill + Frosted Action Pill ---
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Frosted Seekbar Container + YouTube-style tappable Chapter Title
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(FrostedPillBg)
                            .border(1.dp, FrostedPillBorder, RoundedCornerShape(20.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            state.currentChapterTitle?.let { chTitle ->
                                Row(
                                    modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onOpenSheet(PlayerSheet.CHAPTERS) }.padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(chTitle, style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("›", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                }
                            }
                            DecoupledChapterSeekBar(
                                positionFlow = positionFlow,
                                durationSec = state.durationSec,
                                chapters = state.chapters,
                                bookmarks = state.bookmarks,
                                onSeekFast = onSeekFast,
                                onSeekExact = onSeekTo,
                            )
                        }
                    }

                    // Frosted Action Pill Bar (fits cleanly in both Portrait & Landscape)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(FrostedPillBg)
                            .border(1.dp, FrostedPillBorder, RoundedCornerShape(20.dp)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ActionButton(Icons.Rounded.Audiotrack, "Audio") { onOpenSheet(PlayerSheet.AUDIO) }
                            ActionButton(Icons.Rounded.Subtitles, "Sub") { onOpenSheet(PlayerSheet.SUBTITLE) }
                            ActionButton(Icons.Rounded.Speed, state.speedLabel) { onOpenSheet(PlayerSheet.SPEED) }
                            ActionButton(Icons.Rounded.AutoAwesome, "Video") { onOpenSheet(PlayerSheet.VIDEO) }
                            ActionButton(Icons.AutoMirrored.Rounded.List, "Chapters") { onOpenSheet(PlayerSheet.CHAPTERS) }
                            ActionButton(Icons.Rounded.AspectRatio, state.aspectMode.label, onCycleAspect)
                            ActionButton(Icons.Rounded.ScreenRotation, "Rotate", onToggleOrientation)
                            ActionButton(Icons.Rounded.MoreHoriz, "Tools") { onOpenSheet(PlayerSheet.TOOLS) }
                        }
                    }
                }
            }
        }
    }

    AnimatedVisibility(visible = state.toastMessage != null, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 64.dp), contentAlignment = Alignment.TopCenter) {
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
        PlayerSheet.CHAPTERS -> ChapterAndBookmarksSheet(state.chapters, state.currentChapterIndex, state.bookmarks, { ch -> onSeekTo(ch.startSeconds); onCloseSheet() }, onPrevChapter, onNextChapter, { bm -> onSeekTo(bm.timestampMs / 1000.0); onCloseSheet() }, onAddBookmark, onDeleteBookmark, onCloseSheet)
        null -> Unit
    }
}

/**
 * Decoupled Drag-State Seekbar (NEVER snaps back!):
 * - Local `isUserSeeking`, `dragPreviewSeconds`, and `seekLockUntilMs` (450 ms settle lock).
 * - Vertical slide-up shifts sensitivity (`Normal` -> `0.5x` -> `0.25x`).
 * - Floating preview bubble displays target timestamp + matching chapter title.
 */
@Composable
private fun DecoupledChapterSeekBar(
    positionFlow: StateFlow<Double>,
    durationSec: Double,
    chapters: List<ChapterInfo>,
    bookmarks: List<BookmarkItem>,
    onSeekFast: (Double) -> Unit,
    onSeekExact: (Double) -> Unit,
) {
    val livePosSec by positionFlow.collectAsStateWithLifecycle()
    val safeDuration = durationSec.coerceAtLeast(1.0)
    var isUserSeeking by remember { mutableStateOf(false) }
    var dragPreviewSec by remember { mutableFloatStateOf(0f) }
    var seekLockUntilMs by remember { mutableLongStateOf(0L) }
    var dragVerticalOffset by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val (sensitivityLabel, speedFactor) = when {
        dragVerticalOffset < -130f -> "Fine 0.25x" to 0.25f
        dragVerticalOffset < -55f -> "Slow 0.5x" to 0.50f
        else -> "Normal" to 1.0f
    }

    val isLocked = isUserSeeking || SystemClock.elapsedRealtime() < seekLockUntilMs
    val displaySec = if (isLocked) dragPreviewSec.toDouble() else livePosSec
    val displayFraction = (displaySec / safeDuration).toFloat().coerceIn(0f, 1f)
    val previewChapter = remember(chapters, displaySec) {
        chapters.lastOrNull { it.startSeconds <= displaySec }?.title
    }
    val primaryColor = MaterialTheme.colorScheme.primary

    Column {
        if (isUserSeeking) {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) {
                GlassPill {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(Formatters.formatDurationSeconds(displaySec), style = MaterialTheme.typography.labelMedium.copy(color = primaryColor, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
                        previewChapter?.let { Text(it, style = MaterialTheme.typography.labelSmall.copy(color = Color.White), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        if (sensitivityLabel != "Normal") Text(sensitivityLabel, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFF59E0B)))
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(Formatters.formatDurationSeconds(displaySec), style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontFeatureSettings = "tnum"))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(safeDuration) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                isUserSeeking = true
                                dragVerticalOffset = 0f
                                val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                                dragPreviewSec = (frac * safeDuration).toFloat()
                                onSeekFast(dragPreviewSec.toDouble())
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragVerticalOffset = (dragVerticalOffset + dragAmount.y).coerceIn(-220f, 20f)
                                val deltaFrac = (dragAmount.x / trackWidthPx) * speedFactor
                                dragPreviewSec = (dragPreviewSec + deltaFrac * safeDuration.toFloat()).coerceIn(0f, safeDuration.toFloat())
                                onSeekFast(dragPreviewSec.toDouble())
                            },
                            onDragEnd = {
                                val target = dragPreviewSec.toDouble()
                                seekLockUntilMs = SystemClock.elapsedRealtime() + 450L
                                isUserSeeking = false
                                dragVerticalOffset = 0f
                                onSeekExact(target)
                            },
                            onDragCancel = {
                                isUserSeeking = false
                                dragVerticalOffset = 0f
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                    val cy = size.height / 2f
                    val trackH = 4.dp.toPx()
                    drawLine(Color(0x40FFFFFF), Offset(0f, cy), Offset(size.width, cy), strokeWidth = trackH, cap = StrokeCap.Round)
                    val thumbX = (size.width * displayFraction).coerceIn(0f, size.width)
                    drawLine(primaryColor, Offset(0f, cy), Offset(thumbX, cy), strokeWidth = trackH, cap = StrokeCap.Round)
                    // Chapter divider notches
                    if (chapters.size > 1 && durationSec > 5.0) {
                        for (ch in chapters) {
                            val frac = (ch.startSeconds / durationSec).toFloat()
                            if (frac in 0.02f..0.98f) {
                                val x = size.width * frac
                                drawLine(Color(0xEE0B0F19), Offset(x, cy - 4.5.dp.toPx()), Offset(x, cy + 4.5.dp.toPx()), strokeWidth = 2.dp.toPx())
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
                    drawCircle(Color.White, radius = if (isUserSeeking) 8.5.dp.toPx() else 6.5.dp.toPx(), center = Offset(thumbX, cy))
                    drawCircle(primaryColor, radius = if (isUserSeeking) 5.dp.toPx() else 3.5.dp.toPx(), center = Offset(thumbX, cy))
                }
            }
            Text(Formatters.formatDurationSeconds(durationSec), style = MaterialTheme.typography.labelMedium.copy(color = Color(0xC0FFFFFF), fontFeatureSettings = "tnum"))
        }
    }
}

@Composable
fun GlassPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier = modifier.clip(RoundedCornerShape(50)).background(FrostedPillBg).border(1.dp, FrostedPillBorder, RoundedCornerShape(50))) { content() }
}

@Composable
private fun CenterCircleButton(icon: ImageVector, desc: String, size: Int, iconSize: Int, primary: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color(0xB80B0F19))
            .border(if (primary) 2.dp else 1.dp, if (primary) accent.copy(alpha = 0.85f) else FrostedPillBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = Color.White, modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(19.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xE8FFFFFF), fontSize = 9.5.sp), maxLines = 1)
    }
}
