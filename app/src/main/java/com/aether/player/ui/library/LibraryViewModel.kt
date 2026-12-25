package com.aether.player.ui.library

import android.app.Application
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
import com.aether.player.core.model.SeriesGroup
import com.aether.player.core.model.SortDirection
import com.aether.player.core.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    FOLDERS("Folders"),
    SERIES("Series"),
    ALL_VIDEOS("All Videos"),
}

enum class BottomNavTab {
    LIBRARY,
    MUSIC,
    NETWORK,
    VAULT,
}

data class LibraryUiState(
    val videos: List<VideoItem> = emptyList(),
    val musicTracks: List<VideoItem> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val series: List<SeriesGroup> = emptyList(),
    val continueWatching: List<VideoItem> = emptyList(),
    val searchQuery: String = "",
    val activeTab: LibraryTab = LibraryTab.FOLDERS,
    val selectedFolderPath: String? = null,
    val selectedFolderName: String? = null,
    val selectedSeriesName: String? = null,
    val globalSort: GlobalSortConfig = GlobalSortConfig(),
    val viewMode: com.aether.player.core.model.LibraryViewMode = com.aether.player.core.model.LibraryViewMode.LIST,
    val isRefreshing: Boolean = false,
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AetherApplication
    private val repo = app.videoRepository
    private val prefs = app.userPreferences

    private val searchQuery = MutableStateFlow("")
    private val activeTab = MutableStateFlow(LibraryTab.FOLDERS)
    private val selectedFolderPath = MutableStateFlow<String?>(null)
    private val selectedSeriesName = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)

    // Prebuilt Trie + Graph index updated strictly off main thread on Dispatchers.Default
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
                if (item.positionMs > 1500L && item.progressFraction < 0.96f) {
                    resumable.add(item)
                }
            }
            // Top-K Min-Heap: O(N log K) Continue Watching without full sort
            val topContinue = TopKMediaHeap.selectTopK(resumable, k = 15) { it.lastPlayedMs }
            val videoTrie = MediaSearchTrie<VideoItem>(
                idSelector = { it.mediaKey },
                textSelector = { "${it.title} ${it.displayName} ${it.folderName}" },
            ).build(videos)
            val musicTrie = MediaSearchTrie<VideoItem>(
                idSelector = { it.mediaKey },
                textSelector = { "${it.title} ${it.displayName} ${it.artist} ${it.folderName}" },
            ).build(music)
            // Single-pass O(N) HashMap Folder & TV Series Index
            val graph = LibraryGraphIndex.build(videos)
            IndexedCatalog(videos, music, topContinue, videoTrie, musicTrie, graph)
        }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<LibraryUiState> = combine(
        indexedCatalogFlow,
        searchQuery,
        activeTab,
        selectedFolderPath,
        selectedSeriesName,
        prefs.globalSort,
        prefs.settings.map { it.libraryViewMode },
        isRefreshing,
    ) { values ->
        val catalog = values[0] as IndexedCatalog
        val query = values[1] as String
        val tab = values[2] as LibraryTab
        val folderPath = values[3] as String?
        val seriesName = values[4] as String?
        val sortConfig = values[5] as GlobalSortConfig
        val viewMode = values[6] as com.aether.player.core.model.LibraryViewMode
        val refreshing = values[7] as Boolean

        // O(L) Trie lookup (zero lag while typing!)
        val matchedVideos = if (query.isBlank()) catalog.allVideos else catalog.videoTrie.search(query)
        val matchedMusic = if (query.isBlank()) catalog.allMusic else catalog.musicTrie.search(query)

        // Apply Global Sort universally across Folders, Folder Contents, Series, All Videos, Music & Search
        val sortedFolders = GlobalMediaSorter.sortFolders(catalog.graph.folders, sortConfig)
        val sortedMusic = GlobalMediaSorter.sortMedia(matchedMusic, sortConfig)

        val scopedVideos = when {
            query.isNotBlank() -> matchedVideos
            folderPath != null -> catalog.graph.videosByFolder[folderPath].orEmpty()
            seriesName != null -> catalog.graph.episodesBySeries[seriesName].orEmpty()
            else -> matchedVideos
        }
        val sortedVideos = GlobalMediaSorter.sortMedia(scopedVideos, sortConfig)

        val folderName = folderPath?.let { path ->
            sortedFolders.firstOrNull { it.folderPath == path }?.folderName ?: path.substringAfterLast('/')
        }

        LibraryUiState(
            videos = sortedVideos,
            musicTracks = sortedMusic,
            folders = sortedFolders,
            series = catalog.graph.series,
            continueWatching = catalog.continueWatching,
            searchQuery = query,
            activeTab = tab,
            selectedFolderPath = folderPath,
            selectedFolderName = folderName,
            selectedSeriesName = seriesName,
            globalSort = sortConfig,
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

    fun refreshLibrary() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            try {
                repo.syncMediaStore()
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

    fun setGlobalSort(field: GlobalSortField, direction: SortDirection) {
        viewModelScope.launch { prefs.setGlobalSort(GlobalSortConfig(field, direction)) }
    }

    fun toggleGlobalSortDirection() {
        val current = uiState.value.globalSort
        viewModelScope.launch { prefs.setGlobalSort(current.copy(direction = current.direction.toggle())) }
    }

    fun toggleViewMode() {
        val next = if (uiState.value.viewMode == com.aether.player.core.model.LibraryViewMode.LIST) {
            com.aether.player.core.model.LibraryViewMode.POSTER_GRID
        } else {
            com.aether.player.core.model.LibraryViewMode.LIST
        }
        viewModelScope.launch { prefs.setLibraryViewMode(next) }
    }
}
