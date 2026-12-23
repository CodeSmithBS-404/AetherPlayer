package com.aether.player.ui.library

import android.Manifest
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import coil3.request.crossfade
import coil3.video.videoFrameMillis
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.LibrarySort
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.VideoItem
import com.aether.player.ui.network.NetworkScreen
import com.aether.player.ui.theme.OledBlack
import com.aether.player.ui.theme.OledBorder
import com.aether.player.ui.theme.OledSurface
import com.aether.player.ui.theme.OledSurfaceContainer
import com.aether.player.ui.theme.OledSurfaceHigh
import com.aether.player.ui.vault.VaultScreen

@Composable
fun LibraryScreen(
    onPlayVideo: (VideoItem) -> Unit,
    onPlayStream: (uri: String, title: String?) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LibraryViewModel = viewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var bottomTab by rememberSaveable { mutableStateOf(BottomNavTab.LIBRARY) }
    var searchExpanded by rememberSaveable { mutableStateOf(false) }

    val requiredPermissions = remember {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun checkHasVideoPermission(): Boolean {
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

    var hasPermission by remember { mutableStateOf(checkHasVideoPermission()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermission = checkHasVideoPermission()
        if (hasPermission) viewModel.refreshLibrary()
    }

    LaunchedEffect(hasPermission) {
        if (hasPermission) viewModel.refreshLibrary()
    }

    // Foreground-only MediaStore observer (zero idle background drain)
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
                        registered = true
                    }
                    hasPermission = checkHasVideoPermission()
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

    val inSubView = state.selectedFolderPath != null || state.selectedSeriesName != null
    BackHandler(enabled = inSubView && bottomTab == BottomNavTab.LIBRARY) {
        viewModel.closeSubView()
    }

    Scaffold(
        containerColor = OledBlack,
        bottomBar = {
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
                    onClick = { bottomTab = BottomNavTab.LIBRARY },
                    icon = { Icon(Icons.Rounded.VideoLibrary, "Library") },
                    label = { Text("Library") },
                    colors = itemColors,
                )
                NavigationBarItem(
                    selected = bottomTab == BottomNavTab.NETWORK,
                    onClick = { bottomTab = BottomNavTab.NETWORK },
                    icon = { Icon(Icons.Rounded.Lan, "Network") },
                    label = { Text("Network") },
                    colors = itemColors,
                )
                NavigationBarItem(
                    selected = bottomTab == BottomNavTab.VAULT,
                    onClick = { bottomTab = BottomNavTab.VAULT },
                    icon = { Icon(Icons.Rounded.Lock, "Vault") },
                    label = { Text("Vault") },
                    colors = itemColors,
                )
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
                BottomNavTab.NETWORK -> NetworkScreen(onPlayStream = onPlayStream)
                BottomNavTab.VAULT -> VaultScreen(onPlayVaultVideo = { uri, title -> onPlayStream(uri, title) })
                BottomNavTab.LIBRARY -> {
                    if (!hasPermission) {
                        PermissionRequestPane(onGrantClick = { permissionLauncher.launch(requiredPermissions) })
                    } else {
                        LibraryContentPane(
                            state = state,
                            searchExpanded = searchExpanded,
                            onToggleSearch = {
                                searchExpanded = !searchExpanded
                                if (!searchExpanded) viewModel.onSearchQueryChange("")
                            },
                            onSearchChange = viewModel::onSearchQueryChange,
                            onTabSelected = viewModel::onTabSelected,
                            onSortSelected = viewModel::setSort,
                            onRefresh = viewModel::refreshLibrary,
                            onOpenFolder = viewModel::openFolder,
                            onOpenSeries = viewModel::openSeries,
                            onCloseSubView = viewModel::closeSubView,
                            onOpenSettings = onOpenSettings,
                            onPlayVideo = onPlayVideo,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryContentPane(
    state: LibraryUiState,
    searchExpanded: Boolean,
    onToggleSearch: () -> Unit,
    onSearchChange: (String) -> Unit,
    onTabSelected: (LibraryTab) -> Unit,
    onSortSelected: (LibrarySort) -> Unit,
    onRefresh: () -> Unit,
    onOpenFolder: (FolderGroup) -> Unit,
    onOpenSeries: (SeriesGroup) -> Unit,
    onCloseSubView: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayVideo: (VideoItem) -> Unit,
) {
    val subViewTitle = state.selectedFolderName ?: state.selectedSeriesName

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (subViewTitle != null) {
                IconButton(onClick = onCloseSubView) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onBackground)
                }
                Spacer(Modifier.width(4.dp))
                Text(subViewTitle, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            } else {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Aether", style = MaterialTheme.typography.headlineSmall.copy(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.ExtraBold))
                    Text("Player", style = MaterialTheme.typography.headlineSmall)
                }
            }
            if (state.isRefreshing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
            } else {
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onToggleSearch) {
                Icon(if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search, "Search", tint = MaterialTheme.colorScheme.onBackground)
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Rounded.Settings, "Settings", tint = MaterialTheme.colorScheme.onBackground)
            }
        }

        if (searchExpanded) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Instant FTS search titles or folders…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (subViewTitle == null && state.searchQuery.isBlank() && state.continueWatching.isNotEmpty()) {
                item(key = "continue_header") {
                    Text("Continue Watching", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                }
                item(key = "continue_carousel") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(state.continueWatching, key = { "cw_${it.mediaKey}" }) { video ->
                            ContinueWatchingCard(video = video, onClick = { onPlayVideo(video) })
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }

            if (subViewTitle == null) {
                item(key = "filter_chips") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(LibraryTab.entries) { tab ->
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
                        item { Spacer(Modifier.width(4.dp)) }
                        items(LibrarySort.entries) { sort ->
                            val selected = state.sort == sort
                            FilterChip(
                                selected = selected,
                                onClick = { onSortSelected(sort) },
                                label = { Text(sort.label) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0x22FFFFFF), selectedLabelColor = Color.White, containerColor = OledSurfaceContainer),
                                border = FilterChipDefaults.filterChipBorder(true, selected, OledBorder, Color(0x44FFFFFF)),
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
                        item { EmptyLibraryMessage(if (state.isRefreshing) "Scanning local videos…" else "No local videos found on this device.") }
                    } else {
                        items(state.folders, key = { "folder_${it.folderPath}" }) { folder ->
                            FolderListItem(folder = folder, onClick = { onOpenFolder(folder) }, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                showSeries -> {
                    if (state.series.isEmpty()) {
                        item { EmptyLibraryMessage("No TV series detected yet. Files matching S01E02, 1x02, or Episode 04 auto-group here.") }
                    } else {
                        items(state.series, key = { "series_${it.seriesName}" }) { series ->
                            SeriesListItem(series = series, onClick = { onOpenSeries(series) }, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                else -> {
                    if (state.videos.isEmpty()) {
                        item {
                            EmptyLibraryMessage(
                                if (state.searchQuery.isNotBlank()) "No videos match \"${state.searchQuery}\""
                                else if (state.isRefreshing) "Scanning local videos…"
                                else "No local videos found.",
                            )
                        }
                    } else {
                        items(state.videos, key = { "vid_${it.mediaKey}" }) { video ->
                            VideoListItem(video = video, onClick = { onPlayVideo(video) }, modifier = Modifier.padding(horizontal = 16.dp))
                        }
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
        Box(
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(OledSurfaceHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (series.previewUri != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(series.previewUri).videoFrameMillis(2000L).crossfade(true).build(),
                    contentDescription = series.seriesName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(Modifier.fillMaxSize().background(Color(0x66000000)))
            }
            Icon(Icons.Rounded.Tv, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(series.seriesName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            val seasonLabel = if (series.seasons.size == 1) "1 season" else "${series.seasons.size} seasons"
            Text("$seasonLabel · ${series.totalEpisodes} episodes", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp))
        }
    }
}

@Composable
private fun EmptyLibraryMessage(message: String) {
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 64.dp, horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(message, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}
