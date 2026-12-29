package com.bdixstream.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.bdixstream.app.player.ExternalPlayerLauncher
import com.bdixstream.app.player.PlayerActivity
import com.bdixstream.app.ui.screens.BrowseScreen
import com.bdixstream.app.ui.screens.HomeScreen
import com.bdixstream.app.ui.screens.MediaDetailScreen
import com.bdixstream.app.ui.screens.ServersScreen
import com.bdixstream.app.ui.screens.SettingsScreen
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.theme.BdixStreamTheme
import com.bdixstream.app.ui.viewmodel.MainViewModel

private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Browse : BottomTab("browse", "Browse", Icons.Default.Explore)
    data object Servers : BottomTab("servers", "BDIX", Icons.Default.Dns)
    data object Settings : BottomTab("settings", "Settings", Icons.Default.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val appContainer = (application as BdixStreamApplication).container

        setContent {
            BdixStreamTheme {
                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(appContainer.repository)
                )
                BdixStreamAppRoot(viewModel = vm, appContainer = appContainer)
            }
        }
    }
}

@Composable
private fun BdixStreamAppRoot(
    viewModel: MainViewModel,
    appContainer: AppContainer
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val servers by viewModel.servers.collectAsState()
    val allMedia by viewModel.allMedia.collectAsState()
    val filteredMedia by viewModel.filteredMedia.collectAsState()
    val continueWatching by viewModel.continueWatching.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val availableLanguages by viewModel.availableLanguages.collectAsState()
    val availableGenres by viewModel.availableGenres.collectAsState()
    val availableYears by viewModel.availableYears.collectAsState()
    val diagnostics by viewModel.networkDiagnostics.collectAsState()
    val scanState by viewModel.scanState.collectAsState()
    val crawlProgress by viewModel.crawlProgress.collectAsState()
    val enrichProgress by viewModel.enrichProgress.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    fun launchPlayback(item: MediaItemEntity, episode: EpisodeEntity? = null) {
        val streamUrl = episode?.streamUrl ?: item.streamUrl
        val subUrl = episode?.subtitleUrl ?: item.subtitleUrl
        val subLabel = episode?.let { "${it.episodeCode} • ${it.title}" } ?: item.language
        val startPos = episode?.lastPositionMs ?: item.lastPositionMs
        val quality = episode?.quality ?: item.quality

        if (settings.preferExternalPlayer) {
            val resolved = if (streamUrl.startsWith("ftp://", ignoreCase = true)) {
                appContainer.ftpProxy.registerFtpUrl(streamUrl)
            } else streamUrl
            ExternalPlayerLauncher.openExternal(
                context = context,
                streamUrl = resolved,
                title = if (episode != null) "${item.title} - ${episode.episodeCode}" else item.title,
                subtitleUrl = subUrl
            )
        } else {
            val intent = PlayerActivity.createIntent(
                context = context,
                mediaId = item.id,
                title = item.title,
                streamUrl = streamUrl,
                subtitleText = subLabel,
                subtitleUrl = subUrl,
                episodeId = episode?.id,
                startPositionMs = startPos,
                quality = quality
            )
            context.startActivity(intent)
        }
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val tabs = listOf(BottomTab.Home, BottomTab.Browse, BottomTab.Servers, BottomTab.Settings)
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
                    contentColor = BdixColors.TextPrimary
                ) {
                    tabs.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = { navigateToTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Color.White,
                                selectedTextColor = BdixColors.CrimsonSoft,
                                indicatorColor = BdixColors.Crimson.copy(alpha = 0.28f),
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
                HomeScreen(
                    servers = servers,
                    allMedia = allMedia,
                    continueWatching = continueWatching,
                    availableLanguages = availableLanguages,
                    availableGenres = availableGenres,
                    diagnostics = diagnostics,
                    isScanning = scanState.isScanning,
                    onScanServers = viewModel::scanAllServers,
                    onOpenServersTab = { navigateToTab(BottomTab.Servers.route) },
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") },
                    onPlayNow = { item -> launchPlayback(item) },
                    onQuickSelectLanguage = { lang ->
                        viewModel.applyQuickLanguageFilter(lang)
                        navigateToTab(BottomTab.Browse.route)
                    },
                    onQuickSelectGenre = { genre ->
                        viewModel.applyQuickGenreFilter(genre)
                        navigateToTab(BottomTab.Browse.route)
                    },
                    onSeeAllByType = { type, sort ->
                        viewModel.applyQuickTypeFilter(type, sort)
                        navigateToTab(BottomTab.Browse.route)
                    }
                )
            }

            composable(BottomTab.Browse.route) {
                BrowseScreen(
                    items = filteredMedia,
                    servers = servers,
                    filter = filter,
                    availableLanguages = availableLanguages,
                    availableGenres = availableGenres,
                    availableYears = availableYears,
                    onMediaTypeChange = viewModel::setMediaType,
                    onQueryChange = viewModel::setQuery,
                    onSortChange = viewModel::setSortBy,
                    onToggleLanguage = viewModel::toggleLanguage,
                    onToggleGenre = viewModel::toggleGenre,
                    onSelectYear = viewModel::setSelectedYear,
                    onSelectYearRange = viewModel::setYearRange,
                    onSelectMinImdb = viewModel::setMinImdbRating,
                    onSelectServer = viewModel::setServerFilter,
                    onToggleFavoritesOnly = viewModel::setFavoritesOnly,
                    onResetFilters = viewModel::resetFilters,
                    onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                )
            }

            composable(BottomTab.Servers.route) {
                ServersScreen(
                    servers = servers,
                    diagnostics = diagnostics,
                    scanState = scanState,
                    crawlProgress = crawlProgress,
                    onRefreshDiagnostics = viewModel::refreshNetworkDiagnostics,
                    onScanAll = viewModel::scanAllServers,
                    onSyncAllOnline = viewModel::syncAllOnlineServers,
                    onProbeSingle = viewModel::probeSingleServer,
                    onSyncSingle = viewModel::syncServer,
                    onBrowseServer = { serverId ->
                        viewModel.applyQuickServerFilter(serverId)
                        navigateToTab(BottomTab.Browse.route)
                    },
                    onAddCustomServer = viewModel::addCustomServer,
                    onDeleteServer = viewModel::deleteServer
                )
            }

            composable(BottomTab.Settings.route) {
                SettingsScreen(
                    settings = settings,
                    enrichProgress = enrichProgress,
                    onToggleDemoServer = viewModel::toggleDemoServer,
                    onUpdateSettings = viewModel::updateSettings,
                    onEnrichNow = viewModel::enrichLibraryMetadata,
                    onClearMediaCache = viewModel::clearAllMediaCache
                )
            }

            composable(
                route = "detail/{mediaId}",
                arguments = listOf(navArgument("mediaId") { type = NavType.StringType })
            ) { entry ->
                val mediaId = entry.arguments?.getString("mediaId").orEmpty()
                val media by remember(mediaId) { viewModel.observeMediaById(mediaId) }
                    .collectAsState(initial = allMedia.firstOrNull { it.id == mediaId })
                val episodes by remember(mediaId) { viewModel.observeEpisodes(mediaId) }
                    .collectAsState(initial = emptyList())

                MediaDetailScreen(
                    media = media,
                    episodes = episodes,
                    onBack = { navController.popBackStack() },
                    onToggleFavorite = viewModel::toggleFavorite,
                    onPlayMedia = { item -> launchPlayback(item) },
                    onPlayEpisode = { item, ep -> launchPlayback(item, ep) },
                    onOpenExternal = { title, url, sub ->
                        val resolved = if (url.startsWith("ftp://", ignoreCase = true)) {
                            appContainer.ftpProxy.registerFtpUrl(url)
                        } else url
                        ExternalPlayerLauncher.openExternal(context, resolved, title, sub)
                    }
                )
            }
        }
    }
}
