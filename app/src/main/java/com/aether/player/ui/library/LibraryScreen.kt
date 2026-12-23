package com.aether.player.ui.library

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.video.videoFrameMillis
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import com.aether.player.core.update.AppUpdater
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
import kotlinx.coroutines.launch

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
    val scope = rememberCoroutineScope()

    var bottomTab by rememberSaveable { mutableStateOf(BottomNavTab.LIBRARY) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var hasUpdateBadge by remember { mutableStateOf(false) }

    val libraryListState = rememberLazyListState()
    val musicListState = rememberLazyListState()

    // Non-blocking background check for update badge on Settings icon
    LaunchedEffect(Unit) {
        AppUpdater.checkForUpdate().onSuccess { info ->
            hasUpdateBadge = info.isUpdateAvailable
        }
    }

    // Apply FLAG_SECURE whenever Private Vault tab is visible so screenshots/Recents are blocked
    DisposableEffect(bottomTab, activity) {
        if (bottomTab == BottomNavTab.VAULT) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            if (bottomTab == BottomNavTab.VAULT) {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
    }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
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
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermission = checkHasMediaPermission()
        if (hasPermission) viewModel.refreshLibrary()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) viewModel.refreshLibrary()
    }

    DisposableEffect(lifecycleOwner, hasPermission) {
        if (!hasPermission) return@DisposableEffect onDispose {}
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { viewModel.refreshLibrary() }
        }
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
                    if (registered) {
                        context.contentResolver.unregisterContentObserver(observer)
                        registered = false
                    }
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
        val alreadyRoot = bottomTab == BottomNavTab.LIBRARY &&
            state.selectedFolderPath == null &&
            state.selectedSeriesName == null &&
            !searchExpanded &&
            state.searchQuery.isBlank()
        AudioQueueManager.collapseFullPlayer()
        bottomTab = BottomNavTab.LIBRARY
        viewModel.closeSubView()
        if (searchExpanded || state.searchQuery.isNotBlank()) {
            searchExpanded = false
            viewModel.onSearchQueryChange("")
        }
        if (alreadyRoot) {
            scope.launch { libraryListState.animateScrollToItem(0) }
        }
    }

    fun goAudioHome() {
        val wasExpanded = audioState.isExpanded
        AudioQueueManager.collapseFullPlayer()
        if (bottomTab == BottomNavTab.MUSIC && !wasExpanded) {
            scope.launch { musicListState.animateScrollToItem(0) }
        }
        bottomTab = BottomNavTab.MUSIC
    }

    val inSubView = state.selectedFolderPath != null || state.selectedSeriesName != null
    BackHandler(enabled = audioState.isExpanded) {
        AudioQueueManager.collapseFullPlayer()
    }
    BackHandler(enabled = !audioState.isExpanded && inSubView && bottomTab == BottomNavTab.LIBRARY) {
        viewModel.closeSubView()
    }

    Box(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Scaffold(
            containerColor = OledBlack,
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth().background(OledBlack)) {
                    // Persistent Audio Mini-Player above bottom navigation bar
                    if (audioState.currentTrack != null && !audioState.isExpanded) {
                        AudioMiniPlayerBar()
                    }
                    NavigationBar(
                        containerColor = OledSurface,
                        tonalElevation = 0.dp,
                        modifier = Modifier.border(0.5.dp, OledBorder),
                    ) {
                        val itemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomNavTab.LIBRARY,
                            onClick = { goVideoHome() },
                            icon = { Icon(Icons.Rounded.VideoLibrary, "Library") },
                            label = { Text("Library") },
                            colors = itemColors,
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomNavTab.MUSIC,
                            onClick = { goAudioHome() },
                            icon = { Icon(Icons.Rounded.LibraryMusic, "Music") },
                            label = { Text("Music") },
                            colors = itemColors,
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomNavTab.NETWORK,
                            onClick = {
                                AudioQueueManager.collapseFullPlayer()
                                bottomTab = BottomNavTab.NETWORK
                            },
                            icon = { Icon(Icons.Rounded.Lan, "Network") },
                            label = { Text("Network") },
                            colors = itemColors,
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomNavTab.VAULT,
                            onClick = {
                                AudioQueueManager.collapseFullPlayer()
                                bottomTab = BottomNavTab.VAULT
                            },
                            icon = { Icon(Icons.Rounded.Lock, "Vault") },
                            label = { Text("Vault") },
                            colors = itemColors,
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .background(OledBlack),
            ) {
                when (bottomTab) {
                    BottomNavTab.NETWORK -> NetworkScreen(
                        onPlayStream = { uri, title ->
                            PlayerActivity.launchStream(context = context, uri = uri, title = title)
                        },
                    )
                    BottomNavTab.VAULT -> VaultScreen()
                    BottomNavTab.MUSIC -> {
                        if (!hasPermission) {
                            PermissionRequestPane(onGrantClick = { permissionLauncher.launch(requiredPermissions) })
                        } else {
                            MusicContentPane(
                                state = state,
                                listState = musicListState,
                                searchExpanded = searchExpanded,
                                hasUpdateBadge = hasUpdateBadge,
                                onToggleSearch = {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) viewModel.onSearchQueryChange("")
                                },
                                onSearchChange = viewModel::onSearchQueryChange,
                                onOpenGlobalSort = { showSortSheet = true },
                                onRefresh = viewModel::refreshLibrary,
                                onOpenSettings = onOpenSettings,
                                onGoHome = { goVideoHome() },
                                onPlayTrackAt = { idx ->
                                    AudioQueueManager.playMusicQueue(
                                        context = context,
                                        tracks = state.musicTracks,
                                        startIndex = idx,
                                        expand = false,
                                    )
                                },
                            )
                        }
                    }
                    BottomNavTab.LIBRARY -> {
                        if (!hasPermission) {
                            PermissionRequestPane(onGrantClick = { permissionLauncher.launch(requiredPermissions) })
                        } else {
                            LibraryContentPane(
                                state = state,
                                listState = libraryListState,
                                searchExpanded = searchExpanded,
                                hasUpdateBadge = hasUpdateBadge,
                                onToggleSearch = {
                                    searchExpanded = !searchExpanded
                                    if (!searchExpanded) viewModel.onSearchQueryChange("")
                                },
                                onSearchChange = viewModel::onSearchQueryChange,
                                onTabSelected = viewModel::onTabSelected,
                                onOpenGlobalSort = { showSortSheet = true },
                                onRefresh = viewModel::refreshLibrary,
                                onOpenFolder = viewModel::openFolder,
                                onOpenSeries = viewModel::openSeries,
                                onCloseSubView = viewModel::closeSubView,
                                onGoHome = { goVideoHome() },
                                onOpenSettings = onOpenSettings,
                                onPlayVideo = { video ->
                                    AudioQueueManager.setVideoPlaylist(state.videos)
                                    PlayerActivity.launchVideo(context, video)
                                },
                            )
                        }
                    }
                }
            }
        }

        // Full-Screen Audio Interface overlay with synced .lrc lyrics & reorderable Up Next queue
        AudioPlayerOverlay(
            onGoHome = { goVideoHome() },
            modifier = Modifier.fillMaxSize(),
        )
    }

    if (showSortSheet) {
        GlobalSortSheet(
            config = state.globalSort,
            onSelectField = { field -> viewModel.setGlobalSort(field, state.globalSort.direction) },
            onSelectDirection = { dir -> viewModel.setGlobalSort(state.globalSort.field, dir) },
            onDismiss = { showSortSheet = false },
        )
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
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (FolderGroup) -> Unit,
    onOpenSeries: (SeriesGroup) -> Unit,
    onCloseSubView: () -> Unit,
    onGoHome: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
) {
    val subViewTitle = state.selectedFolderName ?: state.selectedSeriesName

    Column(modifier = Modifier.fillMaxSize()) {
        TopMediaBar(
            useWordmark = subViewTitle == null,
            titleText = subViewTitle.orEmpty(),
            showBack = subViewTitle != null,
            showHome = subViewTitle != null,
            sortConfig = state.globalSort,
            isRefreshing = state.isRefreshing,
            searchExpanded = searchExpanded,
            hasUpdateBadge = hasUpdateBadge,
            onBack = onCloseSubView,
            onGoHome = onGoHome,
            onOpenGlobalSort = onOpenGlobalSort,
            onRefresh = onRefresh,
            onToggleSearch = onToggleSearch,
            onOpenSettings = onOpenSettings,
        )

        if (searchExpanded) {
            SearchFieldBar(
                query = state.searchQuery,
                placeholder = "Instant Trie search titles or folders…",
                onSearchChange = onSearchChange,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (subViewTitle == null && state.searchQuery.isBlank() && state.continueWatching.isNotEmpty()) {
                item(key = "continue_header", contentType = "header") {
                    Text("Continue Watching", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                }
                item(key = "continue_carousel", contentType = "carousel") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.continueWatching, key = { "cw_${it.mediaKey}" }, contentType = { "cw_card" }) { video ->
                            val click = remember(video.mediaKey) { { onPlayVideo(video) } }
                            ContinueWatchingCard(video = video, onClick = click)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (subViewTitle == null) {
                item(key = "tab_chips", contentType = "chips") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LibraryTab.entries, key = { it.name }, contentType = { "chip" }) { tab ->
                            val selected = state.activeTab == tab && state.searchQuery.isBlank()
                            FilterChip(
                                selected = selected,
                                onClick = { onTabSelected(tab) },
                                label = { Text(tab.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                    containerColor = OledSurfaceContainer,
                                ),
                                border = FilterChipDefaults.filterChipBorder(true, selected, OledBorder, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            )
                        }
                    }
                }
            }

            val showFolders = subViewTitle == null && state.activeTab == LibraryTab.FOLDERS && state.searchQuery.isBlank()
            val showSeries = subViewTitle == null && state.activeTab == LibraryTab.SERIES && state.searchQuery.isBlank()

            when {
                showFolders -> {
                    if (state.folders.isEmpty()) {
                        item(key = "empty_folders", contentType = "empty") {
                            EmptyLibraryMessage(if (state.isRefreshing) "Scanning local media…" else "No local videos found.")
                        }
                    } else {
                        items(state.folders, key = { "folder_${it.folderPath}" }, contentType = { "folder" }) { folder ->
                            val click = remember(folder.folderPath) { { onOpenFolder(folder) } }
                            FolderListItem(folder = folder, onClick = click, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                showSeries -> {
                    if (state.series.isEmpty()) {
                        item(key = "empty_series", contentType = "empty") {
                            EmptyLibraryMessage("No TV series detected yet. Files matching S01E02, 1x02, or Episode 04 auto-group here.")
                        }
                    } else {
                        items(state.series, key = { "series_${it.seriesName}" }, contentType = { "series" }) { series ->
                            val click = remember(series.seriesName) { { onOpenSeries(series) } }
                            SeriesListItem(series = series, onClick = click, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                else -> {
                    if (state.videos.isEmpty()) {
                        item(key = "empty_videos", contentType = "empty") {
                            EmptyLibraryMessage(
                                if (state.searchQuery.isNotBlank()) "No videos match \"${state.searchQuery}\""
                                else if (state.isRefreshing) "Scanning local videos…"
                                else "No local videos found.",
                            )
                        }
                    } else {
                        items(state.videos, key = { "vid_${it.mediaKey}" }, contentType = { "video" }) { video ->
                            val click = remember(video.mediaKey) { { onPlayVideo(video) } }
                            VideoListItem(video = video, onClick = click, modifier = Modifier.padding(horizontal = 16.dp))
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
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onGoHome: () -> Unit,
    onPlayTrackAt: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        TopMediaBar(
            useWordmark = false,
            titleText = "Music",
            showBack = false,
            showHome = true,
            sortConfig = state.globalSort,
            isRefreshing = state.isRefreshing,
            searchExpanded = searchExpanded,
            hasUpdateBadge = hasUpdateBadge,
            onBack = {},
            onGoHome = onGoHome,
            onOpenGlobalSort = onOpenGlobalSort,
            onRefresh = onRefresh,
            onToggleSearch = onToggleSearch,
            onOpenSettings = onOpenSettings,
        )

        if (searchExpanded) {
            SearchFieldBar(
                query = state.searchQuery,
                placeholder = "Instant Trie search songs or artists…",
                onSearchChange = onSearchChange,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.musicTracks.isEmpty()) {
                item(key = "empty_music", contentType = "empty") {
                    EmptyLibraryMessage(
                        if (state.searchQuery.isNotBlank()) "No music matches \"${state.searchQuery}\""
                        else "No music files found. Audio tracks (.mp3, .flac, .m4a, .opus, .wav) auto-continue in the background when you switch apps.",
                    )
                }
            } else {
                itemsIndexed(state.musicTracks, key = { _, track -> "mus_${track.mediaKey}" }, contentType = { _, _ -> "music" }) { index, track ->
                    val click = remember(track.mediaKey, index) { { onPlayTrackAt(index) } }
                    MusicListItem(track = track, onClick = click)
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
    sortConfig: GlobalSortConfig,
    isRefreshing: Boolean,
    searchExpanded: Boolean,
    hasUpdateBadge: Boolean,
    onBack: () -> Unit,
    onGoHome: () -> Unit,
    onOpenGlobalSort: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
        }
        Box(modifier = Modifier.weight(1f).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
            if (useWordmark) {
                AetherWordmark()
            } else {
                Text(titleText, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        if (showHome) {
            IconButton(onClick = onGoHome, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Home, "Home", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }

        // Prominent Global Sort Chip
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(OledSurfaceContainer)
                .border(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), RoundedCornerShape(50))
                .clickable(onClick = onOpenGlobalSort)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, "Global Sort", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
            Text(sortConfig.chipLabel, style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.primary, fontSize = 11.sp), maxLines = 1)
        }

        if (isRefreshing) {
            CircularProgressIndicator(modifier = Modifier.padding(horizontal = 8.dp).size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
        } else {
            IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Refresh, "Refresh", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
            }
        }
        IconButton(onClick = onToggleSearch, modifier = Modifier.size(36.dp)) {
            Icon(if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search, "Search", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(19.dp))
        }
        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onOpenSettings, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(19.dp))
            }
            if (hasUpdateBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-6).dp, y = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
private fun SearchFieldBar(
    query: String,
    placeholder: String,
    onSearchChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onSearchChange,
        placeholder = { Text(placeholder) },
        singleLine = true,
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onSearchChange("") }) { Icon(Icons.Rounded.Close, "Clear") }
            }
        },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = OledSurfaceContainer,
            unfocusedContainerColor = OledSurfaceContainer,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = OledBorder,
        ),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 10.dp),
    )
}

@Composable
private fun GlobalSortSheet(
    config: GlobalSortConfig,
    onSelectField: (GlobalSortField) -> Unit,
    onSelectDirection: (SortDirection) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = OledSurfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Global Sort Order", style = MaterialTheme.typography.titleLarge)
            Text("Applies instantly to Folders, All Videos, Music, and Search.", style = MaterialTheme.typography.bodyMedium)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = config.direction == SortDirection.ASC,
                    onClick = { onSelectDirection(SortDirection.ASC) },
                    leadingIcon = { Icon(Icons.Rounded.ArrowUpward, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Ascending") },
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = config.direction == SortDirection.DESC,
                    onClick = { onSelectDirection(SortDirection.DESC) },
                    leadingIcon = { Icon(Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Descending") },
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(color = OledBorder)

            GlobalSortField.entries.forEach { field ->
                val selected = config.field == field
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectField(field); onDismiss() }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = field.label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesListItem(
    series: SeriesGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(series.previewUri) {
        series.previewUri?.let { uri ->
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
            .clip(RoundedCornerShape(14.dp))
            .background(OledSurfaceContainer)
            .border(0.5.dp, OledBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(OledSurfaceHigh), contentAlignment = Alignment.Center) {
            if (request != null) {
                AsyncImage(model = request, contentDescription = series.seriesName, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            }
            Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(series.seriesName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            Text(series.subtitleLabel, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp))
        }
    }
}

@Composable
private fun EmptyLibraryMessage(message: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
