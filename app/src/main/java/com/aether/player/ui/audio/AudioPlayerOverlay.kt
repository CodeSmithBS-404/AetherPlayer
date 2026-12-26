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
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import com.aether.player.AetherApplication
import com.aether.player.core.model.QueueRepeatMode
import com.aether.player.core.util.Formatters
import com.aether.player.core.util.LrcParser
import com.aether.player.player.AetherEngineHost
import com.aether.player.player.AetherPlaybackEngine
import com.aether.player.player.AudioPlayerUiState
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerActivity
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurface
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Persistent Docked Mini-Player Bar bound directly to [AetherEngineHost.mediaSnapshot]
 * (single source of truth for **BOTH** Audio and Background Video playback).
 * Tapping expands immediately back into the active full-screen Audio or Video Player.
 */
@Composable
fun AudioMiniPlayerBar(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()
    val queueState by AudioQueueManager.state.collectAsStateWithLifecycle()
    val snap by AetherEngineHost.mediaSnapshot.collectAsStateWithLifecycle()
    val legacyPlaying by AetherPlaybackEngine.isPlaying.collectAsStateWithLifecycle()
    val legacyAudioOnly by AetherPlaybackEngine.isAudioOnly.collectAsStateWithLifecycle()
    val legacyBgMode by AetherPlaybackEngine.isBackgroundMode.collectAsStateWithLifecycle()
    val legacyTitle by AetherPlaybackEngine.activeTitle.collectAsStateWithLifecycle()
    val legacyMediaKey by AetherPlaybackEngine.activeMediaKey.collectAsStateWithLifecycle()
    val legacyUri by AetherPlaybackEngine.activeUri.collectAsStateWithLifecycle()
    val legacyThumbUri by AetherPlaybackEngine.activeThumbUri.collectAsStateWithLifecycle()
    val legacyVault by AetherPlaybackEngine.isActiveVault.collectAsStateWithLifecycle()

    val isActive = snap.isActive || (legacyBgMode && legacyMediaKey.isNotBlank()) || queueState.currentTrack != null
    if (!isActive) return

    val isPlaying = if (snap.isActive) snap.isPlaying else legacyPlaying
    val isAudioOnly = if (snap.isActive) snap.isAudioOnly else legacyAudioOnly
    val isVideoBgActive = !isAudioOnly
    val mediaKey = snap.mediaKey.ifBlank { legacyMediaKey }
    val mediaUri = snap.uri.ifBlank { legacyUri }
    val isVault = if (snap.isActive) snap.isVault else legacyVault
    val track = queueState.currentTrack

    val displayTitle = when {
        snap.isActive && snap.title.isNotBlank() -> snap.title
        isVideoBgActive && legacyTitle.isNotBlank() -> legacyTitle
        track != null -> track.cleanTitle.ifBlank { track.title }
        else -> "Now Playing"
    }
    val displaySubtitle = when {
        isVideoBgActive -> if (isPlaying) "Background Video · Tap to return" else "Paused · Tap to return"
        snap.artist.isNotBlank() -> snap.artist
        track?.artist?.isNotBlank() == true -> track.artist
        track?.folderName?.isNotBlank() == true -> track.folderName
        else -> "Aether Audio · Tap to open"
    }

    val liveArtworkBitmap = snap.artworkBitmap?.takeIf { !it.isRecycled }
    val artworkFile = remember(isVideoBgActive, legacyThumbUri, track?.albumId, thumbVersion, liveArtworkBitmap) {
        if (liveArtworkBitmap != null) null
        else if (isVideoBgActive) thumbRepo.peekVideoThumbnail(mediaUri.ifBlank { legacyThumbUri })
        else track?.albumId?.let { thumbRepo.getCachedAlbumArt(it) }
    }

    // Lightweight progress fraction while mini-player is visible
    var progress by remember { mutableDoubleStateOf(0.0) }
    LaunchedEffect(mediaKey, isPlaying, snap.durationMs, snap.positionMs) {
        if (snap.durationMs > 500L) {
            progress = (snap.positionMs.toDouble() / snap.durationMs.toDouble()).coerceIn(0.0, 1.0)
        }
        while (isActive) {
            val engine = AetherPlaybackEngine.getEngineOrNull()
            if (engine != null && engine.isReady) {
                val dur = engine.getDurationSeconds()
                if (dur > 0.5) progress = (engine.getPositionSeconds() / dur).coerceIn(0.0, 1.0)
            }
            delay(1000L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF0151A26))
            .border(0.5.dp, OledBorder, RoundedCornerShape(18.dp))
            .clickable {
                if (mediaKey.isNotBlank() && mediaUri.isNotBlank()) {
                    PlayerActivity.launchStream(
                        context = context,
                        uri = mediaUri,
                        title = displayTitle,
                        isAudioOnly = isAudioOnly,
                        isVault = isVault,
                        mediaKey = mediaKey,
                    )
                } else {
                    AudioQueueManager.expandFullPlayer()
                }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                if (liveArtworkBitmap != null) {
                    androidx.compose.foundation.Image(
                        bitmap = liveArtworkBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isVideoBgActive) {
                        Box(Modifier.fillMaxSize().background(Color(0x55000000)))
                        Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                } else if (artworkFile != null) {
                    val cacheKey = "audio_mini_${artworkFile.name}"
                    val req = remember(cacheKey, artworkFile.absolutePath) {
                        ImageRequest.Builder(context)
                            .data(artworkFile)
                            .memoryCacheKey(cacheKey)
                            .diskCacheKey(cacheKey)
                            .diskCachePolicy(CachePolicy.ENABLED)
                            .size(120, 120)
                            .precision(Precision.INEXACT)
                            .crossfade(false)
                            .build()
                    }
                    AsyncImage(model = req, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    if (isVideoBgActive) {
                        Box(Modifier.fillMaxSize().background(Color(0x55000000)))
                        Icon(Icons.Rounded.Headphones, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Icon(
                        if (isVideoBgActive) Icons.Rounded.Headphones else Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(displayTitle, style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(displaySubtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(
                onClick = { AetherEngineHost.togglePlayPause(context) },
                modifier = Modifier.size(34.dp),
            ) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = Color.White)
            }
            if (snap.hasNext || (!isVideoBgActive && queueState.hasNext)) {
                IconButton(onClick = { AetherEngineHost.skipNext(context) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White)
                }
            }
            IconButton(onClick = { AetherEngineHost.stopAndRelease(context) }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Close, "Close", tint = Color(0xCCFFFFFF), modifier = Modifier.size(18.dp))
            }
        }
        // Subtle progress hairline along bottom edge
        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(Color(0x1FFFFFFF))) {
            Box(modifier = Modifier.fillMaxWidth(progress.toFloat()).height(2.dp).background(MaterialTheme.colorScheme.primary))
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
            onGoHome = { AudioQueueManager.collapseFullPlayer(); onGoHome() },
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
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val isPlaying by AetherPlaybackEngine.isPlaying.collectAsStateWithLifecycle()
    val track = queueState.currentTrack ?: return

    val artFile = remember(track.albumId, thumbVersion) {
        thumbRepo.getCachedAlbumArt(track.albumId)
    }
    val artCacheKey = remember(track.albumId) { thumbRepo.albumCacheKey(track.albumId) }
    val artRequest = remember(artCacheKey, artFile?.absolutePath) {
        artFile?.let {
            ImageRequest.Builder(context)
                .data(it)
                .memoryCacheKey(artCacheKey)
                .diskCacheKey(artCacheKey)
                .diskCachePolicy(CachePolicy.ENABLED)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .build()
        }
    }

    var activeTab by remember { mutableStateOf(AudioDetailTab.ARTWORK) }
    var posSec by remember { mutableDoubleStateOf(0.0) }
    var durSec by remember { mutableDoubleStateOf((track.durationMs / 1000.0).coerceAtLeast(1.0)) }
    var isUserSeeking by remember { mutableStateOf(false) }
    var dragPosSec by remember { mutableDoubleStateOf(0.0) }
    var seekLockUntilMs by remember { mutableLongStateOf(0L) }
    var lastDragSeekMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(track.mediaKey) {
        posSec = 0.0
        dragPosSec = 0.0
        isUserSeeking = false
        seekLockUntilMs = 0L
        while (isActive) {
            val engine = AetherPlaybackEngine.getEngineOrNull()
            if (engine != null && engine.isReady) {
                val now = SystemClock.elapsedRealtime()
                if (!isUserSeeking && now >= seekLockUntilMs) {
                    posSec = engine.getPositionSeconds().coerceAtLeast(0.0)
                }
                val d = engine.getDurationSeconds()
                if (d > 0.5) durSec = d
                AetherPlaybackEngine.updatePlaying(!engine.getPaused())
            }
            delay(300L)
        }
    }

    val displayPosSec = if (isUserSeeking) dragPosSec else posSec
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
            .background(Brush.verticalGradient(colors = listOf(Color(0xFF10172A), OledBlack, OledBlack)))
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCollapse) { Icon(Icons.Rounded.KeyboardArrowDown, "Collapse", tint = Color.White, modifier = Modifier.size(28.dp)) }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.primary, letterSpacing = 1.4.sp))
                Text(track.folderName.ifBlank { "Music" }, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onGoHome) { Icon(Icons.Rounded.Home, "Home", tint = Color.White) }
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            FilterChip(selected = activeTab == AudioDetailTab.ARTWORK, onClick = { activeTab = AudioDetailTab.ARTWORK }, label = { Text("Player") })
            FilterChip(selected = activeTab == AudioDetailTab.LYRICS, onClick = { activeTab = AudioDetailTab.LYRICS }, leadingIcon = { Icon(Icons.Rounded.Lyrics, null, modifier = Modifier.size(16.dp)) }, label = { Text(if (queueState.lyrics.isNotEmpty()) "Lyrics" else "No .lrc") })
            FilterChip(selected = activeTab == AudioDetailTab.QUEUE, onClick = { activeTab = AudioDetailTab.QUEUE }, leadingIcon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, modifier = Modifier.size(16.dp)) }, label = { Text("Queue (${queueState.queue.size})") })
        }

        Spacer(Modifier.height(14.dp))
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (activeTab) {
                AudioDetailTab.ARTWORK -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(30.dp))
                            .background(Brush.linearGradient(listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), Color(0xFF1F163B), OledSurfaceHigh)))
                            .border(0.75.dp, OledBorder, RoundedCornerShape(30.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artRequest != null) {
                            AsyncImage(model = artRequest, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(96.dp))
                        }
                    }
                }
                AudioDetailTab.LYRICS -> {
                    if (queueState.lyrics.isEmpty()) {
                        Text("No synced .lrc file found next to this track.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
                    } else {
                        LazyColumn(state = lyricsListState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            itemsIndexed(queueState.lyrics, key = { idx, line -> "${idx}_${line.timestampMs}" }, contentType = { _, _ -> "lyric_line" }) { index, line ->
                                val isCurrent = index == activeLyricIdx
                                Text(
                                    text = line.text,
                                    style = MaterialTheme.typography.titleMedium.copy(fontSize = if (isCurrent) 20.sp else 16.sp, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal, color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.45f)),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        val target = (line.timestampMs / 1000.0).coerceAtLeast(0.0)
                                        posSec = target
                                        seekLockUntilMs = SystemClock.elapsedRealtime() + 450L
                                        AetherPlaybackEngine.getEngineOrNull()?.seekExactNow(target)
                                    }.padding(horizontal = 8.dp),
                                )
                            }
                        }
                    }
                }
                AudioDetailTab.QUEUE -> {
                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                        itemsIndexed(queueState.queue, key = { idx, item -> "${idx}_${item.mediaKey}" }, contentType = { _, _ -> "audio_queue_item" }) { index, item ->
                            val isCurrent = index == queueState.currentIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else OledSurfaceContainer)
                                    .clickable { AudioQueueManager.playAt(context, index) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.cleanTitle.ifBlank { item.title }, style = MaterialTheme.typography.bodyMedium.copy(color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.White, fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.artist.ifBlank { item.formattedDuration }, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f), maxLines = 1)
                                }
                                IconButton(onClick = { AudioQueueManager.moveUp(index) }, enabled = index > 0, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.ArrowUpward, "Up", modifier = Modifier.size(16.dp)) }
                                IconButton(onClick = { AudioQueueManager.moveDown(index) }, enabled = index < queueState.queue.lastIndex, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.ArrowDownward, "Down", modifier = Modifier.size(16.dp)) }
                                IconButton(onClick = { AudioQueueManager.removeAt(index) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Rounded.Close, "Remove", modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(track.cleanTitle.ifBlank { track.title }, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(track.artist.takeIf { it.isNotBlank() }, track.album.takeIf { it.isNotBlank() }, track.extension.takeIf { it.isNotBlank() }).joinToString(" · ").ifBlank { "Local Audio" }, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1)

        Spacer(Modifier.height(12.dp))
        val seekRange = 0f..durSec.toFloat().coerceAtLeast(1f)
        val sliderState = remember(seekRange) {
            SliderState(
                value = displayPosSec.toFloat().coerceIn(seekRange.start, seekRange.endInclusive),
                steps = 0,
                trackRange = seekRange,
            )
        }
        sliderState.value = displayPosSec.toFloat().coerceIn(seekRange.start, seekRange.endInclusive)
        Slider(
            state = sliderState,
            onValueChange = { raw ->
                sliderState.value = raw
                val target = raw.toDouble().coerceIn(0.0, durSec)
                isUserSeeking = true
                dragPosSec = target
                val now = SystemClock.elapsedRealtime()
                if (now - lastDragSeekMs >= 120L) {
                    lastDragSeekMs = now
                    AetherPlaybackEngine.getEngineOrNull()?.seekKeyframeNow(target)
                }
            },
            onValueChangeFinished = {
                val target = dragPosSec.coerceIn(0.0, durSec)
                isUserSeeking = false
                posSec = target
                seekLockUntilMs = SystemClock.elapsedRealtime() + 450L
                AetherPlaybackEngine.getEngineOrNull()?.seekExactNow(target)
            },
            colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.primary, activeTrackColor = MaterialTheme.colorScheme.primary, inactiveTrackColor = Color.White.copy(alpha = 0.22f)),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(Formatters.formatDurationMs((displayPosSec * 1000).toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
            Text(Formatters.formatDurationMs((durSec * 1000).toLong()), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.72f))
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { AudioQueueManager.toggleShuffle() }, modifier = Modifier.size(44.dp)) {
                Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (queueState.shuffleEnabled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.55f))
            }
            IconButton(onClick = { AudioQueueManager.playPrevious(context) }, enabled = queueState.hasPrevious, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Rounded.SkipPrevious, "Previous", tint = if (queueState.hasPrevious) Color.White else Color.White.copy(alpha = 0.3f), modifier = Modifier.size(32.dp))
            }
            Box(
                modifier = Modifier.size(66.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable {
                    scope.launch {
                        val engine = AetherPlaybackEngine.getEngineOrNull() ?: return@launch
                        engine.togglePlayPause()
                        AetherPlaybackEngine.updatePlaying(!isPlaying)
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/Pause", tint = OledSurface, modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { AudioQueueManager.playNext(context) }, enabled = queueState.hasNext, modifier = Modifier.size(50.dp)) {
                Icon(Icons.Rounded.SkipNext, "Next", tint = if (queueState.hasNext) Color.White else Color.White.copy(alpha = 0.3f), modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { AudioQueueManager.cycleRepeatMode() }, modifier = Modifier.size(44.dp)) {
                val icon = if (queueState.repeatMode == QueueRepeatMode.LOOP_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat
                Icon(icon, "Repeat", tint = if (queueState.repeatMode != QueueRepeatMode.NONE) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.55f))
            }
        }
    }
}
