package com.bdixstream.app.ui.viewmodel

import androidx.compose.runtime.Immutable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class ScanState(
    val isScanning: Boolean = false,
    val checkedCount: Int = 0,
    val totalCount: Int = 0,
    val lastScannedName: String = ""
)

@Immutable
data class HomeSections(
    val featured: MediaItemEntity? = null,
    val topRated: List<MediaItemEntity> = emptyList(),
    val movies: List<MediaItemEntity> = emptyList(),
    val series: List<MediaItemEntity> = emptyList(),
    val latestReleases: List<MediaItemEntity> = emptyList(),
    val totalMovieCount: Int = 0,
    val totalSeriesCount: Int = 0
)

@Immutable
data class ActiveServerBanner(
    val activeServer: BdixServerEntity? = null,
    val onlineCount: Int = 0,
    val totalCount: Int = 0,
    val statusText: String = "Connecting..."
)

class MainViewModel(private val repository: BdixRepository) : ViewModel() {

    val servers: StateFlow<List<BdixServerEntity>> = repository.serversFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedia: StateFlow<List<MediaItemEntity>> = repository.allMediaFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<MediaItemEntity>> = repository.continueWatchingFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    // Off-main-thread precomputed Home sections so HomeScreen never sorts/filters during composition
    val homeSections: StateFlow<HomeSections> = allMedia
        .map { items ->
            val topRated = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
            ).take(12)
            val allMovies = items.filter { it.mediaType == MediaType.MOVIE }
            val allSeries = items.filter { it.mediaType == MediaType.TV_SERIES }
            val moviesTop = allMovies.sortedByDescending { it.imdbRating ?: 0.0 }.take(12)
            val seriesTop = allSeries.sortedByDescending { it.imdbRating ?: 0.0 }.take(12)
            val latest = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                    .thenByDescending { it.imdbRating ?: 0.0 }
            ).take(12)
            HomeSections(
                featured = topRated.firstOrNull(),
                topRated = topRated,
                movies = moviesTop,
                series = seriesTop,
                latestReleases = latest,
                totalMovieCount = allMovies.size,
                totalSeriesCount = allSeries.size
            )
        }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeSections())

    // Separate filters for Movies tab, TV Series tab, and Search tab
    private val _moviesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.MOVIE))
    val moviesFilter: StateFlow<LibraryFilter> = _moviesFilter.asStateFlow()

    private val _seriesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.TV_SERIES))
    val seriesFilter: StateFlow<LibraryFilter> = _seriesFilter.asStateFlow()

    private val _searchFilter = MutableStateFlow(LibraryFilter(mediaType = null))
    val searchFilter: StateFlow<LibraryFilter> = _searchFilter.asStateFlow()

    val filteredMovies: StateFlow<List<MediaItemEntity>> = combine(allMedia, _moviesFilter) { items, f ->
        LibraryQueryEngine.applyFilterAndSort(items, f.copy(mediaType = MediaType.MOVIE))
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredSeries: StateFlow<List<MediaItemEntity>> = combine(allMedia, _seriesFilter) { items, f ->
        LibraryQueryEngine.applyFilterAndSort(items, f.copy(mediaType = MediaType.TV_SERIES))
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredSearch: StateFlow<List<MediaItemEntity>> = combine(allMedia, _searchFilter) { items, f ->
        LibraryQueryEngine.applyFilterAndSort(items, f)
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableLanguages: StateFlow<List<String>> = allMedia
        .map { LibraryQueryEngine.availableLanguages(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableGenres: StateFlow<List<String>> = allMedia
        .map { LibraryQueryEngine.availableGenres(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableYears: StateFlow<List<Int>> = allMedia
        .map { LibraryQueryEngine.availableYears(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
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

    // Compact live server status derived off-thread for top bars without recomposing whole NavHost
    val activeServerBanner: StateFlow<ActiveServerBanner> = combine(
        servers,
        settings,
        _scanState,
        _crawlProgress
    ) { srvList, prefs, scan, crawl ->
        val onlineReal = srvList.filter { !it.isDemo && it.status == ServerStatus.ONLINE }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }
        val selected = srvList.firstOrNull { it.id == prefs.activeServerId && it.status == ServerStatus.ONLINE }
            ?: onlineReal.firstOrNull()
            ?: srvList.firstOrNull { it.isDemo && it.status == ServerStatus.ONLINE }

        val pill = when {
            scan.isScanning -> "Scanning ${scan.checkedCount}/${scan.totalCount}..."
            crawl != null && !crawl.isFinished -> "Syncing ${crawl.videosFound}..."
            selected != null && !selected.isDemo -> {
                val ms = selected.latencyMs?.let { " • ${it}ms" }.orEmpty()
                "${selected.name.substringBefore(" (").take(16)}$ms"
            }
            selected != null && selected.isDemo -> "Demo Mode"
            else -> "Offline"
        }
        ActiveServerBanner(
            activeServer = selected,
            onlineCount = onlineReal.size,
            totalCount = srvList.count { !it.isDemo },
            statusText = pill
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActiveServerBanner())

    init {
        viewModelScope.launch {
            repository.initializeIfNeeded()
            // Automatically scan FTP/BDIX servers, pick lowest latency, and sync media on launch!
            runAutoScanAndSync(silent = true)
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

    /**
     * Automatically scans all BDIX servers, selects the lowest-latency connected server,
     * and automatically syncs movies & TV series without any manual action needed.
     */
    fun runAutoScanAndSync(silent: Boolean = false) {
        if (_scanState.value.isScanning || (_crawlProgress.value != null && _crawlProgress.value?.isFinished == false)) return
        viewModelScope.launch {
            _scanState.value = ScanState(isScanning = true, checkedCount = 0, totalCount = servers.value.size)
            val summary = repository.autoScanSelectAndSync(
                onServerChecked = { checked, total, srv ->
                    _scanState.value = ScanState(
                        isScanning = true,
                        checkedCount = checked,
                        totalCount = total,
                        lastScannedName = srv.name
                    )
                },
                onCrawlProgress = { progress ->
                    _crawlProgress.value = if (progress.isFinished) null else progress
                }
            )
            _scanState.value = ScanState(isScanning = false)
            _crawlProgress.value = null

            if (summary.onlineRealServersCount > 0 && summary.selectedServer != null) {
                val ms = summary.selectedServer.latencyMs?.let { " (${it}ms)" }.orEmpty()
                _snackbarMessage.value = "Auto-connected: ${summary.selectedServer.name}$ms • Synced ${summary.syncedTitleCount} titles"
            } else if (!silent) {
                _snackbarMessage.value = "No BDIX servers reachable on this network — using Demo Sandbox or add your custom ISP FTP in Settings"
            }
        }
    }

    fun selectActiveServer(server: BdixServerEntity) {
        viewModelScope.launch {
            val count = repository.selectActiveServerAndSync(server.id) { progress ->
                _crawlProgress.value = if (progress.isFinished) null else progress
            }
            _crawlProgress.value = null
            _snackbarMessage.value = "Switched to ${server.name} • $count titles ready"
        }
    }

    fun probeSingleServer(serverId: String) {
        viewModelScope.launch {
            val probed = repository.probeSingleServer(serverId)
            if (probed != null) {
                _snackbarMessage.value = when (probed.status) {
                    ServerStatus.ONLINE -> "${probed.name}: Connected (${probed.latencyMs ?: 0} ms)"
                    ServerStatus.AUTH_REQUIRED -> "${probed.name}: Login required"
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
                    _crawlProgress.value = if (progress.isFinished) null else progress
                }
                _snackbarMessage.value = "Synced $count titles from ${server.name}"
            }.onFailure { err ->
                _snackbarMessage.value = "Sync failed: ${err.message}"
            }
            _crawlProgress.value = null
        }
    }

    fun enrichLibraryMetadata() {
        if (_enrichProgress.value != null && _enrichProgress.value?.isFinished == false) return
        viewModelScope.launch {
            val count = repository.enrichUnenrichedMedia(limit = 40) { progress ->
                _enrichProgress.value = if (progress.isFinished) null else progress
            }
            _enrichProgress.value = null
            _snackbarMessage.value = if (count > 0) "Enriched $count titles with ratings & posters" else "Library metadata already up to date"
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
                "Connected & auto-synced ${added.name} (${added.latencyMs ?: 0} ms)!"
            } else {
                "Added ${added.name} (${added.status.label})"
            }
        }
    }

    fun deleteServer(serverId: String) {
        viewModelScope.launch {
            repository.deleteServer(serverId)
            _snackbarMessage.value = "Server removed"
        }
    }

    fun toggleDemoServer(enabled: Boolean) {
        viewModelScope.launch {
            repository.setDemoServerEnabled(enabled)
            _snackbarMessage.value = if (enabled) "Demo Sandbox enabled" else "Demo Sandbox hidden"
        }
    }

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch { repository.toggleFavorite(item.id, !item.isFavorite) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.updateSettings(transform) }
    }

    fun clearAllMediaCache() {
        viewModelScope.launch {
            repository.clearAllIndexedMedia()
            _snackbarMessage.value = "Cleared indexed media cache"
        }
    }

    // ---- Tab-Scoped Filter Modifiers ----

    fun updateMoviesFilter(transform: (LibraryFilter) -> LibraryFilter) {
        _moviesFilter.update { transform(it).copy(mediaType = MediaType.MOVIE) }
    }

    fun updateSeriesFilter(transform: (LibraryFilter) -> LibraryFilter) {
        _seriesFilter.update { transform(it).copy(mediaType = MediaType.TV_SERIES) }
    }

    fun updateSearchFilter(transform: (LibraryFilter) -> LibraryFilter) {
        _searchFilter.update(transform)
    }

    fun applyQuickLanguageToSearch(language: String) {
        _searchFilter.value = LibraryFilter(selectedLanguages = setOf(language), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickGenreToSearch(genre: String) {
        _searchFilter.value = LibraryFilter(selectedGenres = setOf(genre), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickServerToSearch(serverId: String) {
        _searchFilter.value = LibraryFilter(serverId = serverId, sortBy = SortOption.IMDB_RATING_DESC)
    }

    class Factory(private val repository: BdixRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
