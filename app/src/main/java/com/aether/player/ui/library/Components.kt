package com.aether.player.ui.library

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
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.aether.player.AetherApplication
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh

private val CardShape = RoundedCornerShape(16.dp)
private val ThumbShape = RoundedCornerShape(14.dp)
private val FolderThumbShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(6.dp)

@Composable
fun MetadataBadge(
    text: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
) {
    val bg = if (accent) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color(0x99080B12)
    val fg = if (accent) MaterialTheme.colorScheme.primary else Color(0xFFE2E8F0)
    Box(
        modifier = modifier
            .clip(BadgeShape)
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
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
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()

    val thumbFile = remember(video.contentUri, video.dateModifiedSec, video.albumId, video.isAudioOnly, thumbVersion) {
        if (video.isAudioOnly) {
            thumbRepo.getCachedAlbumArt(video.albumId)
        } else {
            thumbRepo.getCachedVideoThumbnail(
                contentUri = video.contentUri,
                dateModifiedSec = video.dateModifiedSec,
                durationMs = video.durationMs,
                positionMs = video.positionMs,
            )
        }
    }
    val request = remember(thumbFile?.absolutePath) {
        thumbFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }

    Column(
        modifier = modifier
            .width(236.dp)
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(OledSurfaceHigh)) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else if (video.isAudioOnly) {
                Icon(Icons.Rounded.MusicNote, video.title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(42.dp).align(Alignment.Center))
            }
            Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(colors = listOf(Color.Transparent, Color(0xD9000000)), startY = 80f)))
            Row(modifier = Modifier.align(Alignment.TopStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (video.resolutionBadge.isNotEmpty()) MetadataBadge(video.resolutionBadge, accent = video.is4K || video.isAudioOnly)
                if (video.extension.isNotEmpty()) MetadataBadge(video.extension)
            }
            Box(
                modifier = Modifier.align(Alignment.Center).size(38.dp).clip(CircleShape).background(Color(0x99000000)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.PlayArrow, "Resume", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(video.remainingLabel, style = MaterialTheme.typography.labelSmall.copy(color = Color.White), modifier = Modifier.align(Alignment.BottomEnd).padding(horizontal = 8.dp, vertical = 7.dp))
            Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x3DFFFFFF))) {
                Box(modifier = Modifier.fillMaxWidth(video.progressFraction).height(3.dp).background(MaterialTheme.colorScheme.primary))
            }
        }
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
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
    onPlayAsAudio: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onFileInfo: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val readyPaths by thumbRepo.readyPaths.collectAsStateWithLifecycle()
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbFile = remember(video.contentUri, video.dateModifiedSec, readyPaths[video.contentUri]) {
        thumbRepo.getCachedVideoThumbnail(
            contentUri = video.contentUri,
            dateModifiedSec = video.dateModifiedSec,
            durationMs = video.durationMs,
            positionMs = video.positionMs,
        )
    }
    val request = remember(thumbFile?.absolutePath) {
        thumbFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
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
        Box(modifier = Modifier.width(128.dp).aspectRatio(16f / 9f).clip(ThumbShape).background(OledSurfaceHigh)) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(video.formattedDuration, style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontFeatureSettings = "tnum"))
            }
            if (video.progressFraction > 0.02f) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                    Box(modifier = Modifier.fillMaxWidth(video.progressFraction).height(3.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                video.cleanTitle.ifBlank { video.title },
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.resolutionBadge.isNotEmpty()) MetadataBadge(video.resolutionBadge, accent = video.is4K)
                if (video.extension.isNotEmpty()) MetadataBadge(video.extension)
                Text(
                    video.formattedSize,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.MoreVert, "More actions", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = OledSurfaceHigh) {
                DropdownMenuItem(text = { Text("Play") }, onClick = { menuExpanded = false; onClick() })
                onPlayAsAudio?.let { cb -> DropdownMenuItem(text = { Text("Play as Audio") }, onClick = { menuExpanded = false; cb() }) }
                onAddToQueue?.let { cb -> DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuExpanded = false; cb() }) }
                onFileInfo?.let { cb -> DropdownMenuItem(text = { Text("File Info") }, onClick = { menuExpanded = false; cb() }) }
                onDelete?.let { cb -> DropdownMenuItem(text = { Text("Delete", color = Color(0xFFF43F5E)) }, onClick = { menuExpanded = false; cb() }) }
            }
        }
    }
}

@Composable
fun VideoPosterGridCard(
    video: VideoItem,
    onClick: () -> Unit,
    onPlayAsAudio: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onFileInfo: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbFile = remember(video.contentUri, video.dateModifiedSec, thumbVersion) {
        thumbRepo.getCachedVideoThumbnail(
            contentUri = video.contentUri,
            dateModifiedSec = video.dateModifiedSec,
            durationMs = video.durationMs,
            positionMs = video.positionMs,
        )
    }
    val request = remember(thumbFile?.absolutePath) {
        thumbFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(OledSurfaceHigh)) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = video.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (video.resolutionBadge.isNotEmpty()) {
                MetadataBadge(video.resolutionBadge, accent = video.is4K, modifier = Modifier.align(Alignment.TopStart).padding(6.dp))
            }
            Box(
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xCC000000)).padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(video.formattedDuration, style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontFeatureSettings = "tnum"))
            }
            if (video.progressFraction > 0.02f) {
                Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x40FFFFFF))) {
                    Box(modifier = Modifier.fillMaxWidth(video.progressFraction).height(3.dp).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(video.cleanTitle.ifBlank { video.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 12.5.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(video.formattedSize, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 10.5.sp), maxLines = 1)
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = OledSurfaceHigh) {
                    DropdownMenuItem(text = { Text("Play") }, onClick = { menuExpanded = false; onClick() })
                    onPlayAsAudio?.let { cb -> DropdownMenuItem(text = { Text("Play as Audio") }, onClick = { menuExpanded = false; cb() }) }
                    onAddToQueue?.let { cb -> DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuExpanded = false; cb() }) }
                    onFileInfo?.let { cb -> DropdownMenuItem(text = { Text("File Info") }, onClick = { menuExpanded = false; cb() }) }
                    onDelete?.let { cb -> DropdownMenuItem(text = { Text("Delete", color = Color(0xFFF43F5E)) }, onClick = { menuExpanded = false; cb() }) }
                }
            }
        }
    }
}

@Composable
fun MusicListItem(track: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()

    val artFile = remember(track.albumId, thumbVersion) {
        thumbRepo.getCachedAlbumArt(track.albumId)
    }
    val request = remember(artFile?.absolutePath) {
        artFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }

    Row(
        modifier = modifier.fillMaxWidth().clip(CardShape).background(OledSurfaceContainer).border(0.5.dp, OledBorder, CardShape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(48.dp).clip(FolderThumbShape).background(OledSurfaceHigh), contentAlignment = Alignment.Center) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(track.cleanTitle.ifBlank { track.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (track.extension.isNotEmpty()) MetadataBadge(track.extension, accent = track.extension == "FLAC" || track.extension == "WAV")
                Text(if (track.artist.isNotEmpty()) track.artist else track.folderName, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(track.formattedDuration, style = MaterialTheme.typography.labelMedium.copy(color = Color(0xFFB4BFCF), fontFeatureSettings = "tnum"))
    }
}

@Composable
fun MusicGroupListItem(
    title: String,
    subtitle: String,
    albumId: Long = 0L,
    isArtist: Boolean = false,
    isFolder: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbVersion by thumbRepo.readyVersion.collectAsStateWithLifecycle()
    val artFile = remember(albumId, thumbVersion) {
        if (albumId > 0L) thumbRepo.getCachedAlbumArt(albumId) else null
    }
    val request = remember(artFile?.absolutePath) {
        artFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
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
            modifier = Modifier.size(50.dp).clip(if (isArtist) CircleShape else FolderThumbShape).background(OledSurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(
                    when {
                        isArtist -> Icons.Rounded.Person
                        isFolder -> Icons.Rounded.Folder
                        else -> Icons.Rounded.Album
                    },
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun FolderListItem(folder: FolderGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val readyPaths by thumbRepo.readyPaths.collectAsStateWithLifecycle()

    val thumbFile = remember(folder.previewUri, folder.previewDateModifiedSec, folder.previewUri?.let { readyPaths[it] }) {
        val uri = folder.previewUri ?: return@remember null
        thumbRepo.getCachedVideoThumbnail(
            contentUri = uri,
            dateModifiedSec = folder.previewDateModifiedSec,
            durationMs = folder.previewDurationMs,
            positionMs = 0L,
        ) ?: thumbRepo.peekVideoThumbnail(uri, folder.previewDateModifiedSec)
    }
    val request = remember(thumbFile?.absolutePath) {
        thumbFile?.let { ImageRequest.Builder(context).data(it).crossfade(false).build() }
    }

    Row(
        modifier = modifier.fillMaxWidth().clip(CardShape).background(OledSurfaceContainer).border(0.5.dp, OledBorder, CardShape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Clean cached preview thumbnail + subtle corner count pill (NO giant center folder icon)
        Box(modifier = Modifier.width(88.dp).aspectRatio(16f / 10f).clip(FolderThumbShape).background(OledSurfaceHigh)) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = folder.folderName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xD0080B12))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        "${folder.videoCount}",
                        style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                }
            } else {
                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp).align(Alignment.Center))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                folder.folderName,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                folder.subtitleLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun PermissionRequestPane(onGrantClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.VideoLibrary, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Access Your Media Library", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        Text("AetherPlayer scans your local videos and music offline with zero ads, zero tracking, and zero background battery drain.", style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(26.dp))
        Button(onClick = onGrantClick, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary), modifier = Modifier.height(48.dp)) {
            Text("Allow Media Access", fontWeight = FontWeight.SemiBold)
        }
    }
}
