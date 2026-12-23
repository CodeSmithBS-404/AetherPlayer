package com.aether.player.ui.library

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aether.player.AetherApplication
import com.aether.player.core.model.FolderGroup
import com.aether.player.core.model.LibrarySort
import com.aether.player.core.model.VideoItem
import com.aether.player.data.repository.VideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    ALL_VIDEOS("All Videos"),
    FOLDERS("Folders"),
}

enum class BottomNavTab {
    LIBRARY,
    NETWORK,
    VAULT,
}

data class LibraryUiState(
    val videos: List<VideoItem> = emptyList(),
    val folders: List<FolderGroup> = emptyList(),
    val continueWatching: List<VideoItem> = emptyList(),
    val searchQuery: String = "",
    val activeTab: LibraryTab = LibraryTab.FOLDERS,
    val selectedFolderPath: String? = null,
    val selectedFolderName: String? = null,
    val sort: LibrarySort = LibrarySort.DATE_DESC,
    val isRefreshing: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as AetherApplication
    private val repo = app.videoRepository
    private val prefs = app.userPreferences

    private val searchQuery = MutableStateFlow("")
    private val activeTab = MutableStateFlow(LibraryTab.FOLDERS)
    private val selectedFolderPath = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)

    private val filteredVideosFlow = searchQuery
        .debounce(150L)
        .flatMapLatest { query ->
            if (query.isBlank()) repo.observeAllVideos() else repo.searchVideos(query)
        }

    val uiState: StateFlow<LibraryUiState> = combine(
        filteredVideosFlow,
        repo.observeContinueWatching(),
        searchQuery,
        activeTab,
        selectedFolderPath,
        prefs.librarySort,
        isRefreshing,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val rawVideos = values[0] as List<VideoItem>
        @Suppress("UNCHECKED_CAST")
        val continueList = values[1] as List<VideoItem>
        val query = values[2] as String
        val tab = values[3] as LibraryTab
        val folderPath = values[4] as String?
        val sort = values[5] as LibrarySort
        val refreshing = values[6] as Boolean

        val sortedVideos = sortVideos(rawVideos, sort)
        val folders = VideoRepository.groupIntoFolders(sortedVideos)
        val visibleVideos = if (folderPath != null) {
            sortedVideos.filter { it.folderPath == folderPath }
        } else {
            sortedVideos
        }
        val folderName = folderPath?.let { path ->
            folders.firstOrNull { it.folderPath == path }?.folderName ?: path.substringAfterLast('/')
        }

        LibraryUiState(
            videos = visibleVideos,
            folders = folders,
            continueWatching = continueList,
            searchQuery = query,
            activeTab = tab,
            selectedFolderPath = folderPath,
            selectedFolderName = folderName,
            sort = sort,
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

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onTabSelected(tab: LibraryTab) {
        activeTab.value = tab
        if (tab == LibraryTab.ALL_VIDEOS) {
            selectedFolderPath.value = null
        }
    }

    fun openFolder(folder: FolderGroup) {
        selectedFolderPath.value = folder.folderPath
    }

    fun closeFolder() {
        selectedFolderPath.value = null
    }

    fun setSort(sort: LibrarySort) {
        viewModelScope.launch { prefs.setLibrarySort(sort) }
    }

    private fun sortVideos(videos: List<VideoItem>, sort: LibrarySort): List<VideoItem> = when (sort) {
        LibrarySort.DATE_DESC -> videos.sortedByDescending { it.dateModifiedSec }
        LibrarySort.NAME_ASC -> videos.sortedBy { it.title.lowercase() }
        LibrarySort.DURATION_DESC -> videos.sortedByDescending { it.durationMs }
        LibrarySort.SIZE_DESC -> videos.sortedByDescending { it.sizeBytes }
    }
}
