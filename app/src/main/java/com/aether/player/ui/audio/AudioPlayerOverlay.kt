package com.aether.player.ui.audio

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aether.player.core.util.Formatters
import com.aether.player.core.util.LrcParser
import com.aether.player.player.AudioPlayerUiState
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerSessionHolder
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurface
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun AudioMiniPlayerBar(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val queueState by AudioQueueManager.state.collectAsStateWithLifecycle()
    val isPlaying by PlayerSessionHolder.isPlaying.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val track = queueState.currentTrack ?: return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xF2121620))
            .border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .clickable { AudioQueueManager.expandFullPlayer() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.cleanTitle.ifBlank { track.title },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist.ifBlank { track.folderName },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(
            onClick = {
                scope.launch {
                    val engine = PlayerSessionHolder.getEngineOrNull()
                    if (engine != null) {
                        engine.togglePlayPause()
                        PlayerSessionHolder.updatePlaying(!isPlaying)
                    }
                }
            },
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                tint = Color.White,
            )
        }
        IconButton(
            onClick = { AudioQueueManager.playNext(context) },
            enabled = queueState.hasNext,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = "Next",
                tint = if (queueState.hasNext) Color.White else Color.White.copy(alpha = 0.35f),
            )
        }
    }
}

private enum class AudioDetailTab { ARTWORK, LYRICS, QUEUE }

@Composable
fun AudioPlayerOverlay(
    onGoHome: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val queueState by AudioQueueManager.state.collectAsStateWithLifecycle()
    val visible = queueState.isExpanded && queueState.currentTrack != null

    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
        modifier = modifier,
    ) {
        AudioPlayerFullScreen(
            queueState = queueState,
            onCollapse = { AudioQueueManager.collapseFullPlayer() },
            onGoHome = {
                AudioQueueManager.collapseFullPlayer()
                onGoHome()
            },
        )
    }
}

@Composable
private fun AudioPlayerFullScreen(
    queueState: AudioPlayerUiState,
    onCollapse: () -> Unit,
    onGoHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isPlaying by PlayerSessionHolder.isPlaying.collectAsStateWithLifecycle()
    val track = queueState.currentTrack ?: return

    var activeTab by remember { mutableStateOf(AudioDetailTab.ARTWORK) }
    var posSec by remember { mutableDoubleStateOf(0.0) }
    var durSec by remember { mutableDoubleStateOf((track.durationMs / 1000.0).coerceAtLeast(1.0)) }
    var isDragging by remember { mutableStateOf(false) }
    var dragPosSec by remember { mutableDoubleStateOf(0.0) }

    // Poll position gently only while full-screen audio UI is visible
    LaunchedEffect(track.mediaKey) {
        while (isActive) {
            val engine = PlayerSessionHolder.getEngineOrNull()
            if (engine != null && engine.isReady) {
                if (!isDragging) {
                    posSec = engine.getPositionSeconds().coerceAtLeast(0.0)
                }
                val d = engine.getDurationSeconds()
                if (d > 0.5) durSec = d
                PlayerSessionHolder.updatePlaying(!engine.getPaused())
            }
            delay(350L)
        }
    }

    val displayPosSec = if (isDragging) dragPosSec else posSec
    val activeLyricIdx = remember(queueState.lyrics, displayPosSec) {
        LrcParser.activeLineIndex(queueState.lyrics, (displayPosSec * 1000.0).toLong())
    }
    val lyricsListState = rememberLazyListState()
    LaunchedEffect(activeLyricIdx, activeTab) {
        if (activeTab == AudioDetailTab.LYRICS && activeLyricIdx >= 0) {
            lyricsListState.animateScrollToItem((activeLyricIdx - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0A1020), OledBlack, OledBlack),
                ),
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        // Top Bar with Collapse & dedicated Home button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCollapse) {
                Icon(Icons.Rounded.KeyboardArrowDown, "Collapse", tint = Color.White, modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "NOW PLAYING",
                    style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp),
                )
                Text(
                    track.folderName.ifBlank { "Music" },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onGoHome) {
                Icon(Icons.Rounded.Home, "Home", tint = Color.White)
            }
        }

        Spacer(Modifier.height(10.dp))

        // Tab switcher: Artwork / Synced Lyrics / Up Next Queue
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        ) {
            FilterChip(
                selected = activeTab == AudioDetailTab.ARTWORK,
                onClick = { activeTab = AudioDetailTab.ARTWORK },
                label = { Text("Player") },
            )
            FilterChip(
                selected = activeTab == AudioDetailTab.LYRICS,
                onClick = { activeTab = AudioDetailTab.LYRICS },
                leadingIcon = { Icon(Icons.Rounded.Lyrics, null, modifier = Modifier.size(16.dp)) },
                label = { Text(if (queueState.lyrics.isNotEmpty()) "Lyrics" else "No .lrc") },
            )
            FilterChip(
                selected = activeTab == AudioDetailTab.QUEUE,
                onClick = { activeTab = AudioDetailTab.QUEUE },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, modifier = Modifier.size(16.dp)) },
                label = { Text("Queue (${queueState.queue.size})") },
            )
        }

        Spacer(Modifier.height(14.dp))

        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (activeTab) {
                AudioDetailTab.ARTWORK -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(28.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.24f),
                                        Color(0xFF1A1432),
                                        OledSurfaceHigh,
                                    ),
                                ),
                            )
                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(28.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(92.dp),
                        )
                    }
                }
                AudioDetailTab.LYRICS -> {
                    if (queueState.lyrics.isEmpty()) {
                        Text(
                            "No synced .lrc file found next to this track.\nPlace a matching .lrc file in the same folder for live lyrics.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp),
                        )
                    } else {
                        LazyColumn(
                            state = lyricsListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(queueState.lyrics) { index, line ->
                                val isCurrent = index == activeLyricIdx
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = if (isCurrent) 20.sp else 16.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f),
                                    ),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            scope.launch {
                                                PlayerSessionHolder.getEngineOrNull()?.seekAbsolute(line.timestampMs / 1000.0)
                                            }
                                        }
                                        .padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
                AudioDetailTab.QUEUE -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        itemsIndexed(queueState.queue, key = { idx, item -> "${idx}_${item.mediaKey}" }) { index, item ->
                            val isCurrent = index == queueState.currentIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else OledSurfaceContainer)
                                    .border(
                                        0.5.dp,
                                        if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else OledBorder,
                                        RoundedCornerShape(12.dp),
                                    )
                                    .clickable { AudioQueueManager.playAt(context, index) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        item.cleanTitle.ifBlank { item.title },
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White,
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        item.artist.ifBlank { item.formattedDuration },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.6f),
                                        maxLines = 1,
                                    )
                                }
                                IconButton(
                                    onClick = { AudioQueueManager.moveUp(index) },
                                    enabled = index > 0,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, "Move up", modifier = Modifier.size(16.dp), tint = if (index > 0) Color.White else Color.White.copy(alpha = 0.25f))
                                }
                                IconButton(
                                    onClick = { AudioQueueManager.moveDown(index) },
                                    enabled = index < queueState.queue.lastIndex,
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, "Move down", modifier = Modifier.size(16.dp), tint = if (index < queueState.queue.lastIndex) Color.White else Color.White.copy(alpha = 0.25f))
                                }
                                IconButton(
                                    onClick = { AudioQueueManager.removeAt(index) },
                                    modifier = Modifier.size(30.dp),
                                ) {
                                    Icon(Icons.Rounded.Close, "Remove", modifier = Modifier.size(16.dp), tint = Color.White.copy(alpha = 0.65f))
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Track metadata
        Text(
            track.cleanTitle.ifBlank { track.title },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            listOfNotNull(
                track.artist.takeIf { it.isNotBlank() },
                track.extension.takeIf { it.isNotBlank() },
            ).joinToString(" · ").ifBlank { "Local Audio" },
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
        )

        Spacer(Modifier.height(12.dp))

        // Seekbar
        Slider(
            value = displayPosSec.toFloat().coerceIn(0f, durSec.toFloat()),
            onValueChange = {
                isDragging = true
                dragPosSec = it.toDouble()
            },
            onValueChangeFinished = {
                val target = dragPosSec
                isDragging = false
                posSec = target
                scope.launch {
                    PlayerSessionHolder.getEngineOrNull()?.seekAbsolute(target)
                }
            },
            valueRange = 0f..durSec.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Formatters.formatDurationMs((displayPosSec * 1000).toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
            Text(Formatters.formatDurationMs((durSec * 1000).toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
        }

        Spacer(Modifier.height(10.dp))

        // Transport controls
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { AudioQueueManager.playPrevious(context) },
                enabled = queueState.hasPrevious,
                modifier = Modifier.size(54.dp),
            ) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    "Previous",
                    tint = if (queueState.hasPrevious) Color.White else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(34.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable {
                        scope.launch {
                            val engine = PlayerSessionHolder.getEngineOrNull() ?: return@launch
                            engine.togglePlayPause()
                            PlayerSessionHolder.updatePlaying(!isPlaying)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = OledSurface,
                    modifier = Modifier.size(38.dp),
                )
            }
            IconButton(
                onClick = { AudioQueueManager.playNext(context) },
                enabled = queueState.hasNext,
                modifier = Modifier.size(54.dp),
            ) {
                Icon(
                    Icons.Rounded.SkipNext,
                    "Next",
                    tint = if (queueState.hasNext) Color.White else Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.size(34.dp),
                )
            }
        }
    }
}
