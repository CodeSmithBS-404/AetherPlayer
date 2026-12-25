package com.aether.player.ui.library

import android.app.Application
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.player.AetherApplication
import com.aether.player.core.dsa.GlobalMediaSorter
import com.aether.player.core.dsa.LibraryGraphIndex
import com.aether.player.core.dsa.MediaSearchTrie
import com.aether.player.core.dsa.TopKMediaHeap
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.GlobalSortConfig
import com.aether.player.core.model.GlobalSortField
import com.aether.player.core.model.LibraryViewMode
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import com.aether.player.core.util.NaturalSortComparator
import com.aether.player.data.local.FolderSortOverrideEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class LibraryTab(val label: String) {
    FOLDERS("Folders"),
    SERIES("Series"),
    ALL_VIDEOS("All Videos"),
}

enum class MusicTab(val label: String) {
    SONGS("Songs"),
    FOLDERS("Folders"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
}

enum class BottomNavTab {
    LIBRARY,
    MUSIC,
    NETWORK,
    VAULT,
}

@Immutable
data class MusicGroup(
    val key: String,
    val title: String,
    val subtitle: String,
    val albumId: Long = 0L,
    val trackCount: Int = 0,
)

@Immutable
data class LibraryUiState(
    val videos: List<VideoItem> = emptyList(),
    val musicTracks: List<VideoItem> = emptyList(),
    val musicFolders: List<MusicGroup> = emptyList(),
    val musicAlbums: List<MusicGroup> = emptyList(),
    val musicArtists: List<MusicGroup> = emptyList(),
    val activeMusicTab: MusicTab = MusicTab.SONGS,
    val selectedMusicGroupKey: String? = null,
    val selectedMusicGroupTitle: String? = null,
    val folders: List<FolderGroup> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val continueWatching: List<VideoItem> = emptyList(),
    val searchQuery: String = "",
    val activeTab: LibraryTab = LibraryTab.FOLDERS,
    val selectedFolderPath: String? = null,
    val selectedFolderName: String? = null,
    val selectedSeriesName: String? = null,
    val globalSort: GlobalSortConfig = GlobalSortConfig(),
    val activeSort: GlobalSortConfig = GlobalSortConfig(),
    val hasLocalSortOverride: Boolean = false,
    val viewMode: LibraryViewMode = LibraryViewMode.LIST,
    val isRefreshing: Boolean = false,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AetherApplication
    private val repo = app.videoRepository
    private val prefs = app.userPreferences
    private val thumbRepo = app.thumbnailRepository
    private val folderSortDao = app.database.folderSortDao()

    private val searchQuery = MutableStateFlow("")
    private val activeTab = MutableStateFlow(LibraryTab.FOLDERS)
    private val activeMusicTab = MutableStateFlow(MusicTab.SONGS)
    private val selectedMusicGroupKey = MutableStateFlow<String?>(null)
    private val selectedFolderPath = MutableStateFlow<String?>(null)
    private val selectedSeriesName = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)

    private data class IndexedCatalog(
        val allVideos: List<VideoItem>,
        val allMusic: List<VideoItem>,
        val continueWatching: List<VideoItem>,
        val videoTrie: MediaSearchTrie<VideoItem>,
        val musicTrie: MediaSearchTrie<VideoItem>,
        val graph: com.aether.player.core.dsa.LibraryGraphSnapshot,
    )

    private val indexedCatalogFlow = repo.observeAllMedia()
        .map { allMedia ->
            val videos = ArrayList<VideoItem>(allMedia.size)
            val music = ArrayList<VideoItem>()
            val resumable = ArrayList<VideoItem>()
            for (item in allMedia) {
                if (item.isAudioOnly) {
                    music.add(item)
                } else {
                    videos.add(item)
                }
                if (!item.isAudioOnly && item.positionMs > 1500L && item.progressFraction < 0.96f) {
                    resumable.add(item)
                }
            }
            val topContinue = TopKMediaHeap.selectTopK(resumable, k = 15) { it.lastPlayedMs }
            val videoTrie = MediaSearchTrie<VideoItem>(
                idSelector = { it.mediaKey },
                textSelector = { "${it.title} ${it.displayName} ${it.folderName}" },
            ).build(videos)
            val musicTrie = MediaSearchTrie<VideoItem>(
                idSelector = { it.mediaKey },
                textSelector = { "${it.title} ${it.artist} ${it.album} ${it.displayName}" },
            ).build(music)
            val graph = LibraryGraphIndex.build(videos)
            IndexedCatalog(videos, music, topContinue, videoTrie, musicTrie, graph)
        }
        .flowOn(Dispatchers.Default)

    private val sortOverridesMapFlow = folderSortDao.observeAll()
        .map { rows ->
            rows.associate { row ->
                val field = GlobalSortField.entries.firstOrNull { it.name == row.sortField } ?: GlobalSortField.NAME
                val dir = if (row.ascending) SortDirection.ASC else SortDirection.DESC
                row.folderKey to GlobalSortConfig(field, dir)
            }
        }
        .flowOn(Dispatchers.Default)

    private val globalSortFlow = prefs.settings.map { it.globalSort }
    private val viewModeFlow = prefs.settings.map { it.libraryViewMode }

    val uiState: StateFlow<LibraryUiState> = combine(
        indexedCatalogFlow,
        searchQuery,
        activeTab,
        activeMusicTab,
        selectedMusicGroupKey,
        selectedFolderPath,
        selectedSeriesName,
        globalSortFlow,
        viewModeFlow,
        isRefreshing,
        sortOverridesMapFlow,
    ) { values ->
        val catalog = values[0] as IndexedCatalog
        val query = values[1] as String
        val tab = values[2] as LibraryTab
        val musicTab = values[3] as MusicTab
        val musicGroupKey = values[4] as String?
        val folderPath = values[5] as String?
        val seriesName = values[6] as String?
        val globalSort = values[7] as GlobalSortConfig
        val viewMode = values[8] as LibraryViewMode
        val refreshing = values[9] as Boolean
        @Suppress("UNCHECKED_CAST")
        val overrides = values[10] as Map<String, GlobalSortConfig>

        // O(L) Trie lookup off main thread
        val matchedVideos = if (query.isBlank()) catalog.allVideos else catalog.videoTrie.search(query)
        val matchedMusic = if (query.isBlank()) catalog.allMusic else catalog.musicTrie.search(query)

        val sortedFolders = GlobalMediaSorter.sortFolders(catalog.graph.folders, globalSort)
        val sortedAllMusic = GlobalMediaSorter.sortMedia(matchedMusic, globalSort)

        val scopedMusic = when {
            query.isNotBlank() || musicGroupKey == null -> sortedAllMusic
            musicTab == MusicTab.FOLDERS -> sortedAllMusic.filter { it.folderPath == musicGroupKey }
            musicTab == MusicTab.ALBUMS -> sortedAllMusic.filter { (it.album.ifBlank { "Unknown Album" }) == musicGroupKey }
            musicTab == MusicTab.ARTISTS -> sortedAllMusic.filter { (it.artist.ifBlank { "Unknown Artist" }) == musicGroupKey }
            else -> sortedAllMusic
        }

        val musicFolders = sortedAllMusic.groupBy { it.folderPath }.entries.map { (path, tracks) ->
            val name = tracks.firstOrNull()?.folderName ?: path.substringAfterLast('/')
            MusicGroup(
                key = path,
                title = name.ifBlank { "Audio" },
                subtitle = "${tracks.size} track${if (tracks.size == 1) "" else "s"}",
                albumId = tracks.firstOrNull { it.albumId > 0L }?.albumId ?: 0L,
                trackCount = tracks.size,
            )
        }.let { list ->
            if (globalSort.direction == SortDirection.ASC) list.sortedWith { a, b -> NaturalSortComparator.compare(a.title, b.title) }
            else list.sortedWith { a, b -> NaturalSortComparator.compare(b.title, a.title) }
        }

        val musicAlbums = sortedAllMusic.groupBy { it.album.ifBlank { "Unknown Album" } }.entries.map { (album, tracks) ->
            val artist = tracks.firstOrNull()?.artist.orEmpty().ifBlank { "Various Artists" }
            MusicGroup(
                key = album,
                title = album,
                subtitle = "$artist · ${tracks.size} track${if (tracks.size == 1) "" else "s"}",
                albumId = tracks.firstOrNull { it.albumId > 0L }?.albumId ?: 0L,
                trackCount = tracks.size,
            )
        }.let { list ->
            if (globalSort.direction == SortDirection.ASC) list.sortedWith { a, b -> NaturalSortComparator.compare(a.title, b.title) }
            else list.sortedWith { a, b -> NaturalSortComparator.compare(b.title, a.title) }
        }

        val musicArtists = sortedAllMusic.groupBy { it.artist.ifBlank { "Unknown Artist" } }.entries.map { (artist, tracks) ->
            val albumsCount = tracks.map { it.album.ifBlank { "Unknown" } }.distinct().size
            MusicGroup(
                key = artist,
                title = artist,
                subtitle = "$albumsCount album${if (albumsCount == 1) "" else "s"} · ${tracks.size} track${if (tracks.size == 1) "" else "s"}",
                albumId = tracks.firstOrNull { it.albumId > 0L }?.albumId ?: 0L,
                trackCount = tracks.size,
            )
        }.let { list ->
            if (globalSort.direction == SortDirection.ASC) list.sortedWith { a, b -> NaturalSortComparator.compare(a.title, b.title) }
            else list.sortedWith { a, b -> NaturalSortComparator.compare(b.title, a.title) }
        }

        val musicGroupTitle = when {
            musicGroupKey == null -> null
            musicTab == MusicTab.FOLDERS -> musicFolders.firstOrNull { it.key == musicGroupKey }?.title ?: musicGroupKey.substringAfterLast('/')
            else -> musicGroupKey
        }

        val scopedVideos = when {
            query.isNotBlank() -> matchedVideos
            folderPath != null -> catalog.graph.videosByFolder[folderPath].orEmpty()
            seriesName != null -> catalog.graph.episodesBySeries[seriesName].orEmpty()
            else -> matchedVideos
        }

        val folderName = folderPath?.let { path ->
            sortedFolders.firstOrNull { it.folderPath == path }?.folderName ?: path.substringAfterLast('/')
        }

        // Independent persistent local folder/series sort override — inherits Global Sort (Name ↑ natural) by default!
        val activeOverrideKey = when {
            folderPath != null -> "folder:$folderPath"
            seriesName != null -> "series:$seriesName"
            else -> null
        }
        val localOverride = activeOverrideKey?.let { overrides[it] }
        val activeSort = localOverride ?: globalSort
        val sortedVideos = GlobalMediaSorter.sortMedia(scopedVideos, activeSort)

        LibraryUiState(
            videos = sortedVideos,
            musicTracks = scopedMusic,
            musicFolders = musicFolders,
            musicAlbums = musicAlbums,
            musicArtists = musicArtists,
            activeMusicTab = musicTab,
            selectedMusicGroupKey = musicGroupKey,
            selectedMusicGroupTitle = musicGroupTitle,
            folders = sortedFolders,
            series = catalog.graph.series,
            continueWatching = catalog.continueWatching,
            searchQuery = query,
            activeTab = tab,
            selectedFolderPath = folderPath,
            selectedFolderName = folderName,
            selectedSeriesName = seriesName,
            globalSort = globalSort,
            activeSort = activeSort,
            hasLocalSortOverride = localOverride != null,
            viewMode = viewMode,
            isRefreshing = refreshing,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = LibraryUiState(),
        )

    fun refreshLibrary(force: Boolean = false) {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                withContext(Dispatchers.IO) {
                    val currentVersion = runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            MediaStore.getVersion(app, MediaStore.VOLUME_EXTERNAL)
                        } else {
                            MediaStore.getVersion(app)
                        }
                    }.getOrDefault("")
                    val lastVersion = prefs.getLastMediaStoreVersion()
                    val existingEmpty = repo.observeAllMedia().first().isEmpty()
                    if (force || existingEmpty || currentVersion.isBlank() || currentVersion != lastVersion) {
                        repo.syncMediaStore()
                        if (currentVersion.isNotBlank()) prefs.setLastMediaStoreVersion(currentVersion)
                        val activeUris = repo.observeVideosOnly().first().mapTo(HashSet()) { it.contentUri }
                        thumbRepo.pruneOrphans(activeUris)
                    }
                }
            } finally {
                isRefreshing.value = false
            }
        }
    }

    fun onSearchQueryChange(query: String) { searchQuery.value = query }

    fun onTabSelected(tab: LibraryTab) {
        activeTab.value = tab
        selectedFolderPath.value = null
        selectedSeriesName.value = null
    }

    fun onMusicTabSelected(tab: MusicTab) {
        activeMusicTab.value = tab
        selectedMusicGroupKey.value = null
    }

    fun openMusicGroup(key: String) { selectedMusicGroupKey.value = key }
    fun closeMusicGroup() { selectedMusicGroupKey.value = null }

    fun openFolder(folder: FolderGroup) {
        selectedSeriesName.value = null
        selectedFolderPath.value = folder.folderPath
    }

    fun openSeries(series: SeriesGroup) {
        selectedFolderPath.value = null
        selectedSeriesName.value = series.seriesName
    }

    fun closeSubView() {
        selectedFolderPath.value = null
        selectedSeriesName.value = null
    }

    private fun currentScopeOverrideKey(): String? = when {
        selectedFolderPath.value != null -> "folder:${selectedFolderPath.value}"
        selectedSeriesName.value != null -> "series:${selectedSeriesName.value}"
        else -> null
    }

    /**
     * Updates Global Sort when at Library root, OR saves an independent persistent local override
     * in Room DB when inside a specific folder/series — NEVER mutating Global Sort!
     */
    fun applySortField(field: GlobalSortField) {
        val overrideKey = currentScopeOverrideKey()
        val dir = uiState.value.activeSort.direction
        if (overrideKey != null) {
            viewModelScope.launch(Dispatchers.IO) {
                folderSortDao.upsert(FolderSortOverrideEntity(overrideKey, field.name, dir == SortDirection.ASC))
            }
        } else {
            viewModelScope.launch { prefs.setGlobalSort(GlobalSortConfig(field, dir)) }
        }
    }

    fun applySortDirection(direction: SortDirection) {
        val overrideKey = currentScopeOverrideKey()
        val field = uiState.value.activeSort.field
        if (overrideKey != null) {
            viewModelScope.launch(Dispatchers.IO) {
                folderSortDao.upsert(FolderSortOverrideEntity(overrideKey, field.name, direction == SortDirection.ASC))
            }
        } else {
            viewModelScope.launch { prefs.setGlobalSort(GlobalSortConfig(field, direction)) }
        }
    }

    fun useGlobalDefaultSortForCurrentFolder() {
        val overrideKey = currentScopeOverrideKey() ?: return
        viewModelScope.launch(Dispatchers.IO) {
            folderSortDao.delete(overrideKey)
        }
    }

    fun clearAllWatchHistory() {
        viewModelScope.launch { repo.clearAllWatchHistory() }
    }

    fun removeFromWatchHistory(mediaKey: String) {
        viewModelScope.launch { repo.removeFromWatchHistory(mediaKey) }
    }

    fun toggleViewMode() {
        val next = if (uiState.value.viewMode == LibraryViewMode.LIST) {
            LibraryViewMode.POSTER_GRID
        } else {
            LibraryViewMode.LIST
        }
        viewModelScope.launch { prefs.setLibraryViewMode(next) }
    }
}
