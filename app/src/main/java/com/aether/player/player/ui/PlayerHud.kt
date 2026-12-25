package com.aether.player.player.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.model.AudioDspPreset
import com.aether.player.core.model.AudioEqState
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.OnlineSubtitleResult
import com.aether.player.core.model.ScreenLockMode
import com.aether.player.core.model.UpscalePreset
import com.aether.player.core.model.UpscaleStrength
import com.aether.player.core.model.VideoEqState
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import kotlinx.coroutines.flow.StateFlow

// Signature Thick-Bar Frosted Pill Palette (#B80B101B + 1dp white-12% hairline border)
private val FrostedPillBg = Color(0xB80B101B)
private val FrostedPillBorder = Color(0x1FFFFFFF)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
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
    onPrevVideo: () -> Unit = {},
    onNextVideo: () -> Unit = {},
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
    onUpdateSubStyle: (Int, Int, Float, String, Boolean) -> Unit,
    onSelectSubFont: (String) -> Unit = {},
    onToggleSubAssOverride: (Boolean) -> Unit = {},
    onSetPreferredSubLang: (String) -> Unit,
    onSearchOnlineSubs: (String, String, String, String) -> Unit,
    onDownloadOnlineSub: (OnlineSubtitleResult) -> Unit,
    onSelectUpscalePreset: (UpscalePreset) -> Unit,
    onSelectUpscaleStrength: (UpscaleStrength) -> Unit = {},
    onJumpToChapter: (ChapterInfo) -> Unit = { ch -> onSeekTo(ch.startSeconds) },
    onSeekDragStateChanged: (Boolean) -> Unit = {},
    scrubPreviewBitmapFlow: StateFlow<android.graphics.Bitmap?>? = null,
    onRequestScrubPreview: (Double) -> Unit = {},
    onGenerateSmartChapters: () -> Unit = {},
    onSplitChapterMinutes: (Int) -> Unit = {},
    onSplitChapterParts: (Int) -> Unit = {},
    onToggleCompareBypass: () -> Unit,
    onSetCompareBypass: (Boolean) -> Unit = {},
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
        Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout)).padding(top = 18.dp), contentAlignment = Alignment.TopCenter) {
            GlassPill {
                Row(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${state.settings.holdSpeed}x", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold))
                    Icon(Icons.Rounded.FastForward, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }

    AnimatedVisibility(
        visible = state.skipChapterPrompt != null && state.screenLockMode == ScreenLockMode.NONE,
        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.skipChapterPrompt?.let { chapter ->
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(end = 18.dp, bottom = 148.dp), contentAlignment = Alignment.BottomEnd) {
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

    AnimatedVisibility(
        visible = state.upNextVideo != null && state.screenLockMode == ScreenLockMode.NONE,
        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        state.upNextVideo?.let { next ->
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding().padding(18.dp), contentAlignment = Alignment.BottomEnd) {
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
        AnimatedVisibility(
            visible = state.isHudVisible,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        ) {
            Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout)).padding(horizontal = 24.dp, vertical = 20.dp), contentAlignment = Alignment.TopStart) {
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

    val haptic = LocalHapticFeedback.current
    val slideOffsetPx = with(LocalDensity.current) { 8.dp.roundToPx() }

    AnimatedVisibility(
        visible = state.isHudVisible,
        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(200, easing = FastOutSlowInEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Soft readability scrims so white icons and text stay crisp over bright HDR / daylight scenes
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.45f to Color.Black.copy(alpha = 0.30f),
                            1.0f to Color.Black.copy(alpha = 0.65f),
                        ),
                    ),
            )

            // --- CENTER TRANSPORT CONTROLS: Dedicated full-screen center Box so mathematically centered ---
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    CenterCircleButton(Icons.Rounded.SkipPrevious, "Previous Video", 46, 22, primary = false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPrevVideo()
                    }
                    CenterCircleButton(Icons.Rounded.Replay10, "Back", 54, 26, primary = false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekBy(-state.settings.doubleTapSeekSec.toDouble())
                    }
                    CenterCircleButton(
                        icon = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        desc = if (state.isPaused) "Play" else "Pause",
                        size = 72,
                        iconSize = 38,
                        primary = true,
                        onClick = onTogglePlayPause,
                    )
                    CenterCircleButton(Icons.Rounded.Forward10, "Forward", 54, 26, primary = false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSeekBy(state.settings.doubleTapSeekSec.toDouble())
                    }
                    CenterCircleButton(Icons.Rounded.SkipNext, "Next Video", 46, 22, primary = false) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNextVideo()
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout))
                    .navigationBarsPadding()
                    .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 10.dp),
            ) {
                // --- TOP ROW: Three Separated Frosted Pills ---
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .animateEnterExit(
                            enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { -slideOffsetPx },
                            exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -slideOffsetPx },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Pill 1: [← | Home | Clean Title]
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
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(start = 4.dp).basicMarquee(),
                            )
                        }
                    }

                    // Pill 2: [• HW • 24fps] — hidden during startup until hwdec-current settles (no SW flash)
                    AnimatedVisibility(
                        visible = state.isAudioOnly || (!state.isLoading && state.decoderBadge.isNotEmpty()),
                        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
                    ) {
                        GlassPill(modifier = Modifier.clickable { onOpenSheet(PlayerSheet.INFO) }) {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                val isHw = state.hwdecLabel.startsWith("mediacodec")
                                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFF59E0B)))
                                Text(state.decoderBadge, style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontSize = 10.5.sp), maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    // Pill 3: [Headphones (BgPlay) | PiP | Lock]
                    GlassPill {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val bgArmed = state.autoBgForSession || state.isManualBgPlayArmed
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (bgArmed) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else Color.Transparent)
                                    .border(if (bgArmed) 1.dp else 0.dp, if (bgArmed) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else Color.Transparent, CircleShape)
                                    .combinedClickable(onClick = onEnterBackgroundPlay, onLongClick = onLongPressBackgroundPlay),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Rounded.Headphones,
                                    "Background Play",
                                    tint = if (bgArmed) MaterialTheme.colorScheme.primary else Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                                if (bgArmed) {
                                    Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = (-5).dp, y = 5.dp).size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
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

                // --- BOTTOM DOCK: Thick Capsule Seekbar Pill + Balanced Bottom Action Pills ---
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .animateEnterExit(
                            enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { slideOffsetPx },
                            exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { slideOffsetPx },
                        ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // SIGNATURE THICK-BAR FROSTED CAPSULE SEEKBAR (28dp corners, 13dp track, 4x24dp glowing cyan indicator)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .background(FrostedPillBg)
                            .border(1.dp, FrostedPillBorder, RoundedCornerShape(28.dp))
                            .padding(horizontal = 16.dp, vertical = 7.dp),
                    ) {
                        ThickCapsuleSeekBar(
                            positionFlow = positionFlow,
                            uiPositionSec = state.currentPositionSec,
                            seekJumpSeq = state.seekJumpSeq,
                            durationSec = state.durationSec,
                            chapters = state.chapters,
                            scrubPreviewBitmapFlow = scrubPreviewBitmapFlow,
                            onRequestScrubPreview = onRequestScrubPreview,
                            onDragStateChanged = onSeekDragStateChanged,
                            onSeekFast = onSeekFast,
                            onSeekExact = onSeekTo,
                        )
                    }

                    // BOTTOM ACTION ROW: Compact wrapContentWidth pills with balanced SpaceBetween spacing (no empty black gaps)
                    val hasChapters = state.chapters.isNotEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .wrapContentWidth(Alignment.Start)
                                .clip(RoundedCornerShape(26.dp))
                                .background(FrostedPillBg)
                                .border(1.dp, FrostedPillBorder, RoundedCornerShape(26.dp)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ActionButton(Icons.Rounded.Audiotrack, "Audio") { onOpenSheet(PlayerSheet.AUDIO) }
                                ActionButton(Icons.Rounded.Subtitles, "Sub") { onOpenSheet(PlayerSheet.SUBTITLE) }
                                ActionButton(Icons.Rounded.AutoAwesome, "Video") { onOpenSheet(PlayerSheet.VIDEO) }
                                if (!hasChapters) {
                                    ActionButton(Icons.AutoMirrored.Rounded.List, "Ch") { onOpenSheet(PlayerSheet.CHAPTERS) }
                                }
                                ActionButton(Icons.Rounded.Speed, state.speedLabel) { onOpenSheet(PlayerSheet.SPEED) }
                                ActionButton(Icons.Rounded.MoreHoriz, "Tools") { onOpenSheet(PlayerSheet.TOOLS) }
                            }
                        }

                        if (hasChapters) {
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 8.dp)
                                    .wrapContentWidth()
                                    .clip(RoundedCornerShape(26.dp))
                                    .background(FrostedPillBg)
                                    .border(1.dp, FrostedPillBorder, RoundedCornerShape(26.dp)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val currentChapterPos = state.currentChapterIndex.coerceAtLeast(0)
                                    val isAtFirstChapterStart = currentChapterPos <= 0 && state.currentPositionSec <= 3.0
                                    val isAtLastChapter = currentChapterPos >= state.chapters.lastIndex
                                    if (state.chapters.size > 1) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onPrevChapter()
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.SkipPrevious,
                                                "Previous Chapter",
                                                tint = Color.White.copy(alpha = if (isAtFirstChapterStart) 0.35f else 1f),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                        Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0x28FFFFFF)))
                                    }
                                    val chapterNumber = currentChapterPos + 1
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onOpenSheet(PlayerSheet.CHAPTERS) }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "Ch $chapterNumber",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                color = MaterialTheme.colorScheme.primary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                    if (state.chapters.size > 1) {
                                        Box(modifier = Modifier.width(1.dp).height(20.dp).background(Color(0x28FFFFFF)))
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .clickable {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onNextChapter()
                                                },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                Icons.Rounded.SkipNext,
                                                "Next Chapter",
                                                tint = Color.White.copy(alpha = if (isAtLastChapter) 0.35f else 1f),
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .wrapContentWidth()
                                .clip(RoundedCornerShape(26.dp))
                                .background(FrostedPillBg)
                                .border(1.dp, FrostedPillBorder, RoundedCornerShape(26.dp)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ActionButton(Icons.Rounded.AspectRatio, state.aspectMode.label, onCycleAspect)
                                ActionButton(Icons.Rounded.ScreenRotation, "Rotate", onToggleOrientation)
                            }
                        }
                    }
                }
            }
        }
    }

    // Transient chapter/status feedback pill positioned cleanly just below the top bar
    AnimatedVisibility(
        visible = state.toastMessage != null,
        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
                .padding(top = 66.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            state.toastMessage?.let { msg ->
                GlassPill {
                    Text(
                        msg,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }

    when (state.activeSheet) {
        PlayerSheet.AUDIO -> AudioSuiteSheet(state, onSelectAudio, onSelectDspPreset, onAudioDelayChange, onSaveBtProfile, onUpdateAudioEq, onSaveCustomEq, onBoostVolumeChange, onCloseSheet)
        PlayerSheet.SUBTITLE -> SubtitleSuiteSheet(
            state = state,
            onSelectPrimary = onSelectSub,
            onSelectSecondary = onSelectSecondarySub,
            onLoadDiscoveredSub = onLoadDiscoveredSub,
            onSubDelayChange = onSubDelayChange,
            onPickExternalSub = onPickExternalSub,
            onUpdateStyle = onUpdateSubStyle,
            onSelectSubFont = onSelectSubFont,
            onToggleSubAssOverride = onToggleSubAssOverride,
            onSetPreferredLang = onSetPreferredSubLang,
            onSearchOnline = onSearchOnlineSubs,
            onDownloadOnline = onDownloadOnlineSub,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.VIDEO -> VideoUpscaleSheet(state, onSelectUpscalePreset, onSelectUpscaleStrength, onToggleCompareBypass, onSetCompareBypass, onToggleDeband, onUpdateVideoEq, onCloseSheet)
        PlayerSheet.SPEED -> SpeedSheet(state.speed, onSetSpeed, onCloseSheet)
        PlayerSheet.QUEUE -> VideoQueueSheet(state.mediaKey, { v -> onPlayQueueVideo(v) }, onCloseSheet)
        PlayerSheet.INFO -> VideoInfoSheet(state.videoInfo, onCloseSheet)
        PlayerSheet.TOOLS -> ToolsSheet(
            state, onSetSpeed, onAddBookmark, onFrameBack, onFrameForward, onScreenshot, onToggleAbLoop,
            { onOpenSheet(PlayerSheet.SLEEP_TIMER) }, { onOpenSheet(PlayerSheet.INFO) }, onSetLockMode, onResetZoom,
            onJumpToChapter = onJumpToChapter,
            onGenerateSmartChapters = onGenerateSmartChapters,
            onSplitIntervalMinutes = onSplitChapterMinutes,
            onSplitParts = onSplitChapterParts,
            onDismiss = onCloseSheet,
        )
        PlayerSheet.SLEEP_TIMER -> SleepTimerSheet(state, onSetSleepMinutes, onToggleSleepEnd, onCloseSheet)
        PlayerSheet.CHAPTERS -> ChapterAndBookmarksSheet(state.chapters, state.currentChapterIndex, state.bookmarks, { ch -> onJumpToChapter(ch); onCloseSheet() }, onPrevChapter, onNextChapter, { bm -> onSeekTo(bm.timestampMs / 1000.0); onCloseSheet() }, onAddBookmark, onDeleteBookmark, onCloseSheet)
        null -> Unit
    }
}

/**
 * Signature Thick-Bar Capsule Seekbar:
 * - `13dp` tall rounded track with glowing `4dp × 24dp` vertical cyan scrub bar indicator.
 * - Clean chapter ticks ONLY when `chapters.size > 1` (zero stray dots when absent).
 * - Decoupled drag-lock (`isUserSeeking` + 450 ms settle lock) so dragging NEVER snaps back.
 * - Vertical slide-up fine scrubbing (`Normal` → `0.5x` → `0.25x`).
 */
@Composable
private fun ThickCapsuleSeekBar(
    positionFlow: StateFlow<Double>,
    uiPositionSec: Double,
    seekJumpSeq: Long,
    durationSec: Double,
    chapters: List<ChapterInfo>,
    scrubPreviewBitmapFlow: StateFlow<android.graphics.Bitmap?>? = null,
    onRequestScrubPreview: (Double) -> Unit = {},
    onDragStateChanged: (Boolean) -> Unit,
    onSeekFast: (Double) -> Unit,
    onSeekExact: (Double) -> Unit,
) {
    val livePosSec by positionFlow.collectAsStateWithLifecycle()
    val previewBmp = scrubPreviewBitmapFlow?.collectAsStateWithLifecycle()?.value
    val haptic = LocalHapticFeedback.current
    val safeDuration = durationSec.coerceAtLeast(1.0)
    var isUserSeeking by remember { mutableStateOf(false) }
    var dragPreviewSec by remember { mutableFloatStateOf(0f) }
    var seekLockUntilMs by remember { mutableLongStateOf(0L) }
    var dragVerticalOffset by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var lastSnappedChapterIdx by remember { mutableIntStateOf(-1) }

    // Programmatic chapter jumps / skips always override any stale settle lock immediately
    LaunchedEffect(seekJumpSeq) {
        if (seekJumpSeq > 0L) {
            seekLockUntilMs = 0L
            isUserSeeking = false
            onDragStateChanged(false)
            dragPreviewSec = uiPositionSec.toFloat()
        }
    }

    val (sensitivityLabel, speedFactor) = when {
        dragVerticalOffset < -130f -> "Fine 0.25x" to 0.25f
        dragVerticalOffset < -55f -> "Slow 0.5x" to 0.50f
        else -> "Normal" to 1.0f
    }

    val syncedPosSec = if (livePosSec > 0.0 || uiPositionSec <= 0.0) livePosSec else uiPositionSec
    val isLocked = isUserSeeking || SystemClock.elapsedRealtime() < seekLockUntilMs
    val displaySec = if (isLocked) dragPreviewSec.toDouble() else syncedPosSec
    val displayFraction = (displaySec / safeDuration).toFloat().coerceIn(0f, 1f)
    val previewChapter = remember(chapters, displaySec) {
        if (chapters.size > 1) chapters.lastOrNull { it.startSeconds <= displaySec }?.title else null
    }
    val primaryColor = MaterialTheme.colorScheme.primary

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AnimatedVisibility(
            visible = isUserSeeking,
            enter = fadeIn(tween(120, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(150, easing = FastOutSlowInEasing)),
        ) {
            val density = LocalDensity.current
            val cardWidthPx = with(density) { 148.dp.toPx() }
            val thumbOffsetX = ((trackWidthPx * displayFraction) - cardWidthPx / 2f)
                .coerceIn(0f, (trackWidthPx - cardWidthPx).coerceAtLeast(0f))
            val thumbOffsetDp = with(density) { thumbOffsetX.toDp() }
            Box(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .offset(x = thumbOffsetDp)
                        .width(148.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xE608080F))
                        .border(1.dp, primaryColor.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (previewBmp != null && !previewBmp.isRecycled) {
                        androidx.compose.foundation.Image(
                            bitmap = previewBmp.asImageBitmap(),
                            contentDescription = "Scrub Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(78.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                    }
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            Formatters.formatDurationSeconds(displaySec),
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = primaryColor,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                        if (sensitivityLabel != "Normal") {
                            Text(
                                sensitivityLabel,
                                style = MaterialTheme.typography.labelSmall.copy(color = Color(0xFFF59E0B)),
                            )
                        }
                    }
                    previewChapter?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelSmall.copy(color = Color.White),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                Formatters.formatDurationSeconds(displaySec),
                style = MaterialTheme.typography.labelMedium.copy(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(safeDuration, chapters) {
                        detectTapGestures { offset ->
                            val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            val target = (frac * safeDuration)
                            if (chapters.size > 1 && chapters.any { abs(it.startSeconds - target) <= safeDuration * 0.015 }) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            dragPreviewSec = target.toFloat()
                            seekLockUntilMs = SystemClock.elapsedRealtime() + 450L
                            onSeekExact(target)
                        }
                    }
                    .pointerInput(safeDuration, chapters) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                isUserSeeking = true
                                onDragStateChanged(true)
                                dragVerticalOffset = 0f
                                lastSnappedChapterIdx = -1
                                val frac = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                                dragPreviewSec = (frac * safeDuration).toFloat()
                                onRequestScrubPreview(dragPreviewSec.toDouble())
                                onSeekFast(dragPreviewSec.toDouble())
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragVerticalOffset = (dragVerticalOffset + dragAmount.y).coerceIn(-220f, 20f)
                                val deltaFrac = (dragAmount.x / trackWidthPx) * speedFactor
                                val rawSec = (dragPreviewSec + deltaFrac * safeDuration.toFloat()).coerceIn(0f, safeDuration.toFloat())
                                // Subtle magnetic snap + haptic tick when dragging across chapter markers
                                val snapWindow = safeDuration * 0.012
                                val nearbyCh = if (chapters.size > 1) {
                                    chapters.firstOrNull { abs(it.startSeconds - rawSec) <= snapWindow }
                                } else null
                                if (nearbyCh != null && nearbyCh.index != lastSnappedChapterIdx) {
                                    lastSnappedChapterIdx = nearbyCh.index
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    dragPreviewSec = nearbyCh.startSeconds.toFloat()
                                } else {
                                    if (nearbyCh == null) lastSnappedChapterIdx = -1
                                    dragPreviewSec = rawSec
                                }
                                onRequestScrubPreview(dragPreviewSec.toDouble())
                                onSeekFast(dragPreviewSec.toDouble())
                            },
                            onDragEnd = {
                                val target = dragPreviewSec.toDouble()
                                seekLockUntilMs = SystemClock.elapsedRealtime() + 450L
                                isUserSeeking = false
                                onDragStateChanged(false)
                                dragVerticalOffset = 0f
                                lastSnappedChapterIdx = -1
                                onSeekExact(target)
                            },
                            onDragCancel = {
                                isUserSeeking = false
                                onDragStateChanged(false)
                                dragVerticalOffset = 0f
                                lastSnappedChapterIdx = -1
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
                    val trackH = 13.dp.toPx()
                    val trackTop = (size.height - trackH) / 2f
                    val radius = CornerRadius(trackH / 2f, trackH / 2f)

                    // Background thick rounded track
                    drawRoundRect(
                        color = Color(0x36FFFFFF),
                        topLeft = Offset(0f, trackTop),
                        size = Size(size.width, trackH),
                        cornerRadius = radius,
                    )

                    // Played filled bar
                    val fillW = (size.width * displayFraction).coerceIn(0f, size.width)
                    if (fillW > 0f) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(listOf(primaryColor.copy(alpha = 0.78f), primaryColor)),
                            topLeft = Offset(0f, trackTop),
                            size = Size(fillW, trackH),
                            cornerRadius = radius,
                        )
                    }

                    // Chapter tick marks ONLY when embedded chapters actually exist (>1)
                    if (chapters.size > 1 && durationSec > 5.0) {
                        for (ch in chapters) {
                            val frac = (ch.startSeconds / durationSec).toFloat()
                            if (frac in 0.02f..0.98f) {
                                val x = size.width * frac
                                drawLine(
                                    color = Color(0xD80B101B),
                                    start = Offset(x, trackTop + 1.5.dp.toPx()),
                                    end = Offset(x, trackTop + trackH - 1.5.dp.toPx()),
                                    strokeWidth = 2.dp.toPx(),
                                )
                            }
                        }
                    }

                    // Glowing vertical pill scrub indicator (4dp × 24dp cyan bar with soft outer glow)
                    val indicatorW = 4.5.dp.toPx()
                    val indicatorH = 24.dp.toPx()
                    val indicatorX = fillW.coerceIn(indicatorW / 2f, size.width - indicatorW / 2f)
                    val indicatorTop = (size.height - indicatorH) / 2f
                    // Soft cyan glow halo
                    drawRoundRect(
                        color = primaryColor.copy(alpha = if (isUserSeeking) 0.45f else 0.28f),
                        topLeft = Offset(indicatorX - indicatorW * 1.1f, indicatorTop - 2.dp.toPx()),
                        size = Size(indicatorW * 2.2f, indicatorH + 4.dp.toPx()),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                    // Crisp vertical bar indicator
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(indicatorX - indicatorW / 2f, indicatorTop),
                        size = Size(indicatorW, indicatorH),
                        cornerRadius = CornerRadius(indicatorW / 2f, indicatorW / 2f),
                    )
                }
            }
            Text(
                Formatters.formatDurationSeconds(durationSec),
                style = MaterialTheme.typography.labelMedium.copy(color = Color(0xC8FFFFFF), fontSize = 12.sp, fontFeatureSettings = "tnum"),
                maxLines = 1,
                softWrap = false,
            )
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
            .background(Color.Black.copy(alpha = 0.32f))
            .border(
                if (primary) 2.dp else 1.dp,
                if (primary) accent.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.14f),
                CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, desc, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(iconSize.dp))
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size(19.dp))
        Text(label, style = MaterialTheme.typography.labelSmall.copy(color = Color(0xECFFFFFF), fontSize = 9.5.sp), maxLines = 1, softWrap = false)
    }
}
