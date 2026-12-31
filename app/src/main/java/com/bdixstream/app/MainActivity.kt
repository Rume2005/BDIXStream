package com.bdixstream.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsControllerCompat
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
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.player.PlayerActivity
import com.bdixstream.app.ui.DisplayRefreshRateHelper
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.CastBottomSheet
import com.bdixstream.app.ui.screens.CatalogGridScreen
import com.bdixstream.app.ui.screens.HomeScreen
import com.bdixstream.app.ui.screens.MeScreen
import com.bdixstream.app.ui.screens.MediaDetailScreen
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.theme.BdixStreamTheme
import com.bdixstream.app.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch

/**
 * Clean 4-item bottom navigation panel:
 * 1. Home | 2. Movies | 3. TV Series | 4. Me (Watch History, Watch Later, Settings & App Info)
 * Search lives in the top-right corner beside Cast.
 */
private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Movies : BottomTab("movies", "Movies", Icons.Default.Movie)
    data object TvSeries : BottomTab("tv_series", "TV Series", Icons.Default.Tv)
    data object Me : BottomTab("me", "Me", Icons.Default.Person)
}

private const val ROUTE_SEARCH = "search"

class MainActivity : ComponentActivity() {

    private var refreshRateInfo by mutableStateOf(RefreshRateInfo(60, 60))
    private var preferredRefreshRateHz by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshRateInfo = DisplayRefreshRateHelper.applyRefreshRate(this, preferredRefreshRateHz)
        val appContainer = (application as BdixStreamApplication).container

        setContent {
            val settings by appContainer.settingsStore.settingsFlow.collectAsState(initial = AppSettings())

            LaunchedEffect(settings.preferredRefreshRateHz) {
                preferredRefreshRateHz = settings.preferredRefreshRateHz
                refreshRateInfo = DisplayRefreshRateHelper.applyRefreshRate(
                    this@MainActivity,
                    settings.preferredRefreshRateHz
                )
            }

            val systemDark = isSystemInDarkTheme()
            val isDarkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            BdixStreamTheme(
                themeMode = settings.themeMode,
                amoledPitchBlack = settings.amoledPitchBlack,
                dynamicThemeEnabled = settings.dynamicThemeEnabled,
                dynamicColorOption = settings.dynamicColorOption
            ) {
                val bgArgb = BdixColors.Background.toArgb()
                val surfaceArgb = BdixColors.Surface.toArgb()
                SideEffect {
                    @Suppress("DEPRECATION")
                    window.statusBarColor = bgArgb
                    @Suppress("DEPRECATION")
                    window.navigationBarColor = surfaceArgb
                    val controller = WindowInsetsControllerCompat(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !isDarkTheme
                    controller.isAppearanceLightNavigationBars = !isDarkTheme
                }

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
        refreshRateInfo = DisplayRefreshRateHelper.applyRefreshRate(this, preferredRefreshRateHz)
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

    fun openSearchScreen() {
        navController.navigate(ROUTE_SEARCH) {
            launchSingleTop = true
        }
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
        listOf(
            BottomTab.Home,
            BottomTab.Movies,
            BottomTab.TvSeries,
            BottomTab.Me
        )
    }
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = tabs.any { it.route == currentRoute }

    Scaffold(
        containerColor = BdixColors.Background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                Surface(color = BdixColors.Surface, tonalElevation = 0.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(color = BdixColors.SurfaceBorder, thickness = 0.75.dp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceAround,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        ) {
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { navigateToTab(tab.route) }
                                        .padding(vertical = 5.dp)
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) BdixColors.Crimson else BdixColors.TextSecondary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = tab.label,
                                        color = if (selected) BdixColors.Crimson else BdixColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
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
                val crawlProgress by viewModel.crawlProgress.collectAsState()

                HomeScreen(
                    sections = sections,
                    continueWatching = continueWatching,
                    availableLanguages = availableLanguages,
                    availableGenres = availableGenres,
                    serverBanner = serverBanner,
                    isBusySyncing = crawlProgress != null,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onSearchClick = { openSearchScreen() },
                    onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") },
                    onPlayNow = { item -> launchBuiltInPlayer(item) },
                    onQuickSelectLanguage = { lang ->
                        viewModel.applyQuickLanguageToSearch(lang)
                        openSearchScreen()
                    },
                    onQuickSelectGenre = { genre ->
                        viewModel.applyQuickGenreToSearch(genre)
                        openSearchScreen()
                    },
                    onOpenMoviesTab = { navigateToTab(BottomTab.Movies.route) },
                    onOpenSeriesTab = { navigateToTab(BottomTab.TvSeries.route) }
                )
            }

            composable(BottomTab.Movies.route) {
                val movies by viewModel.filteredMovies.collectAsState()
                val filter by viewModel.moviesFilter.collectAsState()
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
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = false,
                    isLoadingMore = isLoadingMore,
                    canLoadMore = hasMore,
                    onLoadMore = viewModel::loadMoreMovies,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onSearchClick = { openSearchScreen() },
                    onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                    onUpdateFilter = viewModel::updateMoviesFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.TvSeries.route) {
                val series by viewModel.filteredSeries.collectAsState()
                val filter by viewModel.seriesFilter.collectAsState()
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
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = false,
                    isLoadingMore = isLoadingMore,
                    canLoadMore = hasMore,
                    onLoadMore = viewModel::loadMoreSeries,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onSearchClick = { openSearchScreen() },
                    onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                    onUpdateFilter = viewModel::updateSeriesFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.Me.route) {
                val watchHistory by viewModel.watchHistory.collectAsState()
                val watchLater by viewModel.watchLater.collectAsState()
                val likedContent by viewModel.likedContent.collectAsState()
                val settings by viewModel.settings.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val enrichProgress by viewModel.enrichProgress.collectAsState()
                val crawlProgress by viewModel.crawlProgress.collectAsState()

                MeScreen(
                    watchHistory = watchHistory,
                    watchLater = watchLater,
                    likedContent = likedContent,
                    settings = settings,
                    refreshRateInfo = refreshRateInfo,
                    serverBanner = serverBanner,
                    enrichProgress = enrichProgress,
                    isBusySyncing = crawlProgress != null,
                    isCastConnected = castState.connectedDevice != null,
                    onSearchClick = { openSearchScreen() },
                    onCastClick = { openCastSheet() },
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") },
                    onPlayNow = { item -> launchBuiltInPlayer(item) },
                    onRemoveWatchLater = viewModel::toggleWatchLater,
                    onRemoveLiked = viewModel::toggleFavorite,
                    onClearWatchHistory = viewModel::clearWatchHistory,
                    onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                    onUpdateSettings = viewModel::updateSettings,
                    onEnrichNow = viewModel::enrichLibraryMetadata,
                    onResetCatalog = viewModel::resetAndReseedCatalog
                )
            }

            composable(ROUTE_SEARCH) {
                val results by viewModel.filteredSearch.collectAsState()
                val filter by viewModel.searchFilter.collectAsState()
                val languages by viewModel.availableLanguages.collectAsState()
                val genres by viewModel.availableGenres.collectAsState()
                val years by viewModel.availableYears.collectAsState()
                val serverBanner by viewModel.activeServerBanner.collectAsState()
                val isLiveSearching by viewModel.isLiveSearching.collectAsState()
                val liveSearchNote by viewModel.liveSearchNote.collectAsState()

                CatalogGridScreen(
                    screenTitle = "Search",
                    fixedMediaType = null,
                    showSearchBar = true,
                    items = results,
                    filter = filter,
                    availableLanguages = languages,
                    availableGenres = genres,
                    availableYears = years,
                    serverBanner = serverBanner,
                    isLiveSearching = isLiveSearching,
                    liveSearchNote = liveSearchNote,
                    onSubmitSearch = viewModel::submitLiveSearchNow,
                    isCastConnected = castState.connectedDevice != null,
                    onCastClick = { openCastSheet() },
                    onBackClick = { navController.popBackStack() },
                    onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                    onUpdateFilter = viewModel::updateSearchFilter,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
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
                    onToggleWatchLater = viewModel::toggleWatchLater,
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
                        val preflight = appContainer.repository.resolvePlayableStream(url)
                        appContainer.castManager.castMedia(dev, title, preflight.playableUrl)
                    }
                }
            },
            onStopCast = { scope.launch { appContainer.castManager.stopCasting() } },
            onOpenSystemCast = { appContainer.castManager.openAndroidSystemCast(context) },
            onDismiss = { showCastSheet = false }
        )
    }
}
