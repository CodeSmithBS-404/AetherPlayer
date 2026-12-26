package com.aether.player.ui.library

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.aether.player.AetherApplication
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.LibraryViewMode
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import com.aether.player.core.update.AppUpdater
import com.aether.player.player.AetherEngineHost
import com.aether.player.player.AetherPlaybackEngine
import com.aether.player.player.AudioQueueManager
import com.aether.player.player.PlayerActivity
import com.aether.player.ui.audio.AudioMiniPlayerBar
import com.aether.player.ui.audio.AudioPlayerOverlay
import com.aether.player.ui.components.AetherWordmark
import com.aether.player.ui.network.NetworkScreen
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurface
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import com.aether.player.ui.vault.VaultScreen
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LibraryScreen(
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = viewModel(),
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val audioState by AudioQueueManager.state.collectAsStateWithLifecycle()
    val isBgMode by AetherPlaybackEngine.isBackgroundMode.collectAsStateWithLifecycle()
    val isAudioOnly by AetherPlaybackEngine.isAudioOnly.collectAsStateWithLifecycle()
    val activeMediaKey by AetherPlaybackEngine.activeMediaKey.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var bottomTab by rememberSaveable { mutableStateOf(BottomNavTab.LIBRARY) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showClearHistoryDialog by remember { mutableStateOf(false) }
    var hasUpdateBadge by remember { mutableStateOf(false) }
    var infoDialogVideo by remember { mutableStateOf<VideoItem?>(null) }
    var lastBackPressMs by remember { mutableStateOf(0L) }

    val libraryListState = rememberLazyListState()
    val musicListState = rememberLazyListState()
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }

    val hostSnapshot by AetherEngineHost.mediaSnapshot.collectAsStateWithLifecycle()
    val showMiniPlayer = (hostSnapshot.isActive || audioState.currentTrack != null || (!isAudioOnly && isBgMode && activeMediaKey.isNotBlank())) && !audioState.isExpanded

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            Toast.makeText(context, "Deleted", Toast.LENGTH_SHORT).show()
            viewModel.refreshLibrary(force = true)
        }
    }

    fun deleteMediaItem(video: VideoItem) {
        val uri = Uri.parse(video.contentUri)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pending = runCatching { MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)) }.getOrNull()
            if (pending != null) {
                deleteLauncher.launch(IntentSenderRequest.Builder(pending.intentSender).build())
                return
            }
        }
        scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.delete(uri, null, null) > 0 }.getOrDefault(false) }
            Toast.makeText(context, if (ok) "Deleted" else "Unable to delete file", Toast.LENGTH_SHORT).show()
            if (ok) viewModel.refreshLibrary(force = true)
        }
    }

    fun playAsAudio(video: VideoItem) {
        AetherPlaybackEngine.backgroundController.onNewSession(audioOnly = false)
        AetherPlaybackEngine.backgroundController.armManualBackgroundPlay()
        AetherPlaybackEngine.updateMetadata(
            mediaKey = video.mediaKey,
            title = video.cleanTitle.ifBlank { video.title },
            audioOnly = false,
            uri = video.contentUri,
            isVault = false,
            thumbUri = video.contentUri,
        )
        AetherPlaybackEngine.setBackgroundMode(true)
        AetherPlaybackEngine.updatePlaying(true)
        val engine = AetherEngineHost.engine(context)
        if (!engine.isReady) engine.initialize((context.applicationContext as AetherApplication).latestSettings)
        AetherEngineHost.requestAudioFocus(context, isMusic = false)
        engine.enterZeroVideoMode()
        engine.loadFile(video.contentUri, video.filePath, video.positionMs / 1000.0, requireSurface = false)
        AetherEngineHost.publishMediaState(
            context = context,
            mediaKey = video.mediaKey,
            uri = video.contentUri,
            filePathHint = video.filePath,
            title = video.cleanTitle.ifBlank { video.title },
            durationMs = video.durationMs,
            positionMs = video.positionMs,
            speed = 1f,
            isPlaying = true,
            isAudioOnly = false,
            isVault = false,
        )
        Toast.makeText(context, "Playing as background audio", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(Unit) {
        AppUpdater.checkForUpdate().onSuccess { info -> hasUpdateBadge = info.isUpdateAvailable }
    }

    DisposableEffect(bottomTab, activity) {
        if (bottomTab == BottomNavTab.VAULT) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (bottomTab == BottomNavTab.VAULT) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun checkHasMediaPermission(): Boolean {
        val fullVideo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val partialVideo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        } else false
        return fullVideo || partialVideo
    }

    var hasPermission by remember { mutableStateOf(checkHasMediaPermission()) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPermission = checkHasMediaPermission()
        if (hasPermission) viewModel.refreshLibrary()
    }

    LaunchedEffect(hasPermission) { if (hasPermission) viewModel.refreshLibrary() }

    DisposableEffect(lifecycleOwner, hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose {}
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(selfChange: Boolean) { viewModel.refreshLibrary() } }
        var registered = false
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    if (!registered) {
                        context.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
                        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
                        registered = true
                    }
                    hasPermission = checkHasMediaPermission()
                }
                Lifecycle.Event.ON_STOP -> {
                    if (registered) { context.contentResolver.unregisterContentObserver(observer); registered = false }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (registered) context.contentResolver.unregisterContentObserver(observer)
        }
    }

    fun goVideoHome() {
        val alreadyRoot = bottomTab == BottomNavTab.LIBRARY && state.selectedFolderPath == null && state.selectedSeriesName == null && !searchExpanded && state.searchQuery.isBlank()
        AudioQueueManager.collapseFullPlayer()
        bottomTab = BottomNavTab.LIBRARY
        viewModel.closeSubView()
        if (searchExpanded || state.searchQuery.isNotBlank()) { searchExpanded = false; viewModel.onSearchQueryChange("") }
        if (alreadyRoot) scope.launch { libraryListState.animateScrollToItem(0) }
    }

    fun goAudioHome() {
        val wasExpanded = audioState.isExpanded
        AudioQueueManager.collapseFullPlayer()
        val inMusicSubGroup = state.selectedMusicGroupKey != null
        viewModel.closeMusicGroup()
        if (bottomTab == BottomNavTab.MUSIC && !wasExpanded && !inMusicSubGroup) scope.launch { musicListState.animateScrollToItem(0) }
        bottomTab = BottomNavTab.MUSIC
    }

    val inSubView = state.selectedFolderPath != null || state.selectedSeriesName != null

    // Back button hierarchy (last enabled handler wins in Compose):
    // 1. Root Library Home -> 2-second double-back exit toast
    BackHandler(enabled = bottomTab == BottomNavTab.LIBRARY && !inSubView && !searchExpanded && !audioState.isExpanded) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBackPressMs < 2000L) {
            activity?.finish()
        } else {
            lastBackPressMs = now
            Toast.makeText(context, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }
    // 2. Non-Library tabs (Vault, Music root, Network root) -> return to Library Home
    BackHandler(enabled = !audioState.isExpanded && bottomTab != BottomNavTab.LIBRARY && !(bottomTab == BottomNavTab.MUSIC && state.selectedMusicGroupKey != null)) {
        goVideoHome()
    }
    // 3. Music subgroup -> close subgroup
    BackHandler(enabled = !audioState.isExpanded && state.selectedMusicGroupKey != null && bottomTab == BottomNavTab.MUSIC) { viewModel.closeMusicGroup() }
    // 4. Library search -> collapse search
    BackHandler(enabled = !audioState.isExpanded && searchExpanded && bottomTab == BottomNavTab.LIBRARY && !inSubView) {
        searchExpanded = false
        viewModel.onSearchQueryChange("")
    }
    // 5. Library folder/series -> step up to Library root
    BackHandler(enabled = !audioState.isExpanded && inSubView && bottomTab == BottomNavTab.LIBRARY) { viewModel.closeSubView() }
    // 6. Full audio player overlay -> collapse overlay
    BackHandler(enabled = audioState.isExpanded) { AudioQueueManager.collapseFullPlayer() }

    val bgColor = MaterialTheme.colorScheme.background
    Box(modifier = Modifier.fillMaxSize().background(bgColor)) {
        Scaffold(
            containerColor = bgColor,
            floatingActionButton = {
                val resumeTarget = state.continueWatching.firstOrNull() ?: state.videos.firstOrNull()
                val showPlayFab = bottomTab == BottomNavTab.LIBRARY &&
                    !inSubView &&
                    resumeTarget != null &&
                    !audioState.isExpanded &&
                    !showMiniPlayer
                AnimatedVisibility(
                    visible = showPlayFab,
                    enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                        scaleIn(initialScale = 0.85f, animationSpec = tween(200, easing = FastOutSlowInEasing)),
                    exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                        scaleOut(targetScale = 0.85f, animationSpec = tween(180, easing = FastOutSlowInEasing)),
                ) {
                    if (resumeTarget != null) {
                        FloatingActionButton(
                            onClick = {
                                AudioQueueManager.setVideoPlaylist(state.videos)
                                PlayerActivity.launchVideo(context, resumeTarget)
                            },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = Color(0xFF040A10),
                            shape = CircleShape,
                        ) {
                            Icon(Icons.Rounded.PlayArrow, "Quick Resume", modifier = Modifier.size(28.dp))
                        }
                    }
                }
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth().background(Color.Transparent).navigationBarsPadding()) {
                    AnimatedVisibility(
                        visible = showMiniPlayer,
                        enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                            expandVertically(
                                androidx.compose.animation.core.spring(
                                    dampingRatio = 0.85f,
                                    stiffness = 420f,
                                ),
                            ),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
                    ) {
                        AudioMiniPlayerBar()
                    }
                    // Modern Floating Pill Bottom Navigation
                    FloatingPillBottomBar(
                        selected = bottomTab,
                        onSelectLibrary = { goVideoHome() },
                        onSelectMusic = { goAudioHome() },
                        onSelectNetwork = { AudioQueueManager.collapseFullPlayer(); bottomTab = BottomNavTab.NETWORK },
                        onSelectVault = { AudioQueueManager.collapseFullPlayer(); bottomTab = BottomNavTab.VAULT },
                    )
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding).background(bgColor)) {
                when (bottomTab) {
                    BottomNavTab.NETWORK -> NetworkScreen(
                        onPlayStream = { uri, title -> PlayerActivity.launchStream(context = context, uri = uri, title = title) },
                        onBack = { goVideoHome() },
                    )
                    BottomNavTab.VAULT -> VaultScreen(onBack = { goVideoHome() })
                    BottomNavTab.MUSIC -> {
                        if (!hasPermission) PermissionRequestPane(onGrantClick = { permissionLauncher.launch(requiredPermissions) })
                        else MusicContentPane(
                            state = state, listState = musicListState, searchExpanded = searchExpanded, hasUpdateBadge = hasUpdateBadge,
                            onToggleSearch = { searchExpanded = !searchExpanded; if (!searchExpanded) viewModel.onSearchQueryChange("") },
                            onSearchChange = viewModel::onSearchQueryChange,
                            onMusicTabSelected = { tab -> viewModel.onMusicTabSelected(tab); scope.launch { musicListState.scrollToItem(0) } },
                            onOpenMusicGroup = viewModel::openMusicGroup,
                            onCloseMusicGroup = viewModel::closeMusicGroup,
                            onOpenGlobalSort = { showSortSheet = true },
                            onRefresh = { viewModel.refreshLibrary(force = true) }, onOpenSettings = onOpenSettings, onGoHome = { goVideoHome() },
                            onPlayTrackAt = { idx ->
                                val track = state.musicTracks.getOrNull(idx)
                                if (track != null) {
                                    AudioQueueManager.setVideoPlaylist(state.musicTracks)
                                    PlayerActivity.launchVideo(context, track)
                                } else {
                                    AudioQueueManager.playMusicQueue(context, state.musicTracks, idx, expand = true)
                                }
                            },
                        )
                    }
                    BottomNavTab.LIBRARY -> {
                        if (!hasPermission) PermissionRequestPane(onGrantClick = { permissionLauncher.launch(requiredPermissions) })
                        else LibraryContentPane(
                            state = state, listState = libraryListState, searchExpanded = searchExpanded, hasUpdateBadge = hasUpdateBadge,
                            onToggleSearch = { searchExpanded = !searchExpanded; if (!searchExpanded) viewModel.onSearchQueryChange("") },
                            onSearchChange = viewModel::onSearchQueryChange,
                            onTabSelected = { tab -> viewModel.onTabSelected(tab); scope.launch { libraryListState.scrollToItem(0) } },
                            onToggleViewMode = viewModel::toggleViewMode, onOpenGlobalSort = { showSortSheet = true },
                            onRefresh = { viewModel.refreshLibrary(force = true) }, onOpenFolder = viewModel::openFolder,
                            onOpenSeries = viewModel::openSeries, onCloseSubView = viewModel::closeSubView,
                            onGoHome = { goVideoHome() }, onOpenSettings = onOpenSettings,
                            onPlayVideo = { video -> AudioQueueManager.setVideoPlaylist(state.videos); PlayerActivity.launchVideo(context, video) },
                            onPlayAsAudio = ::playAsAudio,
                            onAddToQueue = { video -> AudioQueueManager.appendToQueue(video); Toast.makeText(context, "Added to Up Next queue", Toast.LENGTH_SHORT).show() },
                            onFileInfo = { video -> infoDialogVideo = video },
                            onDeleteVideo = ::deleteMediaItem,
                            onClearHistory = { showClearHistoryDialog = true },
                            onRemoveFromHistory = { video -> viewModel.removeFromWatchHistory(video.mediaKey) },
                        )
                    }
                }
            }
        }

        AudioPlayerOverlay(onGoHome = { goVideoHome() }, modifier = Modifier.fillMaxSize())
    }

    if (showSortSheet) {
        val isLocalScope = bottomTab == BottomNavTab.LIBRARY && (state.selectedFolderPath != null || state.selectedSeriesName != null)
        val displayedConfig = if (isLocalScope) state.activeSort else state.globalSort
        GlobalSortSheet(
            config = displayedConfig,
            isLocalScope = isLocalScope,
            hasLocalOverride = isLocalScope && state.hasLocalSortOverride,
            scopeName = state.selectedFolderName ?: state.selectedSeriesName,
            onSelectField = { field -> viewModel.applySortField(field) },
            onSelectDirection = { dir -> viewModel.applySortDirection(dir) },
            onUseGlobalDefault = { viewModel.useGlobalDefaultSortForCurrentFolder() },
            onDismiss = { showSortSheet = false },
        )
    }

    if (showClearHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showClearHistoryDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Clear Watch History?") },
            text = { Text("Clears all saved resume timestamps and Continue Watching entries. Media files will NOT be deleted.", style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = {
                    showClearHistoryDialog = false
                    viewModel.clearAllWatchHistory()
                    Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showClearHistoryDialog = false }) { Text("Cancel") } },
        )
    }

    infoDialogVideo?.let { v ->
        AlertDialog(
            onDismissRequest = { infoDialogVideo = null },
            containerColor = OledSurfaceContainer,
            title = { Text(v.cleanTitle.ifBlank { v.title }) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("File: ${v.displayName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Folder: ${v.folderName}", style = MaterialTheme.typography.bodyMedium)
                    Text("Size: ${v.formattedSize} · Duration: ${v.formattedDuration}", style = MaterialTheme.typography.bodyMedium)
                    if (v.width > 0 && v.height > 0) Text("Resolution: ${v.width}×${v.height}", style = MaterialTheme.typography.bodyMedium)
                    Text("MIME: ${v.mimeType}", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = { infoDialogVideo = null }) { Text("Close") } },
        )
    }
}

@Composable
private fun FloatingPillBottomBar(
    selected: BottomNavTab,
    onSelectLibrary: () -> Unit,
    onSelectMusic: () -> Unit,
    onSelectNetwork: () -> Unit,
    onSelectVault: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(26.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillNavItem(Icons.Rounded.VideoLibrary, "Library", selected == BottomNavTab.LIBRARY, onSelectLibrary)
        PillNavItem(Icons.Rounded.LibraryMusic, "Music", selected == BottomNavTab.MUSIC, onSelectMusic)
        PillNavItem(Icons.Rounded.Lan, "Network", selected == BottomNavTab.NETWORK, onSelectNetwork)
        PillNavItem(Icons.Rounded.Lock, "Vault", selected == BottomNavTab.VAULT, onSelectVault)
    }
}

@Composable
private fun PillNavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val activeColor = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (selected) activeColor.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = if (selected) 14.dp else 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, label, tint = if (selected) activeColor else Color(0xFF94A3B8), modifier = Modifier.size(20.dp))
        if (selected) {
            Text(label, style = MaterialTheme.typography.labelMedium.copy(color = activeColor, fontWeight = FontWeight.SemiBold), maxLines = 1)
        }
    }
}

@Composable
private fun LibraryContentPane(
    state: LibraryUiState,
    listState: LazyListState,
    searchExpanded: Boolean,
    hasUpdateBadge: Boolean,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    onTabSelected: (LibraryTab) -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (FolderGroup) -> Unit,
    onOpenSeries: (SeriesGroup) -> Unit,
    onCloseSubView: () -> Unit,
    onGoHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
    onPlayAsAudio: (VideoItem) -> Unit,
    onAddToQueue: (VideoItem) -> Unit,
    onFileInfo: (VideoItem) -> Unit,
    onDeleteVideo: (VideoItem) -> Unit,
    onClearHistory: () -> Unit,
    onRemoveFromHistory: (VideoItem) -> Unit,
) {
    val subViewTitle = state.selectedFolderName ?: state.selectedSeriesName
    val subViewKey = state.selectedFolderPath?.let { "folder:$it" } ?: state.selectedSeriesName?.let { "series:$it" }
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }

    // Dedicated keyed scroll state per folder/series so opening any folder ALWAYS starts at item 0 (top),
    // while returning to Library root preserves the root Folders/Series scroll position.
    val activeListState = if (subViewKey != null) {
        key(subViewKey) { rememberLazyListState() }
    } else {
        listState
    }
    LaunchedEffect(subViewKey, activeListState) {
        if (subViewKey != null) activeListState.scrollToItem(0)
    }
    LaunchedEffect(activeListState, thumbRepo) {
        snapshotFlow { activeListState.isScrollInProgress }
            .collect { scrolling -> thumbRepo.setFlingPaused(scrolling) }
    }
    DisposableEffect(thumbRepo) {
        onDispose { thumbRepo.setFlingPaused(false) }
    }

    val showFolders = subViewTitle == null && state.activeTab == LibraryTab.FOLDERS && state.searchQuery.isBlank()
    val showSeries = subViewTitle == null && state.activeTab == LibraryTab.SERIES && state.searchQuery.isBlank()
    val isGridView = state.viewMode == LibraryViewMode.POSTER_GRID
    val gridFolderRows = remember(state.folders, isGridView) {
        if (isGridView) state.folders.chunked(2) else emptyList()
    }
    val gridSeriesRows = remember(state.series, isGridView) {
        if (isGridView) state.series.chunked(2) else emptyList()
    }
    val gridVideoRows = remember(state.videos, isGridView) {
        if (isGridView) state.videos.chunked(2) else emptyList()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopMediaBar(
            useWordmark = subViewTitle == null, titleText = subViewTitle.orEmpty(), showBack = subViewTitle != null, showHome = subViewTitle != null,
            viewMode = state.viewMode, showViewToggle = true,
            sortConfig = if (subViewTitle != null) state.activeSort else state.globalSort,
            hasLocalSortOverride = subViewTitle != null && state.hasLocalSortOverride,
            isRefreshing = state.isRefreshing,
            searchExpanded = searchExpanded, hasUpdateBadge = hasUpdateBadge, onBack = onCloseSubView, onGoHome = onGoHome,
            onToggleViewMode = onToggleViewMode, onOpenGlobalSort = onOpenGlobalSort, onRefresh = onRefresh,
            onToggleSearch = onToggleSearch, onOpenSettings = onOpenSettings,
        )

        if (searchExpanded) {
            SearchFieldBar(state.searchQuery, "Instant Trie search titles or folders…", onSearchChange)
        }

        LazyColumn(
            state = activeListState,
            reverseLayout = false,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (isGridView) 12.dp else 10.dp),
        ) {
            if (subViewTitle == null && state.searchQuery.isBlank() && state.continueWatching.isNotEmpty()) {
                item(key = "continue_header", contentType = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Continue Watching", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = onClearHistory, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
                            Text("Clear", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary))
                        }
                    }
                }
                item(key = "continue_carousel", contentType = "carousel") {
                    LazyRow(reverseLayout = false, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.continueWatching, key = { "cw_${it.mediaKey}" }, contentType = { "cw_card" }) { video ->
                            val click = remember(video) { { onPlayVideo(video) } }
                            val remove = remember(video) { { onRemoveFromHistory(video) } }
                            ContinueWatchingCard(
                                video = video,
                                onClick = click,
                                onRemoveFromHistory = remove,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (subViewTitle == null) {
                item(key = "tab_chips", contentType = "chips") {
                    LazyRow(reverseLayout = false, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LibraryTab.entries, key = { it.name }, contentType = { "chip" }) { tab ->
                            val selected = state.activeTab == tab && state.searchQuery.isBlank()
                            FilterChip(
                                selected = selected,
                                onClick = { onTabSelected(tab) },
                                label = { Text(tab.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                ),
                                border = FilterChipDefaults.filterChipBorder(true, selected, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            )
                        }
                    }
                }
            }

            when {
                showFolders -> {
                    if (state.folders.isEmpty()) {
                        item(key = "empty_folders") { EmptyLibraryMessage(if (state.isRefreshing) "Scanning local media…" else "No local videos found.") }
                    } else if (isGridView) {
                        itemsIndexed(gridFolderRows, key = { _, pair -> "fgrid_${pair.first().folderPath}" }, contentType = { _, _ -> "folder_grid_row" }) { _, pair ->
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { folder ->
                                    val click = remember(folder) { { onOpenFolder(folder) } }
                                    FolderPosterGridCard(folder = folder, onClick = click, modifier = Modifier.weight(1f))
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.folders, key = { "folder_${it.folderPath}" }, contentType = { "folder" }) { folder ->
                            val click = remember(folder) { { onOpenFolder(folder) } }
                            FolderListItem(folder = folder, onClick = click, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                showSeries -> {
                    if (state.series.isEmpty()) {
                        item(key = "empty_series") { EmptyLibraryMessage("No TV series detected yet. Files matching S01E02, 1x02, or Episode 04 auto-group here.") }
                    } else if (isGridView) {
                        itemsIndexed(gridSeriesRows, key = { _, pair -> "sgrid_${pair.first().seriesName}" }, contentType = { _, _ -> "series_grid_row" }) { _, pair ->
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { series ->
                                    val click = remember(series) { { onOpenSeries(series) } }
                                    SeriesPosterGridCard(series = series, onClick = click, modifier = Modifier.weight(1f))
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.series, key = { "series_${it.seriesName}" }, contentType = { "series" }) { series ->
                            val click = remember(series) { { onOpenSeries(series) } }
                            SeriesListItem(series = series, onClick = click, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                else -> {
                    if (state.videos.isEmpty()) {
                        item(key = "empty_videos") {
                            EmptyLibraryMessage(if (state.searchQuery.isNotBlank()) "No videos match \"${state.searchQuery}\"" else if (state.isRefreshing) "Scanning local videos…" else "No local videos found.")
                        }
                    } else if (isGridView) {
                        itemsIndexed(gridVideoRows, key = { _, pair -> "grid_${pair.first().mediaKey}" }, contentType = { _, _ -> "video_grid_row" }) { _, pair ->
                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                pair.forEach { video ->
                                    VideoPosterGridCard(
                                        video = video,
                                        onClick = { onPlayVideo(video) },
                                        onPlayAsAudio = { onPlayAsAudio(video) },
                                        onAddToQueue = { onAddToQueue(video) },
                                        onFileInfo = { onFileInfo(video) },
                                        onDelete = { onDeleteVideo(video) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    } else {
                        items(state.videos, key = { "vid_${it.mediaKey}" }, contentType = { "video" }) { video ->
                            val click = remember(video) { { onPlayVideo(video) } }
                            VideoListItem(
                                video = video,
                                onClick = click,
                                onPlayAsAudio = { onPlayAsAudio(video) },
                                onAddToQueue = { onAddToQueue(video) },
                                onFileInfo = { onFileInfo(video) },
                                onDelete = { onDeleteVideo(video) },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MusicContentPane(
    state: LibraryUiState,
    listState: LazyListState,
    searchExpanded: Boolean,
    hasUpdateBadge: Boolean,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    onMusicTabSelected: (MusicTab) -> Unit,
    onOpenMusicGroup: (String) -> Unit,
    onCloseMusicGroup: () -> Unit,
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoHome: () -> Unit,
    onPlayTrackAt: (Int) -> Unit,
) {
    val groupTitle = state.selectedMusicGroupTitle
    val musicSubKey = state.selectedMusicGroupKey
    val context = LocalContext.current
    val thumbRepo = remember(context) { (context.applicationContext as AetherApplication).thumbnailRepository }

    val activeMusicListState = if (musicSubKey != null) {
        key(musicSubKey) { rememberLazyListState() }
    } else {
        listState
    }
    LaunchedEffect(musicSubKey, activeMusicListState) {
        if (musicSubKey != null) activeMusicListState.scrollToItem(0)
    }
    LaunchedEffect(activeMusicListState, thumbRepo) {
        snapshotFlow { activeMusicListState.isScrollInProgress }
            .collect { scrolling -> thumbRepo.setFlingPaused(scrolling) }
    }
    DisposableEffect(thumbRepo) {
        onDispose { thumbRepo.setFlingPaused(false) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopMediaBar(
            useWordmark = false,
            titleText = groupTitle ?: "Music",
            showBack = groupTitle != null,
            showHome = true,
            viewMode = state.viewMode,
            showViewToggle = false,
            sortConfig = state.globalSort,
            isRefreshing = state.isRefreshing,
            searchExpanded = searchExpanded,
            hasUpdateBadge = hasUpdateBadge,
            onBack = onCloseMusicGroup,
            onGoHome = onGoHome,
            onToggleViewMode = {},
            onOpenGlobalSort = onOpenGlobalSort,
            onRefresh = onRefresh,
            onToggleSearch = onToggleSearch,
            onOpenSettings = onOpenSettings,
        )
        if (searchExpanded) SearchFieldBar(state.searchQuery, "Instant Trie search songs, albums, or artists…", onSearchChange)

        if (groupTitle == null && state.searchQuery.isBlank()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(MusicTab.entries, key = { it.name }, contentType = { "music_chip" }) { tab ->
                    val selected = state.activeMusicTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { onMusicTabSelected(tab) },
                        label = { Text(tab.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        border = FilterChipDefaults.filterChipBorder(true, selected, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    )
                }
            }
        }

        val showSongs = groupTitle != null || state.searchQuery.isNotBlank() || state.activeMusicTab == MusicTab.SONGS
        LazyColumn(
            state = activeMusicListState,
            reverseLayout = false,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when {
                showSongs -> {
                    if (state.musicTracks.isEmpty()) item(key = "empty_music") { EmptyLibraryMessage(if (state.searchQuery.isNotBlank()) "No music matches \"${state.searchQuery}\"" else "No music files found.") }
                    else itemsIndexed(state.musicTracks, key = { _, track -> "mus_${track.mediaKey}" }, contentType = { _, _ -> "music" }) { index, track ->
                        val click = remember(track, index) { { onPlayTrackAt(index) } }
                        MusicListItem(track = track, onClick = click)
                    }
                }
                state.activeMusicTab == MusicTab.FOLDERS -> {
                    if (state.musicFolders.isEmpty()) item(key = "empty_mfolders") { EmptyLibraryMessage("No music folders found.") }
                    else items(state.musicFolders, key = { "mf_${it.key}" }, contentType = { "mgroup" }) { grp ->
                        MusicGroupListItem(
                            title = grp.title,
                            subtitle = grp.subtitle,
                            albumId = grp.albumId,
                            isFolder = true,
                            onClick = { onOpenMusicGroup(grp.key) },
                        )
                    }
                }
                state.activeMusicTab == MusicTab.ALBUMS -> {
                    if (state.musicAlbums.isEmpty()) item(key = "empty_malbums") { EmptyLibraryMessage("No albums found.") }
                    else items(state.musicAlbums, key = { "ma_${it.key}" }, contentType = { "mgroup" }) { grp ->
                        MusicGroupListItem(
                            title = grp.title,
                            subtitle = grp.subtitle,
                            albumId = grp.albumId,
                            onClick = { onOpenMusicGroup(grp.key) },
                        )
                    }
                }
                state.activeMusicTab == MusicTab.ARTISTS -> {
                    if (state.musicArtists.isEmpty()) item(key = "empty_martists") { EmptyLibraryMessage("No artists found.") }
                    else items(state.musicArtists, key = { "mar_${it.key}" }, contentType = { "mgroup" }) { grp ->
                        MusicGroupListItem(
                            title = grp.title,
                            subtitle = grp.subtitle,
                            albumId = grp.albumId,
                            isArtist = true,
                            onClick = { onOpenMusicGroup(grp.key) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopMediaBar(
    useWordmark: Boolean,
    titleText: String,
    showBack: Boolean,
    showHome: Boolean,
    viewMode: LibraryViewMode,
    showViewToggle: Boolean,
    sortConfig: GlobalSortConfig,
    hasLocalSortOverride: Boolean = false,
    isRefreshing: Boolean,
    searchExpanded: Boolean,
    hasUpdateBadge: Boolean,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // Tier 1: Spacious Title Row (ZERO crushed "Sea..." titles!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showBack) {
                IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
                }
            }
            Box(
                modifier = Modifier.weight(1f).padding(start = 4.dp, end = 6.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (useWordmark) {
                    AetherWordmark()
                } else {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (showHome) {
                IconButton(onClick = onGoHome, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Home, "Home", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                }
            }
            IconButton(onClick = onToggleSearch, modifier = Modifier.size(36.dp)) {
                Icon(if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search, "Search", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
            }
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(20.dp))
                }
                if (hasUpdateBadge) {
                    Box(modifier = Modifier.align(Alignment.TopEnd).offset(x = (-5).dp, y = 5.dp).size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
            }
        }

        // Tier 2: Compact Balanced Toolbar Strip (Sort Pill + View Toggle + Refresh)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50))
                    .clickable(onClick = onOpenGlobalSort)
                    .padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                Text(
                    if (hasLocalSortOverride) "${sortConfig.chipLabel} • Local" else sortConfig.chipLabel,
                    style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.weight(1f))
            if (showViewToggle) {
                val isGrid = viewMode == LibraryViewMode.POSTER_GRID
                val toggleTint = if (isGrid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                val toggleBg = if (isGrid) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer
                val toggleBorder = if (isGrid) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(toggleBg)
                        .border(0.5.dp, toggleBorder, RoundedCornerShape(50))
                        .clickable(onClick = onToggleViewMode)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        if (isGrid) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                        contentDescription = if (isGrid) "Grid view active, tap to switch to List view" else "List view active, tap to switch to Grid view",
                        tint = toggleTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        viewMode.label,
                        style = MaterialTheme.typography.labelMedium.copy(color = toggleTint, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.padding(horizontal = 8.dp).size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
            } else {
                IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun SearchFieldBar(query: String, placeholder: String, onSearchChange: (String) -> Unit) {
    OutlinedTextField(
        value = query, onValueChange = onSearchChange, placeholder = { Text(placeholder) }, singleLine = true,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { onSearchChange("") }) { Icon(Icons.Rounded.Close, "Clear") } },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer, focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
    )
}

@Composable
private fun GlobalSortSheet(
    config: GlobalSortConfig,
    isLocalScope: Boolean,
    hasLocalOverride: Boolean,
    scopeName: String?,
    onSelectField: (GlobalSortField) -> Unit,
    onSelectDirection: (SortDirection) -> Unit,
    onUseGlobalDefault: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (isLocalScope) "Folder Sort" else "Global Sort Order",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        when {
                            isLocalScope && hasLocalOverride -> "Custom sort saved only for ${scopeName ?: "this folder"}. Global sort is unchanged."
                            isLocalScope -> "Currently following Global Sort. Choosing a sort here saves only for this folder."
                            else -> "Updates Library & all folders without a custom local sort."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            if (isLocalScope && hasLocalOverride) {
                TextButton(
                    onClick = { onUseGlobalDefault(); onDismiss() },
                    modifier = Modifier.align(Alignment.Start),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text("Use Global Default", style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = config.direction == SortDirection.ASC, onClick = { onSelectDirection(SortDirection.ASC) }, leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, modifier = Modifier.size(16.dp)) }, label = { Text("Ascending") }, modifier = Modifier.weight(1f))
                FilterChip(selected = config.direction == SortDirection.DESC, onClick = { onSelectDirection(SortDirection.DESC) }, leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(16.dp)) }, label = { Text("Descending") }, modifier = Modifier.weight(1f))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            GlobalSortField.entries.forEach { field ->
                val selected = config.field == field
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectField(field); onDismiss() }.padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(field.label, style = MaterialTheme.typography.titleMedium.copy(color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), modifier = Modifier.weight(1f))
                    if (selected) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun SeriesListItem(series: SeriesGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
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
    Row(modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = series.seriesName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xD0080B12))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text("${series.totalEpisodes}", style = MaterialTheme.typography.labelSmall.copy(color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"))
                }
            } else {
                Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                series.seriesName,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                series.subtitleLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyLibraryMessage(message: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
