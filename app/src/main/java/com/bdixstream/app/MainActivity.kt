package com.bdixstream.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.player.PlayerActivity
import com.bdixstream.app.ui.DisplayRefreshRateHelper
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.CastBottomSheet
import com.bdixstream.app.ui.screens.CatalogGridScreen
import com.bdixstream.app.ui.screens.HomeScreen
import com.bdixstream.app.ui.screens.MediaDetailScreen
import com.bdixstream.app.ui.screens.ServersScreen
import com.bdixstream.app.ui.screens.SettingsScreen
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.theme.BdixStreamTheme
import com.bdixstream.app.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

/**
 * Exact 5-item bottom navigation layout:
 * 1. Home | 2. Movies | 3. Search (centered) | 4. TV Series | 5. Settings
 */
private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Movies : BottomTab("movies", "Movies", Icons.Default.Movie)
    data object Search : BottomTab("search", "Search", Icons.Default.Search)
    data object TvSeries : BottomTab("tv_series", "TV Series", Icons.Default.Tv)
    data object Settings : BottomTab("settings", "Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {

    private var refreshRateInfo by mutableStateOf(RefreshRateInfo(60, 60))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshRateInfo = DisplayRefreshRateHelper.unlockUpTo144Hz(this)
        val appContainer = (application as BdixStreamApplication).container

        setContent {
            BdixStreamTheme {
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(appContainer.repository)
                )
                BdixStreamAppRoot(
                    viewModel = vm,
                    appContainer = appContainer,
                    refreshRateInfo = refreshRateInfo
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRateInfo = DisplayRefreshRateHelper.unlockUpTo144Hz(this)
    }
}

@Composable
private fun BdixStreamAppRoot(
    viewModel: MainViewModel,
    appContainer: AppContainer,
    refreshRateInfo: RefreshRateInfo
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val castState by appContainer.castManager.state.collectAsState()
    var showCastSheet by remember { mutableStateOf(false) }
    var pendingCastTitle by remember { mutableStateOf<String?>(null) }
    var pendingCastUrl by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    fun openCastSheet(title: String? = null, streamUrl: String? = null) {
        pendingCastTitle = title
        pendingCastUrl = streamUrl
        showCastSheet = true
        scope.launch { appContainer.castManager.discoverDevices() }
    }

    fun launchBuiltInPlayer(item: MediaItemEntity, episode: EpisodeEntity? = null) {
        val streamUrl = episode?.streamUrl ?: item.streamUrl
        val subTracksJson = episode?.subtitleTracksJson ?: item.subtitleTracksJson
        val audioTracksJson = episode?.audioTracksJson ?: item.audioTracksJson
        val subLabel = episode?.let { "${it.episodeCode} • ${it.title}" } ?: item.language
        val startPos = episode?.lastPositionMs ?: item.lastPositionMs
        val quality = episode?.quality ?: item.quality

        val intent = PlayerActivity.createIntent(
            context = context,
            mediaId = item.id,
            title = item.title,
            streamUrl = streamUrl,
            subtitleText = subLabel,
            subtitleTracksJson = subTracksJson,
            audioTracksJson = audioTracksJson,
            episodeId = episode?.id,
            startPositionMs = startPos,
            quality = quality
        )
        context.startActivity(intent)
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val tabs = remember {
        listOf(BottomTab.Home, BottomTab.Movies, BottomTab.Search, BottomTab.TvSeries, BottomTab.Settings)
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = BdixColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = BdixColors.Surface,
                    contentColor = BdixColors.TextPrimary,
                    tonalElevation = 0.dp
                ) {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        val isCenterSearch = tab == BottomTab.Search

                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab.route) },
                            icon = {
                                if (isCenterSearch) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) BdixColors.Crimson else BdixColors.SurfaceElevated)
                                    ) {
                                        Icon(tab.icon, contentDescription = tab.label, tint = Color.White, modifier = Modifier.size(22.dp))
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                            label = {
                                if (!isCenterSearch) {
                                    Text(tab.label, fontSize = 10.sp, maxLines = 1)
                                }
                            },
                            alwaysShowLabel = !isCenterSearch,
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = BdixColors.CrimsonSoft,
                                indicatorColor = if (isCenterSearch) Color.Transparent else BdixColors.Crimson.copy(alpha = 0.24f),
                                unselectedIconColor = BdixColors.TextSecondary,
                                unselectedTextColor = BdixColors.TextSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomTab.Home.route) {
                val sections by viewModel.homeSections.collectAsState()
                val continueWatching by viewModel.continueWatching.collectAsState()
                val availableLanguages by viewModel.availableLanguages.collectAsState()
                val availableGenres by viewModel.availableGenres.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val scanState by viewModel.scanState.collectAsState()
                val crawlProgress by viewModel.crawlProgress.collectAsState()

                HomeScreen(
                    sections = sections,
                    continueWatching = continueWatching,
                    availableLanguages = availableLanguages,
                    availableGenres = availableGenres,
                    serverBanner = serverBanner,
                    isBusySyncing = scanState.isScanning || crawlProgress != null,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onServerPillClick = { navController.navigate("servers") },
                    onRefreshAutoSync = { viewModel.runAutoScanAndSync(silent = false) },
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") },
                    onPlayNow = { item -> launchBuiltInPlayer(item) },
                    onQuickSelectLanguage = { lang ->
                        viewModel.applyQuickLanguageToSearch(lang)
                        navigateToTab(BottomTab.Search.route)
                    },
                    onQuickSelectGenre = { genre ->
                        viewModel.applyQuickGenreToSearch(genre)
                        navigateToTab(BottomTab.Search.route)
                    },
                    onOpenMoviesTab = { navigateToTab(BottomTab.Movies.route) },
                    onOpenSeriesTab = { navigateToTab(BottomTab.TvSeries.route) }
                )
            }

            composable(BottomTab.Movies.route) {
                val movies by viewModel.filteredMovies.collectAsState()
                val filter by viewModel.moviesFilter.collectAsState()
                val servers by viewModel.servers.collectAsState()
                val languages by viewModel.availableLanguages.collectAsState()
                val genres by viewModel.availableGenres.collectAsState()
                val years by viewModel.availableYears.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val isLoadingMore by viewModel.isLoadingMoreMovies.collectAsState()
                val hasMore by viewModel.hasMoreMovies.collectAsState()

                CatalogGridScreen(
                    screenTitle = "Movies",
                    fixedMediaType = MediaType.MOVIE,
                    showSearchBar = false,
                    items = movies,
                    servers = servers,
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = false,
                    isLoadingMore = isLoadingMore,
                    canLoadMore = hasMore && serverBanner.onlineCount > 0,
                    onLoadMore = viewModel::loadMoreMovies,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onServerPillClick = { navController.navigate("servers") },
                    onUpdateFilter = viewModel::updateMoviesFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.Search.route) {
                val results by viewModel.filteredSearch.collectAsState()
                val filter by viewModel.searchFilter.collectAsState()
                val servers by viewModel.servers.collectAsState()
                val languages by viewModel.availableLanguages.collectAsState()
                val genres by viewModel.availableGenres.collectAsState()
                val years by viewModel.availableYears.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val isLiveSearching by viewModel.isLiveSearching.collectAsState()

                CatalogGridScreen(
                    screenTitle = "Search",
                    fixedMediaType = null,
                    showSearchBar = true,
                    items = results,
                    servers = servers,
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = isLiveSearching,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onServerPillClick = { navController.navigate("servers") },
                    onUpdateFilter = viewModel::updateSearchFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.TvSeries.route) {
                val series by viewModel.filteredSeries.collectAsState()
                val filter by viewModel.seriesFilter.collectAsState()
                val servers by viewModel.servers.collectAsState()
                val languages by viewModel.availableLanguages.collectAsState()
                val genres by viewModel.availableGenres.collectAsState()
                val years by viewModel.availableYears.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val isLoadingMore by viewModel.isLoadingMoreSeries.collectAsState()
                val hasMore by viewModel.hasMoreSeries.collectAsState()

                CatalogGridScreen(
                    screenTitle = "TV Series",
                    fixedMediaType = MediaType.TV_SERIES,
                    showSearchBar = false,
                    items = series,
                    servers = servers,
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = false,
                    isLoadingMore = isLoadingMore,
                    canLoadMore = hasMore && serverBanner.onlineCount > 0,
                    onLoadMore = viewModel::loadMoreSeries,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onServerPillClick = { navController.navigate("servers") },
                    onUpdateFilter = viewModel::updateSeriesFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.Settings.route) {
                val settings by viewModel.settings.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val diagnostics by viewModel.networkDiagnostics.collectAsState()
                val enrichProgress by viewModel.enrichProgress.collectAsState()
                val scanState by viewModel.scanState.collectAsState()
                val crawlProgress by viewModel.crawlProgress.collectAsState()

                SettingsScreen(
                    settings = settings,
                    refreshRateInfo = refreshRateInfo,
                    serverBanner = serverBanner,
                    diagnostics = diagnostics,
                    enrichProgress = enrichProgress,
                    isBusySyncing = scanState.isScanning || crawlProgress != null,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onOpenServersManager = { navController.navigate("servers") },
                    onReScanAndSync = { viewModel.runAutoScanAndSync(silent = false) },
                    onUpdateSettings = viewModel::updateSettings,
                    onEnrichNow = viewModel::enrichLibraryMetadata,
                    onClearMediaCache = viewModel::clearAllMediaCache
                )
            }

            composable("servers") {
                val servers by viewModel.servers.collectAsState()
                val settings by viewModel.settings.collectAsState()
                val diagnostics by viewModel.networkDiagnostics.collectAsState()
                val scanState by viewModel.scanState.collectAsState()
                val crawlProgress by viewModel.crawlProgress.collectAsState()

                ServersScreen(
                    servers = servers,
                    activeServerId = settings.activeServerId,
                    diagnostics = diagnostics,
                    scanState = scanState,
                    crawlProgress = crawlProgress,
                    isCastConnected = castState.connectedDevice != null,
                    onBack = { navController.popBackStack() },
                    onCastClick = { openCastSheet() },
                    onRefreshDiagnostics = viewModel::refreshNetworkDiagnostics,
                    onAutoScanAndSync = { viewModel.runAutoScanAndSync(silent = false) },
                    onSelectActiveServer = viewModel::selectActiveServer,
                    onProbeSingle = viewModel::probeSingleServer,
                    onSyncSingle = viewModel::syncServer,
                    onBrowseServer = { serverId ->
                        viewModel.applyQuickServerToSearch(serverId)
                        navigateToTab(BottomTab.Search.route)
                    },
                    onAddCustomServer = viewModel::addCustomServer,
                    onDeleteServer = viewModel::deleteServer
                )
            }

            composable(
                route = "detail/{mediaId}",
                arguments = listOf(navArgument("mediaId") { type = NavType.StringType })
            ) { entry ->
                val mediaId = entry.arguments?.getString("mediaId").orEmpty()
                LaunchedEffect(mediaId) {
                    viewModel.loadRealTimeDetails(mediaId)
                }
                val media by remember(mediaId) { viewModel.observeMediaById(mediaId) }
                    .collectAsState(initial = null)
                val episodes by remember(mediaId) { viewModel.observeEpisodes(mediaId) }
                    .collectAsState(initial = emptyList())
                val isLoadingDetail by viewModel.isLoadingDetail.collectAsState()

                MediaDetailScreen(
                    media = media,
                    episodes = episodes,
                    isLoadingDetail = isLoadingDetail,
                    isCastConnected = castState.connectedDevice != null,
                    onBack = { navController.popBackStack() },
                    onCastClick = { title, url -> openCastSheet(title, url) },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onPlayMedia = { item -> launchBuiltInPlayer(item) },
                    onPlayEpisode = { item, ep -> launchBuiltInPlayer(item, ep) }
                )
            }
        }
    }

    if (showCastSheet) {
        CastBottomSheet(
            castState = castState,
            activeTitle = pendingCastTitle,
            activeStreamUrl = pendingCastUrl,
            onRefreshDevices = { scope.launch { appContainer.castManager.discoverDevices() } },
            onSelectAndCast = { dev ->
                val url = pendingCastUrl
                val title = pendingCastTitle
                if (!url.isNullOrBlank() && !title.isNullOrBlank()) {
                    scope.launch {
                        val resolved = appContainer.repository.resolvePlayableStream(url)
                        appContainer.castManager.castMedia(dev, title, resolved.playableUrl)
                    }
                } else {
                    appContainer.castManager.selectDevice(dev)
                }
            },
            onStopCast = { scope.launch { appContainer.castManager.stopCasting() } },
            onOpenSystemCast = { appContainer.castManager.openAndroidSystemCast(context) },
            onDismiss = { showCastSheet = false }
        )
    }
}
