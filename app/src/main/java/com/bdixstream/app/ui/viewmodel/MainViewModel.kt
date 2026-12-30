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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

    val homeSections: StateFlow<HomeSections> = allMedia
        .map { items ->
            val sortedRecent = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.addedAt }
                    .thenByDescending { it.releaseYear ?: 0 }
            )
            val topRated = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
            ).take(12)
            val allMovies = items.filter { it.mediaType == MediaType.MOVIE }
            val allSeries = items.filter { it.mediaType == MediaType.TV_SERIES }
            val moviesTop = allMovies.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                    .thenByDescending { it.imdbRating ?: 0.0 }
            ).take(14)
            val seriesTop = allSeries.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                    .thenByDescending { it.imdbRating ?: 0.0 }
            ).take(14)
            val latest = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                    .thenByDescending { it.addedAt }
            ).take(14)

            val hero = sortedRecent.firstOrNull { !it.posterUrl.isNullOrBlank() } ?: sortedRecent.firstOrNull()
            HomeSections(
                featured = hero,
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

    private val _moviesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.MOVIE, sortBy = SortOption.YEAR_DESC))
    val moviesFilter: StateFlow<LibraryFilter> = _moviesFilter.asStateFlow()

    private val _seriesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.TV_SERIES, sortBy = SortOption.YEAR_DESC))
    val seriesFilter: StateFlow<LibraryFilter> = _seriesFilter.asStateFlow()

    private val _searchFilter = MutableStateFlow(LibraryFilter(mediaType = null, sortBy = SortOption.RECENTLY_ADDED))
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

    private val _isLiveSearching = MutableStateFlow(false)
    val isLiveSearching: StateFlow<Boolean> = _isLiveSearching.asStateFlow()

    private val _isLoadingMoreMovies = MutableStateFlow(false)
    val isLoadingMoreMovies: StateFlow<Boolean> = _isLoadingMoreMovies.asStateFlow()

    private val _isLoadingMoreSeries = MutableStateFlow(false)
    val isLoadingMoreSeries: StateFlow<Boolean> = _isLoadingMoreSeries.asStateFlow()

    private val _hasMoreMovies = MutableStateFlow(true)
    val hasMoreMovies: StateFlow<Boolean> = _hasMoreMovies.asStateFlow()

    private val _hasMoreSeries = MutableStateFlow(true)
    val hasMoreSeries: StateFlow<Boolean> = _hasMoreSeries.asStateFlow()

    private var nextMoviePage = 2
    private var nextSeriesPage = 2

    private val _isLoadingDetail = MutableStateFlow(false)
    val isLoadingDetail: StateFlow<Boolean> = _isLoadingDetail.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var liveSearchJob: Job? = null

    val activeServerBanner: StateFlow<ActiveServerBanner> = combine(
        servers,
        settings,
        _scanState,
        _crawlProgress
    ) { srvList, prefs, scan, crawl ->
        val online = srvList.filter { it.status == ServerStatus.ONLINE }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }
        val selected = srvList.firstOrNull { it.id == prefs.activeServerId && it.status == ServerStatus.ONLINE }
            ?: online.firstOrNull()

        val pill = when {
            scan.isScanning -> "Scanning ${scan.checkedCount}/${scan.totalCount}..."
            crawl != null && !crawl.isFinished -> "Syncing ${crawl.videosFound}..."
            selected != null -> {
                val ms = selected.latencyMs?.let { " • ${it}ms" }.orEmpty()
                "${selected.name.substringBefore(" (").take(16)}$ms"
            }
            else -> "No BDIX Connected"
        }
        ActiveServerBanner(
            activeServer = selected,
            onlineCount = online.size,
            totalCount = srvList.size,
            statusText = pill
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActiveServerBanner())

    init {
        viewModelScope.launch {
            repository.initializeIfNeeded()
            runAutoScanAndSync(silent = true)
        }
        refreshNetworkDiagnostics()
    }

    fun observeMediaById(id: String): Flow<MediaItemEntity?> = repository.observeMediaById(id)
    fun observeEpisodes(mediaId: String): Flow<List<EpisodeEntity>> =
        repository.observeEpisodesForSeries(mediaId)

    fun loadRealTimeDetails(mediaId: String) {
        viewModelScope.launch {
            _isLoadingDetail.value = true
            runCatching { repository.ensureRealTimeDetailsLoaded(mediaId) }
            _isLoadingDetail.value = false
        }
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun refreshNetworkDiagnostics() {
        viewModelScope.launch {
            _networkDiagnostics.value = repository.fetchNetworkDiagnostics()
        }
    }

    fun runAutoScanAndSync(silent: Boolean = false) {
        if (_scanState.value.isScanning || (_crawlProgress.value != null && _crawlProgress.value?.isFinished == false)) return
        viewModelScope.launch {
            nextMoviePage = 2
            nextSeriesPage = 2
            _hasMoreMovies.value = true
            _hasMoreSeries.value = true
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

            if (summary.onlineServersCount > 0 && summary.selectedServer != null) {
                val ms = summary.selectedServer.latencyMs?.let { " (${it}ms)" }.orEmpty()
                _snackbarMessage.value = "Connected: ${summary.selectedServer.name}$ms • Loaded ${summary.syncedTitleCount} live titles"
            } else if (!silent) {
                _snackbarMessage.value = "No BDIX servers reachable. Connect to Bangladesh broadband Wi-Fi or add your ISP FTP URL in Settings."
            }
        }
    }

    fun loadMoreMovies() {
        if (_isLoadingMoreMovies.value || !_hasMoreMovies.value) return
        viewModelScope.launch {
            _isLoadingMoreMovies.value = true
            val pageToFetch = nextMoviePage
            val (added, hasMore) = runCatching {
                repository.loadMoreCircleFtpMedia(MediaType.MOVIE, pageToFetch)
            }.getOrDefault(0 to false)
            nextMoviePage = pageToFetch + 1
            _hasMoreMovies.value = hasMore || added > 0
            _isLoadingMoreMovies.value = false
        }
    }

    fun loadMoreSeries() {
        if (_isLoadingMoreSeries.value || !_hasMoreSeries.value) return
        viewModelScope.launch {
            _isLoadingMoreSeries.value = true
            val pageToFetch = nextSeriesPage
            val (added, hasMore) = runCatching {
                repository.loadMoreCircleFtpMedia(MediaType.TV_SERIES, pageToFetch)
            }.getOrDefault(0 to false)
            nextSeriesPage = pageToFetch + 1
            _hasMoreSeries.value = hasMore || added > 0
            _isLoadingMoreSeries.value = false
        }
    }

    fun selectActiveServer(server: BdixServerEntity) {
        viewModelScope.launch {
            val count = repository.selectActiveServerAndSync(server.id) { progress ->
                _crawlProgress.value = if (progress.isFinished) null else progress
            }
            _crawlProgress.value = null
            _snackbarMessage.value = "Switched to ${server.name} • $count live titles loaded"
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
                _snackbarMessage.value = "Synced $count live titles from ${server.name}"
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
            _snackbarMessage.value = if (count > 0) "Enriched $count titles with IMDb ratings & posters" else "Library metadata already up to date"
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
                "Connected & synced ${added.name} (${added.latencyMs ?: 0} ms)!"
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

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch { repository.toggleFavorite(item.id, !item.isFavorite) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.updateSettings(transform) }
    }

    fun clearAllMediaCache() {
        viewModelScope.launch {
            repository.clearAllIndexedMedia()
            _snackbarMessage.value = "Cleared cached catalog"
        }
    }

    // ---- Tab-Scoped Filter Modifiers + Debounced Real-Time CircleFTP Search ----

    fun updateMoviesFilter(transform: (LibraryFilter) -> LibraryFilter) {
        _moviesFilter.update { transform(it).copy(mediaType = MediaType.MOVIE) }
    }

    fun updateSeriesFilter(transform: (LibraryFilter) -> LibraryFilter) {
        _seriesFilter.update { transform(it).copy(mediaType = MediaType.TV_SERIES) }
    }

    fun updateSearchFilter(transform: (LibraryFilter) -> LibraryFilter) {
        val prevQuery = _searchFilter.value.query
        _searchFilter.update(transform)
        val newQuery = _searchFilter.value.query
        if (newQuery != prevQuery) {
            triggerLiveServerSearch(newQuery)
        }
    }

    private fun triggerLiveServerSearch(query: String) {
        liveSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _isLiveSearching.value = false
            return
        }
        liveSearchJob = viewModelScope.launch {
            delay(400L)
            _isLiveSearching.value = true
            runCatching { repository.searchLiveOnConnectedServers(trimmed) }
            _isLiveSearching.value = false
        }
    }

    fun applyQuickLanguageToSearch(language: String) {
        _searchFilter.value = LibraryFilter(selectedLanguages = setOf(language), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickGenreToSearch(genre: String) {
        _searchFilter.value = LibraryFilter(selectedGenres = setOf(genre), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickServerToSearch(serverId: String) {
        _searchFilter.value = LibraryFilter(serverId = serverId, sortBy = SortOption.RECENTLY_ADDED)
    }

    class Factory(private val repository: BdixRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
