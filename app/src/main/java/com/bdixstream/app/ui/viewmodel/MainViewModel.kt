package com.bdixstream.app.ui.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bdixstream.app.BuildConfig
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.data.repository.LibraryQueryEngine
import com.bdixstream.app.update.AppUpdateChecker
import com.bdixstream.app.update.UpdateCheckResult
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
data class HomeSections(
    val featured: MediaItemEntity? = null,
    val topRated: List<MediaItemEntity> = emptyList(),
    val movies: List<MediaItemEntity> = emptyList(),
    val series: List<MediaItemEntity> = emptyList(),
    val tvShows: List<MediaItemEntity> = emptyList(),
    val latestReleases: List<MediaItemEntity> = emptyList(),
    val totalMovieCount: Int = 0,
    val totalSeriesCount: Int = 0,
    val totalTvShowCount: Int = 0
)

@Immutable
data class ActiveServerBanner(
    val activeServer: BdixServerEntity? = null,
    val isOnline: Boolean = true,
    val statusText: String = "CircleFTP"
)

class MainViewModel(
    private val repository: BdixRepository,
    private val updateChecker: AppUpdateChecker
) : ViewModel() {

    val servers: StateFlow<List<BdixServerEntity>> = repository.serversFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allMedia: StateFlow<List<MediaItemEntity>> = repository.allMediaFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val continueWatching: StateFlow<List<MediaItemEntity>> = repository.continueWatchingFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchHistory: StateFlow<List<MediaItemEntity>> = repository.watchHistoryFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val watchLater: StateFlow<List<MediaItemEntity>> = repository.watchLaterFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val likedContent: StateFlow<List<MediaItemEntity>> = repository.likedContentFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = repository.settingsFlow
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    /**
     * Ignores playback-progress-only Room updates (`lastPlayedAt`/`lastPositionMs`/`durationMs`)
     * so returning from PlayerActivity NEVER triggers laggy Home/Grid recomputation!
     */
    private val stableCatalogFlow: Flow<List<MediaItemEntity>> = allMedia.distinctUntilChanged { old, new ->
        if (old.size != new.size) return@distinctUntilChanged false
        for (i in old.indices) {
            val a = old[i]
            val b = new[i]
            if (a.id != b.id || a.title != b.title || a.posterUrl != b.posterUrl ||
                a.imdbRating != b.imdbRating || a.isFavorite != b.isFavorite ||
                a.isWatchLater != b.isWatchLater || a.seasonCount != b.seasonCount ||
                a.episodeCount != b.episodeCount
            ) {
                return@distinctUntilChanged false
            }
        }
        true
    }

    val homeSections: StateFlow<HomeSections> = stableCatalogFlow
        .map { items ->
            val topRated = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
            ).take(14)

            val allMovies = items.filter { it.mediaType == MediaType.MOVIE }
            val allSeries = items.filter { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW }

            val moviesTop = allMovies.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
            ).take(14)

            val seriesTop = allSeries.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
            ).take(14)

            val latest = items.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                    .thenByDescending { it.addedAt }
            ).take(14)

            val hero = topRated.firstOrNull { !it.posterUrl.isNullOrBlank() && !it.overview.isNullOrBlank() }
                ?: topRated.firstOrNull { !it.overview.isNullOrBlank() }
                ?: items.firstOrNull()

            HomeSections(
                featured = hero,
                topRated = topRated,
                movies = moviesTop,
                series = seriesTop,
                tvShows = emptyList(),
                latestReleases = latest,
                totalMovieCount = allMovies.size,
                totalSeriesCount = allSeries.size,
                totalTvShowCount = 0
            )
        }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HomeSections())

    private val _moviesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.MOVIE, sortBy = SortOption.IMDB_RATING_DESC))
    val moviesFilter: StateFlow<LibraryFilter> = _moviesFilter.asStateFlow()

    private val _seriesFilter = MutableStateFlow(LibraryFilter(mediaType = MediaType.TV_SERIES, sortBy = SortOption.IMDB_RATING_DESC))
    val seriesFilter: StateFlow<LibraryFilter> = _seriesFilter.asStateFlow()

    private val _searchFilter = MutableStateFlow(LibraryFilter(mediaType = null, sortBy = SortOption.IMDB_RATING_DESC))
    val searchFilter: StateFlow<LibraryFilter> = _searchFilter.asStateFlow()

    val filteredMovies: StateFlow<List<MediaItemEntity>> = combine(stableCatalogFlow, _moviesFilter) { items, f ->
        LibraryQueryEngine.applyFilterAndSort(items, f.copy(mediaType = MediaType.MOVIE))
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredSeries: StateFlow<List<MediaItemEntity>> = combine(stableCatalogFlow, _seriesFilter) { items, f ->
        val seriesPool = items.filter { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW }
        LibraryQueryEngine.applyFilterAndSort(seriesPool, f.copy(mediaType = null))
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val filteredSearch: StateFlow<List<MediaItemEntity>> = combine(stableCatalogFlow, _searchFilter) { items, f ->
        if (f.mediaType == MediaType.TV_SERIES) {
            val seriesPool = items.filter { it.mediaType == MediaType.TV_SERIES || it.mediaType == MediaType.TV_SHOW }
            LibraryQueryEngine.applyFilterAndSort(seriesPool, f.copy(mediaType = null))
        } else {
            LibraryQueryEngine.applyFilterAndSort(items, f)
        }
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableLanguages: StateFlow<List<String>> = stableCatalogFlow
        .map { LibraryQueryEngine.availableLanguages(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableGenres: StateFlow<List<String>> = stableCatalogFlow
        .map { LibraryQueryEngine.availableGenres(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val availableYears: StateFlow<List<Int>> = stableCatalogFlow
        .map { LibraryQueryEngine.availableYears(it) }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _networkDiagnostics = MutableStateFlow(NetworkDiagnostics())
    val networkDiagnostics: StateFlow<NetworkDiagnostics> = _networkDiagnostics.asStateFlow()

    private val _crawlProgress = MutableStateFlow<CrawlProgress?>(null)
    val crawlProgress: StateFlow<CrawlProgress?> = _crawlProgress.asStateFlow()

    private val _enrichProgress = MutableStateFlow<EnrichProgress?>(null)
    val enrichProgress: StateFlow<EnrichProgress?> = _enrichProgress.asStateFlow()

    private val _isLiveSearching = MutableStateFlow(false)
    val isLiveSearching: StateFlow<Boolean> = _isLiveSearching.asStateFlow()

    private val _liveSearchNote = MutableStateFlow<String?>(null)
    val liveSearchNote: StateFlow<String?> = _liveSearchNote.asStateFlow()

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

    private val _isPingingCircleFtp = MutableStateFlow(false)
    val isPingingCircleFtp: StateFlow<Boolean> = _isPingingCircleFtp.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _isCheckingUpdate = MutableStateFlow(false)
    val isCheckingUpdate: StateFlow<Boolean> = _isCheckingUpdate.asStateFlow()

    private val _updateCheckResult = MutableStateFlow<UpdateCheckResult?>(null)
    val updateCheckResult: StateFlow<UpdateCheckResult?> = _updateCheckResult.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private var liveSearchJob: Job? = null
    private var posterHydrationJob: Job? = null

    val activeServerBanner: StateFlow<ActiveServerBanner> = combine(
        servers,
        _crawlProgress
    ) { srvList, crawl ->
        val circle = srvList.firstOrNull()
        val online = circle?.status == ServerStatus.ONLINE
        val pill = when {
            crawl != null && !crawl.isFinished -> "Syncing..."
            circle != null && online -> {
                val ms = circle.latencyMs?.let { " • ${it}ms" }.orEmpty()
                "CircleFTP$ms"
            }
            else -> "CircleFTP Offline"
        }
        ActiveServerBanner(
            activeServer = circle,
            isOnline = online,
            statusText = pill
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ActiveServerBanner())

    init {
        viewModelScope.launch {
            repository.initializeIfNeeded()
            // Automatically load missing posters in the background immediately on startup
            triggerAutoPosterHydration(limit = 60)
            // Fast lightweight ping so we immediately know whether user's ISP has CircleFTP BDIX
            launch {
                val pinged = runCatching { repository.pingCircleFtp() }.getOrNull()
                if (pinged != null && pinged.status == ServerStatus.ONLINE) {
                    _connectionError.value = null
                } else {
                    _connectionError.value = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                }
            }
            // Only auto-sync on startup if not yet synced or cooldown (>6h) expired — instant app open!
            if (repository.shouldAutoSyncOnLaunch()) {
                syncCircleFtp(silent = true)
            }
        }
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

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun refreshNetworkDiagnostics() {
        viewModelScope.launch {
            _networkDiagnostics.value = repository.fetchNetworkDiagnostics()
        }
    }

    fun checkForUpdates() {
        if (_isCheckingUpdate.value) return
        viewModelScope.launch {
            _isCheckingUpdate.value = true
            val result = updateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
            _isCheckingUpdate.value = false
            _updateCheckResult.value = result
        }
    }

    fun dismissUpdateResult() {
        _updateCheckResult.value = null
    }

    fun pingCircleFtpNow(showToast: Boolean = true) {
        if (_isPingingCircleFtp.value) return
        viewModelScope.launch {
            _isPingingCircleFtp.value = true
            val result = runCatching { repository.pingCircleFtp() }.getOrNull()
            _isPingingCircleFtp.value = false
            if (result != null && result.status == ServerStatus.ONLINE) {
                _connectionError.value = null
                if (showToast) {
                    val ms = result.latencyMs?.let { "${it} ms" } ?: "Online"
                    _snackbarMessage.value = "CircleFTP online • Ping $ms"
                }
            } else {
                _connectionError.value = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                if (showToast) {
                    _snackbarMessage.value = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                }
            }
        }
    }

    private fun triggerAutoPosterHydration(limit: Int = 48) {
        if (posterHydrationJob?.isActive == true) return
        posterHydrationJob = viewModelScope.launch {
            runCatching { repository.hydrateMissingPosters(limit = limit) }
        }
    }

    fun syncCircleFtp(silent: Boolean = false) {
        if (_crawlProgress.value != null && _crawlProgress.value?.isFinished == false) return
        viewModelScope.launch {
            nextMoviePage = 2
            nextSeriesPage = 2
            _hasMoreMovies.value = true
            _hasMoreSeries.value = true

            val summary = repository.syncCircleFtpDirect { progress ->
                _crawlProgress.value = if (progress.isFinished) null else progress
            }
            _crawlProgress.value = null

            if (summary.isOnline && summary.syncedTitleCount > 0) {
                _connectionError.value = null
                if (!silent) {
                    val ms = summary.server.latencyMs?.let { " (${it}ms)" }.orEmpty()
                    _snackbarMessage.value = "CircleFTP synced$ms • ${summary.syncedTitleCount} live titles"
                }
                // Automatically fetch posters for newly synced items
                triggerAutoPosterHydration(limit = 60)
            } else if (!summary.isOnline) {
                val err = summary.errorMessage ?: BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
                _connectionError.value = err
                if (!silent) {
                    _snackbarMessage.value = err
                }
            } else if (!silent) {
                _snackbarMessage.value = summary.errorMessage ?: "CircleFTP synced — no new titles returned"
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
            if (added > 0) triggerAutoPosterHydration(limit = 36)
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
            if (added > 0) triggerAutoPosterHydration(limit = 36)
        }
    }

    fun enrichLibraryMetadata() {
        if (_enrichProgress.value != null && _enrichProgress.value?.isFinished == false) return
        viewModelScope.launch {
            val count = repository.enrichUnenrichedMedia(limit = 60) { progress ->
                _enrichProgress.value = if (progress.isFinished) null else progress
            }
            _enrichProgress.value = null
            _snackbarMessage.value = if (count > 0) "Enriched $count titles with IMDb ratings, posters & synopses"
            else "All titles already enriched"
        }
    }

    fun toggleFavorite(item: MediaItemEntity) {
        val next = !item.isFavorite
        viewModelScope.launch {
            repository.toggleFavorite(item.id, next)
            _snackbarMessage.value = if (next) "Added \"${item.title}\" to Liked Content" else "Removed \"${item.title}\" from Liked Content"
        }
    }

    fun toggleWatchLater(item: MediaItemEntity) {
        val next = !item.isWatchLater
        viewModelScope.launch {
            repository.toggleWatchLater(item.id, next)
            _snackbarMessage.value = if (next) "Added \"${item.title}\" to Watch Later" else "Removed \"${item.title}\" from Watch Later"
        }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            repository.clearWatchHistory()
            _snackbarMessage.value = "Watch history cleared"
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { repository.updateSettings(transform) }
    }

    fun resetAndReseedCatalog() {
        viewModelScope.launch {
            repository.resetAndReseedCatalog()
            _snackbarMessage.value = "Catalog cache cleared — syncing live CircleFTP API..."
            syncCircleFtp(silent = false)
        }
    }

    // ---- Tab-Scoped Filter Modifiers + Real-Time CircleFTP Search ----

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
            triggerLiveWebsiteSearch(newQuery, immediate = false)
        }
    }

    fun submitLiveSearchNow() {
        triggerLiveWebsiteSearch(_searchFilter.value.query, immediate = true)
    }

    private fun triggerLiveWebsiteSearch(query: String, immediate: Boolean) {
        liveSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _isLiveSearching.value = false
            _liveSearchNote.value = null
            return
        }
        liveSearchJob = viewModelScope.launch {
            try {
                if (!immediate) delay(350L)
                _isLiveSearching.value = true
                _liveSearchNote.value = "Searching CircleFTP for \"$trimmed\"..."
                val liveHits = repository.searchLiveOnCircleFtp(trimmed)
                _liveSearchNote.value = if (liveHits.isNotEmpty()) {
                    _connectionError.value = null
                    triggerAutoPosterHydration(limit = 24)
                    "Found ${liveHits.size} live title${if (liveHits.size == 1) "" else "s"} on CircleFTP"
                } else {
                    "No API match • Try More (☰) Direct Links"
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                _liveSearchNote.value = BdixRepository.CIRCLE_FTP_NOT_BDIX_ERROR
            } finally {
                _isLiveSearching.value = false
            }
        }
    }

    fun applyQuickLanguageToSearch(language: String) {
        _searchFilter.value = LibraryFilter(selectedLanguages = setOf(language), sortBy = SortOption.IMDB_RATING_DESC)
    }

    fun applyQuickGenreToSearch(genre: String) {
        _searchFilter.value = LibraryFilter(selectedGenres = setOf(genre), sortBy = SortOption.IMDB_RATING_DESC)
    }

    class Factory(
        private val repository: BdixRepository,
        private val updateChecker: AppUpdateChecker
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository, updateChecker) as T
        }
    }
}
