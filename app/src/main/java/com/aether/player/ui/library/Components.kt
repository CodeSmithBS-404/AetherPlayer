package com.aether.player.ui.library

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.video.videoFrameMillis
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh

private val CardShape = RoundedCornerShape(14.dp)
private val ThumbShape = RoundedCornerShape(10.dp)
private val FolderThumbShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(5.dp)

@Composable
fun MetadataBadge(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val bg = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color(0x99000000)
    val fg = if (accent) MaterialTheme.colorScheme.primary else Color(0xFFE6EDF5)
    Box(
        modifier = modifier
            .clip(BadgeShape)
            .background(bg)
            .border(0.5.dp, if (accent) fg.copy(alpha = 0.4f) else OledBorder, BadgeShape)
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(color = fg, fontSize = 9.5.sp),
            maxLines = 1,
        )
    }
}

@Composable
fun ContinueWatchingCard(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(video.contentUri, video.positionMs, video.isAudioOnly) {
        ImageRequest.Builder(context)
            .data(video.contentUri)
            .size(320, 180)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .apply {
                if (!video.isAudioOnly) videoFrameMillis(video.positionMs.coerceAtLeast(3000L))
            }
            .build()
    }

    Column(
        modifier = modifier
            .width(210.dp)
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(OledSurfaceHigh),
        ) {
            if (video.isAudioOnly) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = video.title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp).align(Alignment.Center),
                )
            } else {
                AsyncImage(
                    model = request,
                    contentDescription = video.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color(0xCC000000)),
                            startY = 80f,
                        ),
                    ),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (video.resolutionBadge.isNotEmpty()) {
                    MetadataBadge(text = video.resolutionBadge, accent = video.is4K || video.isAudioOnly)
                }
                if (video.extension.isNotEmpty()) {
                    MetadataBadge(text = video.extension)
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .border(0.75.dp, Color(0x55FFFFFF), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                text = video.remainingLabel,
                style = MaterialTheme.typography.labelSmall.copy(color = Color.White),
                modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 7.dp, vertical = 6.dp),
            )
            Box(
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF)),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth(video.progressFraction).height(3.dp).background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(video.cleanTitle.ifBlank { video.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(video.folderName, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun VideoListItem(
    video: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(video.contentUri, video.positionMs) {
        ImageRequest.Builder(context)
            .data(video.contentUri)
            .size(320, 180)
            .bitmapConfig(Bitmap.Config.RGB_565)
            .crossfade(false)
            .videoFrameMillis(if (video.positionMs > 2000L) video.positionMs else 3000L)
            .build()
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.width(124.dp).aspectRatio(16f / 9f).clip(ThumbShape).background(OledSurfaceHigh),
        ) {
            AsyncImage(
                model = request,
                contentDescription = video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(video.formattedDuration, style = MaterialTheme.typography.labelSmall.copy(color = Color.White))
            }
            if (video.progressFraction > 0.02f) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                    Box(modifier = Modifier.fillMaxWidth(video.progressFraction).height(3.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(video.cleanTitle.ifBlank { video.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.resolutionBadge.isNotEmpty()) {
                    MetadataBadge(text = video.resolutionBadge, accent = video.is4K)
                }
                if (video.extension.isNotEmpty()) {
                    MetadataBadge(text = video.extension)
                }
                Text(video.formattedSize, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp), maxLines = 1)
            }
        }
    }
}

@Composable
fun MusicListItem(
    track: VideoItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(48.dp).clip(FolderThumbShape).background(OledSurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.cleanTitle.ifBlank { track.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (track.extension.isNotEmpty()) MetadataBadge(text = track.extension, accent = track.extension == "FLAC" || track.extension == "WAV")
                Text(
                    text = if (track.artist.isNotEmpty()) track.artist else track.folderName,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(track.formattedDuration, style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFFB4BFCF), fontFeatureSettings = "tnum"))
    }
}

@Composable
fun FolderListItem(
    folder: FolderGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(folder.previewUri) {
        folder.previewUri?.let { uri ->
            ImageRequest.Builder(context)
                .data(uri)
                .size(160, 160)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .crossfade(false)
                .videoFrameMillis(2000L)
                .build()
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(56.dp).clip(FolderThumbShape).background(OledSurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = folder.folderName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(modifier = Modifier.fillMaxSize().background(Color(0x66000000)))
            }
            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(folder.folderName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(folder.subtitleLabel, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp), maxLines = 1)
        }
    }
}

@Composable
fun PermissionRequestPane(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)).border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.VideoLibrary, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Access Your Media Library", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text(
            "AetherPlayer scans your local videos and music offline with zero ads, zero tracking, and zero background battery drain.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(26.dp))
        Button(
            onClick = onGrantClick,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
            modifier = Modifier.height(48.dp),
        ) {
            Text("Allow Media Access", fontWeight = FontWeight.SemiBold)
        }
    }
}
