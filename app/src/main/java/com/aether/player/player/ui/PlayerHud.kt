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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.aether.player.core.model.ChapterInfo
import com.aether.player.core.model.TrackInfo
import com.aether.player.core.util.Formatters
import com.aether.player.player.PlayerSheet
import com.aether.player.player.PlayerUiState
import com.aether.player.ui.theme.OledSurfaceContainer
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
    onOpenSheet: (PlayerSheet) -> Unit,
    onCloseSheet: () -> Unit,
    onSelectAudio: (Int?) -> Unit,
    onSelectSub: (Int?) -> Unit,
    onCycleAspect: () -> Unit,
    onToggleOrientation: () -> Unit,
) {
    // Center buffering spinner (independent of HUD visibility)
    if (state.isBuffering) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 3.dp,
            )
        }
    }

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
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            // --- Top Floating Pill Bar ---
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
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                            )
                        }
                        Text(
                            text = state.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                color = Color.White,
                                fontSize = 14.5.sp,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Live Mini Decoder & Frame-Rate Pill (e.g. HW • 24fps)
                GlassPill {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        val isHw = state.hwdecLabel.startsWith("mediacodec")
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isHw) MaterialTheme.colorScheme.primary else Color(0xFFFFB74D),
                                ),
                        )
                        Text(
                            text = state.decoderBadge,
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            // --- Center Transport Controls ---
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                TransportButton(
                    icon = Icons.Rounded.Replay10,
                    contentDescription = "Back 10 seconds",
                    size = 50,
                    iconSize = 28,
                    onClick = { onSeekBy(-10.0) },
                )
                TransportButton(
                    icon = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (state.isPaused) "Play" else "Pause",
                    size = 68,
                    iconSize = 38,
                    accent = true,
                    onClick = onTogglePlayPause,
                )
                TransportButton(
                    icon = Icons.Rounded.Forward10,
                    contentDescription = "Forward 10 seconds",
                    size = 50,
                    iconSize = 28,
                    onClick = { onSeekBy(10.0) },
                )
            }

            // --- Bottom Scrubber + Control Pills ---
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GlassPill(modifier = Modifier.fillMaxWidth()) {
                    // Isolated leaf composable: ticks never recompose outer HUD
                    ChapterAwareSeekBar(
                        positionFlow = positionFlow,
                        durationSec = state.durationSec,
                        chapters = state.chapters,
                        onSeekTo = onSeekTo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassPill {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            HudActionChip(
                                icon = Icons.Rounded.Audiotrack,
                                label = "Audio",
                                onClick = { onOpenSheet(PlayerSheet.AUDIO) },
                            )
                            HudActionChip(
                                icon = Icons.Rounded.Subtitles,
                                label = "Sub",
                                onClick = { onOpenSheet(PlayerSheet.SUBTITLE) },
                            )
                            if (state.chapters.isNotEmpty()) {
                                HudActionChip(
                                    icon = Icons.AutoMirrored.Rounded.List,
                                    label = "Chapters",
                                    onClick = { onOpenSheet(PlayerSheet.CHAPTERS) },
                                )
                            }
                        }
                    }

                    GlassPill {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            HudActionChip(
                                icon = Icons.Rounded.AspectRatio,
                                label = state.aspectMode.label,
                                onClick = onCycleAspect,
                            )
                            IconButton(
                                onClick = onToggleOrientation,
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ScreenRotation,
                                    contentDescription = "Rotate screen",
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // --- Modal Bottom Sheets for Tracks & Chapters ---
    when (state.activeSheet) {
        PlayerSheet.AUDIO -> TrackPickerSheet(
            title = "Audio Track",
            tracks = state.audioTracks,
            noneLabel = "Disable Audio",
            onSelect = onSelectAudio,
            onDismiss = onCloseSheet,
        )

        PlayerSheet.SUBTITLE -> TrackPickerSheet(
            title = "Subtitle Track",
            tracks = state.subtitleTracks,
            noneLabel = "Off",
            onSelect = onSelectSub,
            onDismiss = onCloseSheet,
        )

        PlayerSheet.CHAPTERS -> ChapterPickerSheet(
            chapters = state.chapters,
            onSelectChapter = { chapter ->
                onSeekTo(chapter.startSeconds)
                onCloseSheet()
            },
            onDismiss = onCloseSheet,
        )

        null -> Unit
    }
}

/**
 * Leaf composable that collects [positionFlow] locally so playback clock ticks
 * do NOT trigger recomposition of the player surface or surrounding HUD pills.
 */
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

    val displayFraction = if (isDragging) {
        dragFraction
    } else {
        (livePosSec / safeDuration).toFloat().coerceIn(0f, 1f)
    }
    val displaySec = if (isDragging) dragFraction * safeDuration else livePosSec
    val primaryColor = MaterialTheme.colorScheme.primary

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = Formatters.formatDurationSeconds(displaySec),
            style = MaterialTheme.typography.labelMedium.copy(
                color = Color.White,
                fontFeatureSettings = "tnum",
            ),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            contentAlignment = Alignment.Center,
        ) {
            Slider(
                value = displayFraction,
                onValueChange = { value ->
                    isDragging = true
                    dragFraction = value
                },
                onValueChangeFinished = {
                    val target = dragFraction * safeDuration
                    isDragging = false
                    onSeekTo(target)
                },
                colors = SliderDefaults.colors(
                    thumbColor = primaryColor,
                    activeTrackColor = primaryColor,
                    inactiveTrackColor = Color(0x44FFFFFF),
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            // Render MKV chapter tick marks overlaid on the track
            if (chapters.isNotEmpty() && durationSec > 0.0) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .padding(horizontal = 10.dp),
                ) {
                    chapters.forEach { chapter ->
                        val frac = (chapter.startSeconds / durationSec).toFloat().coerceIn(0f, 1f)
                        if (frac > 0.01f && frac < 0.99f) {
                            val x = size.width * frac
                            drawLine(
                                color = Color(0xEEFFFFFF),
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
            style = MaterialTheme.typography.labelMedium.copy(
                color = Color(0xFFC8D1DE),
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
private fun GlassPill(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(GlassFill)
            .border(0.75.dp, GlassBorder, RoundedCornerShape(50)),
    ) {
        content()
    }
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
            .background(
                if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else GlassFill,
            )
            .border(
                width = if (accent) 1.25.dp else 0.75.dp,
                color = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else GlassBorder,
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize.dp),
        )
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
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(color = Color.White),
            maxLines = 1,
        )
    }
}

@Composable
private fun TrackPickerSheet(
    title: String,
    tracks: List<TrackInfo>,
    noneLabel: String,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OledSurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn {
                item {
                    val noneSelected = tracks.none { it.isSelected }
                    SheetOptionRow(
                        label = noneLabel,
                        selected = noneSelected,
                        onClick = { onSelect(null) },
                    )
                }
                items(tracks, key = { "${it.type}_${it.id}" }) { track ->
                    SheetOptionRow(
                        label = track.displayLabel,
                        selected = track.isSelected,
                        onClick = { onSelect(track.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChapterPickerSheet(
    chapters: List<ChapterInfo>,
    onSelectChapter: (ChapterInfo) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = OledSurfaceContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp),
        ) {
            Text(
                text = "Chapters",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn {
                items(chapters, key = { it.index }) { chapter ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChapter(chapter) }
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = Formatters.formatDurationSeconds(chapter.startSeconds),
                            style = MaterialTheme.typography.labelMedium.copy(
                                color = MaterialTheme.colorScheme.primary,
                                fontFeatureSettings = "tnum",
                            ),
                            modifier = Modifier.width(64.dp),
                        )
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
            ),
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
