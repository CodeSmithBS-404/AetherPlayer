package com.aether.player.ui.library

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Tv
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
import androidx.compose.runtime.produceState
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
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import com.aether.player.AetherApplication
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.data.media.PersistentThumbnailRepository
import kotlinx.coroutines.flow.merge
import java.io.File

private val CardShape = RoundedCornerShape(16.dp)
private val ThumbShape = RoundedCornerShape(14.dp)
private val FolderThumbShape = RoundedCornerShape(12.dp)
private val BadgeShape = RoundedCornerShape(6.dp)

private const val THUMB_CACHE_WIDTH = 320
private const val THUMB_CACHE_HEIGHT = 180

internal fun buildThumbnailImageRequest(
    context: Context,
    file: File,
    cacheKey: String,
    width: Int = THUMB_CACHE_WIDTH,
    height: Int = THUMB_CACHE_HEIGHT,
): ImageRequest = ImageRequest.Builder(context)
    .data(file)
    .memoryCacheKey(cacheKey)
    .diskCacheKey(cacheKey)
    .memoryCachePolicy(CachePolicy.ENABLED)
    .diskCachePolicy(CachePolicy.ENABLED)
    .size(width, height)
    .precision(Precision.INEXACT)
    .crossfade(false)
    .build()

@Composable
internal fun rememberVideoThumbFile(
    thumbRepo: PersistentThumbnailRepository,
    contentUri: String?,
    dateModifiedSec: Long,
    durationMs: Long,
    positionMs: Long = 0L,
    priority: Boolean = false,
): File? {
    val file by produceState(
        initialValue = if (contentUri.isNullOrBlank()) null else thumbRepo.getCachedVideoThumbnail(
            contentUri = contentUri,
            dateModifiedSec = dateModifiedSec,
            durationMs = durationMs,
            positionMs = positionMs,
            priority = priority,
        ),
        key1 = thumbRepo,
        key2 = contentUri,
        key3 = dateModifiedSec,
    ) {
        if (value != null || contentUri.isNullOrBlank()) return@produceState
        val targetId = thumbRepo.mediaIdFor(contentUri)
        merge(thumbRepo.readyIds, thumbRepo.scrollIdleVersion, thumbRepo.readyVersion).collect { signal ->
            if (signal is Long || signal == targetId) {
                val found = thumbRepo.getCachedVideoThumbnail(
                    contentUri = contentUri,
                    dateModifiedSec = dateModifiedSec,
                    durationMs = durationMs,
                    positionMs = positionMs,
                    priority = priority,
                )
                if (found != null) {
                    value = found
                    return@collect
                }
            }
        }
    }
    return file
}

@Composable
internal fun rememberFolderThumbFile(
    thumbRepo: PersistentThumbnailRepository,
    folder: FolderGroup,
): File? {
    val file by produceState(
        initialValue = thumbRepo.getCachedFolderThumbnail(
            candidateUris = folder.candidateUris,
            previewUri = folder.previewUri,
            previewDateModifiedSec = folder.previewDateModifiedSec,
            previewDurationMs = folder.previewDurationMs,
        ),
        key1 = thumbRepo,
        key2 = folder.folderPath,
        key3 = folder.previewUri,
    ) {
        if (value != null) return@produceState
        val targetIds = buildSet {
            folder.previewUri?.let { add(thumbRepo.mediaIdFor(it)) }
            folder.candidateUris.forEach { add(thumbRepo.mediaIdFor(it)) }
        }
        if (targetIds.isEmpty()) return@produceState
        merge(thumbRepo.readyIds, thumbRepo.scrollIdleVersion, thumbRepo.readyVersion).collect { signal ->
            if (signal is Long || (signal is String && signal in targetIds)) {
                val found = thumbRepo.getCachedFolderThumbnail(
                    candidateUris = folder.candidateUris,
                    previewUri = folder.previewUri,
                    previewDateModifiedSec = folder.previewDateModifiedSec,
                    previewDurationMs = folder.previewDurationMs,
                )
                if (found != null) {
                    value = found
                    return@collect
                }
            }
        }
    }
    return file
}

@Composable
internal fun rememberAlbumArtFile(
    thumbRepo: PersistentThumbnailRepository,
    albumId: Long,
): File? {
    val file by produceState(
        initialValue = if (albumId > 0L) thumbRepo.getCachedAlbumArt(albumId) else null,
        key1 = thumbRepo,
        key2 = albumId,
    ) {
        if (value != null || albumId <= 0L) return@produceState
        val targetId = "album_$albumId"
        merge(thumbRepo.readyIds, thumbRepo.scrollIdleVersion, thumbRepo.readyVersion).collect { signal ->
            if (signal is Long || signal == targetId) {
                val found = thumbRepo.getCachedAlbumArt(albumId)
                if (found != null) {
                    value = found
                    return@collect
                }
            }
        }
    }
    return file
}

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
            .padding(horizontal = 5.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(color = fg, fontSize = 9.5.sp),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun ContinueWatchingCard(
    video: VideoItem,
    onClick: () -> Unit,
    onRemoveFromHistory: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbFile = if (video.isAudioOnly) {
        rememberAlbumArtFile(thumbRepo, video.albumId)
    } else {
        rememberVideoThumbFile(
            thumbRepo = thumbRepo,
            contentUri = video.contentUri,
            dateModifiedSec = video.dateModifiedSec,
            durationMs = video.durationMs,
            positionMs = video.positionMs,
        )
    }
    val cacheKey = remember(video.mediaKey, video.dateModifiedSec, video.isAudioOnly, video.albumId) {
        if (video.isAudioOnly) thumbRepo.albumCacheKey(video.albumId)
        else thumbRepo.cacheKeyFor(video.contentUri, video.dateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey) }
    }

    Column(
        modifier = modifier
            .width(236.dp)
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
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
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(video.cleanTitle.ifBlank { video.title }, style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(video.folderName, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (onRemoveFromHistory != null) {
                Box {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Rounded.MoreVert, "History options", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text("Remove from History") },
                            onClick = { menuExpanded = false; onRemoveFromHistory() },
                        )
                    }
                }
            }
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
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbFile = rememberVideoThumbFile(
        thumbRepo = thumbRepo,
        contentUri = video.contentUri,
        dateModifiedSec = video.dateModifiedSec,
        durationMs = video.durationMs,
        positionMs = video.positionMs,
    )
    val cacheKey = remember(video.mediaKey, video.dateModifiedSec) {
        thumbRepo.cacheKeyFor(video.contentUri, video.dateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey) }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(128.dp).aspectRatio(16f / 9f).clip(ThumbShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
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
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                if (video.resolutionBadge.isNotEmpty()) MetadataBadge(video.resolutionBadge, accent = video.is4K)
                if (video.extension.isNotEmpty()) MetadataBadge(video.extension)
                Text(
                    video.formattedSize,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            }
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.MoreVert, "More actions", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
    var menuExpanded by remember { mutableStateOf(false) }

    val thumbFile = rememberVideoThumbFile(
        thumbRepo = thumbRepo,
        contentUri = video.contentUri,
        dateModifiedSec = video.dateModifiedSec,
        durationMs = video.durationMs,
        positionMs = video.positionMs,
    )
    val cacheKey = remember(video.mediaKey, video.dateModifiedSec) {
        thumbRepo.cacheKeyFor(video.contentUri, video.dateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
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
            Column(modifier = Modifier.weight(1f).padding(end = 4.dp)) {
                Text(
                    video.cleanTitle.ifBlank { video.title },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 12.5.sp, lineHeight = 16.5.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    video.formattedSize,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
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
    val artFile = rememberAlbumArtFile(thumbRepo, track.albumId)
    val cacheKey = remember(track.albumId) { thumbRepo.albumCacheKey(track.albumId) }
    val request = remember(cacheKey, artFile?.path) {
        artFile?.let { buildThumbnailImageRequest(context, it, cacheKey, width = 160, height = 160) }
    }

    Row(
        modifier = modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(48.dp).clip(FolderThumbShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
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
        Text(track.formattedDuration, style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontFeatureSettings = "tnum"))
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
    val artFile = rememberAlbumArtFile(thumbRepo, albumId)
    val cacheKey = remember(albumId) { thumbRepo.albumCacheKey(albumId) }
    val request = remember(cacheKey, artFile?.path) {
        artFile?.let { buildThumbnailImageRequest(context, it, cacheKey, width = 160, height = 160) }
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(50.dp).clip(if (isArtist) CircleShape else FolderThumbShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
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
    val thumbFile = rememberFolderThumbFile(thumbRepo, folder)
    val cacheKey = remember(folder.folderPath, folder.previewUri, folder.previewDateModifiedSec) {
        thumbRepo.cacheKeyFor(folder.previewUri, folder.previewDateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey.ifEmpty { "folder_${folder.folderPath}" }) }
    }

    Row(
        modifier = modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Clean cached preview thumbnail + subtle corner count pill (NO giant center folder icon)
        Box(modifier = Modifier.width(88.dp).aspectRatio(16f / 10f).clip(FolderThumbShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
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
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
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
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun FolderPosterGridCard(folder: FolderGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbFile = rememberFolderThumbFile(thumbRepo, folder)
    val cacheKey = remember(folder.folderPath, folder.previewUri, folder.previewDateModifiedSec) {
        thumbRepo.cacheKeyFor(folder.previewUri, folder.previewDateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey.ifEmpty { "folder_${folder.folderPath}" }) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = folder.folderName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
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
                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp).align(Alignment.Center))
            }
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                folder.folderName,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                folder.subtitleLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SeriesPosterGridCard(series: SeriesGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }
    val thumbFile = rememberVideoThumbFile(
        thumbRepo = thumbRepo,
        contentUri = series.previewUri,
        dateModifiedSec = series.previewDateModifiedSec,
        durationMs = series.previewDurationMs,
        positionMs = 0L,
        priority = true,
    )
    val cacheKey = remember(series.seriesName, series.previewUri, series.previewDateModifiedSec) {
        thumbRepo.cacheKeyFor(series.previewUri, series.previewDateModifiedSec)
    }
    val request = remember(cacheKey, thumbFile?.path) {
        thumbFile?.let { buildThumbnailImageRequest(context, it, cacheKey.ifEmpty { "series_${series.seriesName}" }) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CardShape)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        ) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = series.seriesName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xD0080B12))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        "${series.totalEpisodes}",
                        style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        maxLines = 1,
                    )
                }
            } else {
                Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp).align(Alignment.Center))
            }
        }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                series.seriesName,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                series.subtitleLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
