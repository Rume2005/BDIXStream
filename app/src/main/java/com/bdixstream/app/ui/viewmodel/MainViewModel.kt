package com.bdixstream.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.data.repository.LibraryQueryEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScanState(
    val isScanning: Boolean = false,
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    val lastScannedName: String = ""
)

class MainViewModel(private val repository: BdixRepository) : ViewModel() {

    val servers: StateFlow<List<BdixServerEntity>> = repository.serversFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedia: StateFlow<List<MediaItemEntity>> = repository.allMediaFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<MediaItemEntity>> = repository.continueWatchingFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _filter = MutableStateFlow(LibraryFilter())
    val filter: StateFlow<LibraryFilter> = _filter.asStateFlow()

    val filteredMedia: StateFlow<List<MediaItemEntity>> = combine(allMedia, _filter) { items, f ->
        LibraryQueryEngine.applyFilterAndSort(items, f)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableLanguages: StateFlow<List<String>> = allMedia
        .map { LibraryQueryEngine.availableLanguages(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableGenres: StateFlow<List<String>> = allMedia
        .map { LibraryQueryEngine.availableGenres(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableYears: StateFlow<List<Int>> = allMedia
        .map { LibraryQueryEngine.availableYears(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _networkDiagnostics = MutableStateFlow(NetworkDiagnostics())
    val networkDiagnostics: StateFlow<NetworkDiagnostics> = _networkDiagnostics.asStateFlow()

    private val _scanState = MutableStateFlow(ScanState())
    val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private val _crawlProgress = MutableStateFlow<CrawlProgress?>(null)
    val crawlProgress: StateFlow<CrawlProgress?> = _crawlProgress.asStateFlow()

    private val _enrichProgress = MutableStateFlow<EnrichProgress?>(null)
    val enrichProgress: StateFlow<EnrichProgress?> = _enrichProgress.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.initializeIfNeeded()
        }
        refreshNetworkDiagnostics()
    }

    fun observeMediaById(id: String): Flow<MediaItemEntity?> = repository.observeMediaById(id)

    fun observeEpisodes(mediaId: String): Flow<List<EpisodeEntity>> =
        repository.observeEpisodesForSeries(mediaId)

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun refreshNetworkDiagnostics() {
        viewModelScope.launch {
            _networkDiagnostics.value = repository.fetchNetworkDiagnostics()
        }
    }

    fun scanAllServers() {
        if (_scanState.value.isScanning) return
        viewModelScope.launch {
            _scanState.value = ScanState(isScanning = true, checkedCount = 0, totalCount = servers.value.size)
            val results = repository.scanAllServers { checked, total, server ->
                _scanState.value = ScanState(
                    isScanning = true,
                    checkedCount = checked,
                    totalCount = total,
                    lastScannedName = server.name
                )
            }
            val onlineCount = results.count { it.status == ServerStatus.ONLINE && !it.isDemo }
            _scanState.value = ScanState(isScanning = false, checkedCount = results.size, totalCount = results.size)
            _snackbarMessage.value = if (onlineCount > 0) {
                "Found $onlineCount connected BDIX server${if (onlineCount == 1) "" else "s"} on your ISP!"
            } else {
                "No public BDIX servers responded on this network. Add your ISP FTP URL or use Demo Sandbox."
            }
        }
    }

    fun probeSingleServer(serverId: String) {
        viewModelScope.launch {
            val probed = repository.probeSingleServer(serverId)
            if (probed != null) {
                _snackbarMessage.value = when (probed.status) {
                    ServerStatus.ONLINE -> "${probed.name}: Connected (${probed.latencyMs ?: 0} ms)"
                    ServerStatus.AUTH_REQUIRED -> "${probed.name}: Authentication required"
                    else -> "${probed.name}: Unreachable (${probed.lastError ?: "timeout"})"
                }
            }
        }
    }

    fun syncServer(server: BdixServerEntity) {
        if (_crawlProgress.value != null && _crawlProgress.value?.isFinished == false) return
        viewModelScope.launch {
            runCatching {
                val count = repository.syncServer(server) { progress ->
                    _crawlProgress.value = progress
                }
                _snackbarMessage.value = "Synced $count titles from ${server.name}"
            }.onFailure { err ->
                _snackbarMessage.value = "Sync failed for ${server.name}: ${err.message}"
            }
            _crawlProgress.value = null
        }
    }

    fun syncAllOnlineServers() {
        if (_crawlProgress.value != null && _crawlProgress.value?.isFinished == false) return
        viewModelScope.launch {
            val total = repository.syncAllOnlineServers { progress ->
                _crawlProgress.value = progress
            }
            _crawlProgress.value = null
            _snackbarMessage.value = "Synced $total total titles across connected servers"
        }
    }

    fun enrichLibraryMetadata() {
        if (_enrichProgress.value != null && _enrichProgress.value?.isFinished == false) return
        viewModelScope.launch {
            val count = repository.enrichUnenrichedMedia(limit = 60) { progress ->
                _enrichProgress.value = progress
            }
            _enrichProgress.value = null
            _snackbarMessage.value = if (count > 0) {
                "Enriched metadata & ratings for $count titles"
            } else {
                "All indexed titles are already enriched"
            }
        }
    }

    fun addCustomServer(
        name: String,
        url: String,
        protocol: ServerProtocol,
        ispHint: String,
        username: String?,
        password: String?
    ) {
        viewModelScope.launch {
            val added = repository.addCustomServer(name, url, protocol, ispHint, username, password)
            _snackbarMessage.value = if (added.status == ServerStatus.ONLINE) {
                "Added & connected to ${added.name} (${added.latencyMs ?: 0} ms)!"
            } else {
                "Added ${added.name} (${added.status.label})"
            }
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            repository.deleteServer(serverId)
            _snackbarMessage.value = "Removed server"
        }
    }

    fun toggleDemoServer(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDemoServerEnabled(enabled)
            _snackbarMessage.value = if (enabled) "Demo Sandbox enabled" else "Demo Sandbox hidden"
        }
    }

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(item.id, !item.isFavorite)
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            repository.updateSettings(transform)
        }
    }

    fun clearAllMediaCache() {
        viewModelScope.launch {
            repository.clearAllIndexedMedia()
            _snackbarMessage.value = "Cleared indexed media library"
        }
    }

    // ---- Filter & Sort Actions ----

    fun setMediaType(type: MediaType?) {
        _filter.update { it.copy(mediaType = type) }
    }

    fun setQuery(query: String) {
        _filter.update { it.copy(query = query) }
    }

    fun setSortBy(sortOption: SortOption) {
        _filter.update { it.copy(sortBy = sortOption) }
    }

    fun toggleLanguage(language: String) {
        _filter.update { cur ->
            val next = if (language in cur.selectedLanguages) {
                cur.selectedLanguages - language
            } else {
                cur.selectedLanguages + language
            }
            cur.copy(selectedLanguages = next)
        }
    }

    fun toggleGenre(genre: String) {
        _filter.update { cur ->
            val next = if (genre in cur.selectedGenres) {
                cur.selectedGenres - genre
            } else {
                cur.selectedGenres + genre
            }
            cur.copy(selectedGenres = next)
        }
    }

    fun setSelectedYear(year: Int?) {
        _filter.update { it.copy(selectedYear = year, minYear = null, maxYear = null) }
    }

    fun setYearRange(minYear: Int?, maxYear: Int?) {
        _filter.update { it.copy(selectedYear = null, minYear = minYear, maxYear = maxYear) }
    }

    fun setMinImdbRating(rating: Double?) {
        _filter.update { it.copy(minImdbRating = rating) }
    }

    fun setServerFilter(serverId: String?) {
        _filter.update { it.copy(serverId = serverId) }
    }

    fun setFavoritesOnly(only: Boolean) {
        _filter.update { it.copy(favoritesOnly = only) }
    }

    fun resetFilters() {
        _filter.update { cur ->
            LibraryFilter(mediaType = cur.mediaType, sortBy = cur.sortBy)
        }
    }

    fun applyQuickLanguageFilter(language: String) {
        _filter.value = LibraryFilter(selectedLanguages = setOf(language), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickGenreFilter(genre: String) {
        _filter.value = LibraryFilter(selectedGenres = setOf(genre), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickTypeFilter(type: MediaType, sortOption: SortOption = SortOption.IMDB_RATING_DESC) {
        _filter.value = LibraryFilter(mediaType = type, sortBy = sortOption)
    }

    fun applyQuickServerFilter(serverId: String) {
        _filter.value = LibraryFilter(serverId = serverId, sortBy = SortOption.IMDB_RATING_DESC)
    }

    class Factory(private val repository: BdixRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
