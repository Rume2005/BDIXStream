package com.bdixstream.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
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
import com.bdixstream.app.data.model.DownloadTask
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.data.remote.CircleFtpDirectLinks
import com.bdixstream.app.data.remote.DirectLinkSource
import com.bdixstream.app.data.repository.BdixRepository
import com.bdixstream.app.download.BdixDownloadManager
import com.bdixstream.app.player.PlayerActivity
import com.bdixstream.app.ui.DisplayRefreshRateHelper
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.CastBottomSheet
import com.bdixstream.app.ui.screens.CatalogGridScreen
import com.bdixstream.app.ui.screens.DirectLinkBrowserScreen
import com.bdixstream.app.ui.screens.HomeScreen
import com.bdixstream.app.ui.screens.MeScreen
import com.bdixstream.app.ui.screens.MediaDetailScreen
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.theme.BdixStreamTheme
import com.bdixstream.app.ui.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Clean 4-item bottom navigation panel:
 * 1. Home | 2. Movies | 3. TV Series | 4. Me (CircleFTP Sync + Ping, Downloads, Watch History, Watch Later, Liked, Settings, Check for Update, App Info & Builder Info)
 * - Top-left 3-line menu (☰): "More" drawer with live CircleFTP Direct Link browser (no Games/Software, all groups collapsed by default).
 * - Top-right corner: Search + Cast (sync option lives exclusively in Me tab with live ping).
 */
private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Home : BottomTab("home", "Home", Icons.Default.Home)
    data object Movies : BottomTab("movies", "Movies", Icons.Default.Movie)
    data object TvSeries : BottomTab("tv_series", "TV Series", Icons.Default.Tv)
    data object Me : BottomTab("me", "Me", Icons.Default.Person)
}

private data class PendingDownloadRequest(
    val title: String,
    val url: String,
    val mediaId: String? = null,
    val suggestedFileName: String? = null
)

private const val ROUTE_SEARCH = "search"
private const val ROUTE_DIRECT_LINK = "direct_link/{sourceId}"

class MainActivity : ComponentActivity() {

    private var refreshRateInfo by mutableStateOf(RefreshRateInfo(60, 60))
    private var preferredRefreshRateHz by mutableIntStateOf(0)
    private var openDownloadsTrigger by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Unified edge-to-edge layout across Android 7 (API 24) through Android 17
        runCatching { WindowCompat.setDecorFitsSystemWindows(window, false) }
        refreshRateInfo = DisplayRefreshRateHelper.applyRefreshRate(this, preferredRefreshRateHz)
        consumeDownloadNotificationIntent(intent)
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
                SideEffect {
                    runCatching {
                        if (Build.VERSION.SDK_INT < 35) {
                            @Suppress("DEPRECATION")
                            window.statusBarColor = android.graphics.Color.TRANSPARENT
                            @Suppress("DEPRECATION")
                            window.navigationBarColor = android.graphics.Color.TRANSPARENT
                        }
                        val controller = WindowInsetsControllerCompat(window, window.decorView)
                        controller.isAppearanceLightStatusBars = !isDarkTheme
                        controller.isAppearanceLightNavigationBars = !isDarkTheme
                    }
                }

                val vm: MainViewModel = viewModel(
                    factory = MainViewModel.Factory(appContainer.repository)
                )
                BdixStreamAppRoot(
                    viewModel = vm,
                    appContainer = appContainer,
                    refreshRateInfo = refreshRateInfo,
                    openDownloadsTrigger = openDownloadsTrigger
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDownloadNotificationIntent(intent)
    }

    private fun consumeDownloadNotificationIntent(targetIntent: Intent?) {
        if (targetIntent?.getBooleanExtra(BdixDownloadManager.EXTRA_OPEN_DOWNLOADS, false) == true) {
            targetIntent.removeExtra(BdixDownloadManager.EXTRA_OPEN_DOWNLOADS)
            openDownloadsTrigger++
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
    refreshRateInfo: RefreshRateInfo,
    openDownloadsTrigger: Int
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val trackJson = remember { Json { ignoreUnknownKeys = true } }

    val settings by viewModel.settings.collectAsState()
    val downloads by appContainer.downloadManager.downloads.collectAsState()
    val connectionError by viewModel.connectionError.collectAsState()
    val isCircleFtpOffline = !connectionError.isNullOrBlank()
    val snackbarMessage by viewModel.snackbarMessage.collectAsState()
    val castState by appContainer.castManager.state.collectAsState()
    var showCastSheet by remember { mutableStateOf(false) }
    var pendingCastTitle by remember { mutableStateOf<String?>(null) }
    var pendingCastUrl by remember { mutableStateOf<String?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingDownloadRequest?>(null) }

    // Android 13+ notification permission so download progress bars appear in the notification shade
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* Download continues regardless; granted enables live progress notification */ }

    fun ensureNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun startUncappedDownloadNow(
        req: PendingDownloadRequest,
        treeUri: String,
        folderLabel: String
    ) {
        ensureNotificationPermissionIfNeeded()
        appContainer.downloadManager.enqueueDownload(
            title = req.title,
            rawUrl = req.url,
            treeUriString = treeUri,
            destinationLabel = folderLabel,
            mediaId = req.mediaId,
            suggestedFileName = req.suggestedFileName
        )
        viewModel.showMessage("Downloading \"${req.title}\" to ${folderLabel.ifBlank { "selected folder" }} (Me → Downloads)")
    }

    // Native Android Folder Picker (Storage Access Framework) for user-selected download path
    val downloadFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val uriStr = treeUri.toString()
            val label = BdixDownloadManager.formatTreeUriLabel(treeUri)
            viewModel.updateSettings {
                it.copy(downloadTreeUri = uriStr, downloadFolderLabel = label)
            }
            val queued = pendingDownload
            pendingDownload = null
            if (queued != null) {
                startUncappedDownloadNow(queued, uriStr, label)
            } else {
                viewModel.showMessage("Download folder set: $label")
            }
        } else {
            pendingDownload = null
        }
    }

    fun requestDownload(req: PendingDownloadRequest) {
        val treeUri = settings.downloadTreeUri
        val hasValidPermission = treeUri.isNotBlank() && runCatching {
            context.contentResolver.persistedUriPermissions.any {
                it.uri.toString() == treeUri && it.isWritePermission
            }
        }.getOrDefault(false)

        if (hasValidPermission) {
            startUncappedDownloadNow(req, treeUri, settings.downloadFolderLabel)
        } else {
            pendingDownload = req
            viewModel.showMessage("Choose a folder to save downloads from CircleFTP")
            downloadFolderPicker.launch(null)
        }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    fun openMoreDrawer() {
        if (!isCircleFtpOffline) {
            scope.launch { drawerState.open() }
        }
    }

    fun openCastSheet(title: String? = null, streamUrl: String? = null) {
        pendingCastTitle = title
        pendingCastUrl = streamUrl
        showCastSheet = true
        scope.launch { appContainer.castManager.discoverDevices() }
    }

    fun openSearchScreen() {
        if (!isCircleFtpOffline) {
            navController.navigate(ROUTE_SEARCH) {
                launchSingleTop = true
            }
        }
    }

    fun openDirectLinkSource(source: DirectLinkSource) {
        scope.launch { drawerState.close() }
        navController.navigate("direct_link/${source.id}") {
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

    fun openMediaDetailOrDirectPlayer(item: MediaItemEntity) {
        if (item.remotePostId?.startsWith(BdixRepository.DIRECT_LINK_HISTORY_PREFIX) == true) {
            launchBuiltInPlayer(item)
        } else {
            navController.navigate("detail/${item.id}")
        }
    }

    fun launchDirectLinkPlayer(
        title: String,
        fileUrl: String,
        fileName: String,
        subtitleText: String,
        subtitles: List<ExternalTrack>,
        audioTracks: List<ExternalTrack>
    ) {
        val subJson = runCatching { trackJson.encodeToString(subtitles) }.getOrDefault("[]")
        val audJson = runCatching { trackJson.encodeToString(audioTracks) }.getOrDefault("[]")
        val inferredType = if (
            subtitleText.contains("Series", ignoreCase = true) ||
            subtitleText.contains("TV", ignoreCase = true) ||
            subtitleText.contains("Show", ignoreCase = true) ||
            Regex("S\\d{1,2}E\\d{1,3}", RegexOption.IGNORE_CASE).containsMatchIn(fileName)
        ) {
            MediaType.TV_SERIES
        } else {
            MediaType.MOVIE
        }
        scope.launch {
            val historyEntry = runCatching {
                appContainer.repository.recordDirectLinkWatchHistory(
                    title = title,
                    fileUrl = fileUrl,
                    fileName = fileName,
                    serverTag = subtitleText.substringBefore("•").trim().ifBlank { "Direct Link" },
                    mediaType = inferredType,
                    subtitleTracksJson = subJson,
                    audioTracksJson = audJson
                )
            }.getOrNull()
            val intent = PlayerActivity.createIntent(
                context = context,
                mediaId = historyEntry?.id.orEmpty(),
                title = title,
                streamUrl = fileUrl,
                subtitleText = subtitleText,
                subtitleTracksJson = subJson,
                audioTracksJson = audJson,
                startPositionMs = historyEntry?.lastPositionMs ?: 0L,
                quality = historyEntry?.quality
            )
            context.startActivity(intent)
        }
    }

    fun playDownloadedTask(task: DownloadTask) {
        val saved = task.savedUri ?: return
        val intent = PlayerActivity.createIntent(
            context = context,
            mediaId = "",
            title = task.title,
            streamUrl = saved,
            subtitleText = "Downloaded • ${task.destinationLabel}",
            startPositionMs = 0L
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

    // Pressing any download notification automatically redirects to Me -> Downloads
    LaunchedEffect(openDownloadsTrigger) {
        if (openDownloadsTrigger > 0) {
            navigateToTab(BottomTab.Me.route)
        }
    }

    // When CircleFTP fails to connect, automatically return to Home and close drawer (other tabs disabled)
    LaunchedEffect(isCircleFtpOffline) {
        if (isCircleFtpOffline) {
            if (drawerState.isOpen) drawerState.close()
            if (currentRoute != null && currentRoute != BottomTab.Home.route && openDownloadsTrigger == 0) {
                navigateToTab(BottomTab.Home.route)
            }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isCircleFtpOffline && (showBottomBar || currentRoute == ROUTE_SEARCH),
        drawerContent = {
            MoreDirectLinksDrawerSheet(
                onSelectSource = ::openDirectLinkSource,
                onClose = { scope.launch { drawerState.close() } }
            )
        }
    ) {
        Scaffold(
            containerColor = BdixColors.Background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                                    val tabEnabled = !isCircleFtpOffline || tab == BottomTab.Home
                                    val itemTint = when {
                                        !tabEnabled -> BdixColors.TextMuted.copy(alpha = 0.35f)
                                        selected -> BdixColors.Crimson
                                        else -> BdixColors.TextSecondary
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(enabled = tabEnabled) { navigateToTab(tab.route) }
                                            .padding(vertical = 5.dp)
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            tint = itemTint,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = tab.label,
                                            color = itemTint,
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
                        connectionError = connectionError,
                        isBusySyncing = crawlProgress != null,
                        isCastConnected = castState.connectedDevice != null,
                        onMenuClick = ::openMoreDrawer,
                        onCastClick = { openCastSheet() },
                        onSearchClick = { openSearchScreen() },
                        onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                        onOpenDetail = ::openMediaDetailOrDirectPlayer,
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
                        connectionError = connectionError,
                        isLiveSearching = false,
                        isLoadingMore = isLoadingMore,
                        canLoadMore = hasMore,
                        onLoadMore = viewModel::loadMoreMovies,
                        isCastConnected = castState.connectedDevice != null,
                        onMenuClick = ::openMoreDrawer,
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
                        connectionError = connectionError,
                        isLiveSearching = false,
                        isLoadingMore = isLoadingMore,
                        canLoadMore = hasMore,
                        onLoadMore = viewModel::loadMoreSeries,
                        isCastConnected = castState.connectedDevice != null,
                        onMenuClick = ::openMoreDrawer,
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
                    val serverBanner by viewModel.activeServerBanner.collectAsState()
                    val enrichProgress by viewModel.enrichProgress.collectAsState()
                    val crawlProgress by viewModel.crawlProgress.collectAsState()
                    val isPinging by viewModel.isPingingCircleFtp.collectAsState()

                    MeScreen(
                        watchHistory = watchHistory,
                        watchLater = watchLater,
                        likedContent = likedContent,
                        downloads = downloads,
                        settings = settings,
                        refreshRateInfo = refreshRateInfo,
                        serverBanner = serverBanner,
                        connectionError = connectionError,
                        enrichProgress = enrichProgress,
                        isBusySyncing = crawlProgress != null,
                        isPinging = isPinging,
                        openDownloadsTrigger = openDownloadsTrigger,
                        isCastConnected = castState.connectedDevice != null,
                        onMenuClick = ::openMoreDrawer,
                        onSearchClick = { openSearchScreen() },
                        onCastClick = { openCastSheet() },
                        onOpenDetail = ::openMediaDetailOrDirectPlayer,
                        onPlayNow = { item -> launchBuiltInPlayer(item) },
                        onPlayDownloadedFile = ::playDownloadedTask,
                        onCancelDownload = appContainer.downloadManager::cancelDownload,
                        onRemoveDownload = appContainer.downloadManager::removeTask,
                        onClearFinishedDownloads = appContainer.downloadManager::clearFinished,
                        onPickDownloadFolder = {
                            pendingDownload = null
                            downloadFolderPicker.launch(null)
                        },
                        onRemoveWatchLater = viewModel::toggleWatchLater,
                        onRemoveLiked = viewModel::toggleFavorite,
                        onClearWatchHistory = viewModel::clearWatchHistory,
                        onPingCircleFtp = { viewModel.pingCircleFtpNow(showToast = true) },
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
                        connectionError = connectionError,
                        isLiveSearching = isLiveSearching,
                        liveSearchNote = liveSearchNote,
                        onSubmitSearch = viewModel::submitLiveSearchNow,
                        isCastConnected = castState.connectedDevice != null,
                        onCastClick = { openCastSheet() },
                        onBackClick = { navController.popBackStack() },
                        onOpenMoreMenu = ::openMoreDrawer,
                        onRefreshCircleFtp = { viewModel.syncCircleFtp(silent = false) },
                        onUpdateFilter = viewModel::updateSearchFilter,
                        onOpenDetail = { item -> navController.navigate("detail/${item.id}") }
                    )
                }

                composable(
                    route = ROUTE_DIRECT_LINK,
                    arguments = listOf(navArgument("sourceId") { type = NavType.StringType })
                ) { entry ->
                    val sourceId = entry.arguments?.getString("sourceId").orEmpty()
                    val source = remember(sourceId) { CircleFtpDirectLinks.findSourceById(sourceId) }
                    if (source != null) {
                        DirectLinkBrowserScreen(
                            source = source,
                            repository = appContainer.repository,
                            isCastConnected = castState.connectedDevice != null,
                            onBack = { navController.popBackStack() },
                            onCastClick = { title, url -> openCastSheet(title, url) },
                            onPlayDirectFile = ::launchDirectLinkPlayer,
                            onDownloadDirectFile = { title, fileUrl, fileName ->
                                requestDownload(
                                    PendingDownloadRequest(
                                        title = title,
                                        url = fileUrl,
                                        suggestedFileName = fileName
                                    )
                                )
                            }
                        )
                    } else {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    }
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
                        onPlayEpisode = { item, ep -> launchBuiltInPlayer(item, ep) },
                        onDownloadMedia = { item ->
                            requestDownload(
                                PendingDownloadRequest(
                                    title = item.title,
                                    url = item.streamUrl,
                                    mediaId = item.id,
                                    suggestedFileName = item.originalFileName.takeIf { it.contains('.') }
                                )
                            )
                        },
                        onDownloadEpisode = { item, ep ->
                            requestDownload(
                                PendingDownloadRequest(
                                    title = "${item.title} ${ep.episodeCode}",
                                    url = ep.streamUrl,
                                    mediaId = item.id,
                                    suggestedFileName = ep.fileName.takeIf { it.contains('.') }
                                )
                            )
                        }
                    )
                }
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

/**
 * Top-left 3-line "More" navigation drawer mirroring CircleFTP's Direct Link menu
 * (Movies, TV Series, Indian TV Shows, Award Shows, WWE Wrestling, Documentary, Tutorial & Courses —
 * strictly excluding Games & Software, all groups collapsed by default).
 */
@Composable
private fun MoreDirectLinksDrawerSheet(
    onSelectSource: (DirectLinkSource) -> Unit,
    onClose: () -> Unit
) {
    val groups = remember { CircleFtpDirectLinks.DIRECT_LINK_GROUPS }
    var expandedGroupIds by remember { mutableStateOf(emptySet<String>()) }

    ModalDrawerSheet(
        drawerContainerColor = BdixColors.Surface,
        modifier = Modifier
            .fillMaxWidth(0.84f)
            .fillMaxHeight()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 10.dp)
        ) {
            Column {
                Text(
                    text = "More",
                    color = BdixColors.TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "CircleFTP Direct Links • Tap file to copy & play",
                    color = BdixColors.TextSecondary,
                    fontSize = 11.5.sp
                )
            }
            IconButton(onClick = onClose) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = BdixColors.TextSecondary)
            }
        }

        HorizontalDivider(color = BdixColors.SurfaceBorder, thickness = 0.75.dp)

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxHeight()
        ) {
            groups.forEach { group ->
                item(key = group.id) {
                    if (group.sources.size == 1) {
                        val single = group.sources.first()
                        DirectLinkDrawerSingleItem(
                            title = group.title,
                            serverTag = single.serverTag,
                            onClick = { onSelectSource(single) }
                        )
                    } else {
                        val isExpanded = group.id in expandedGroupIds
                        Surface(
                            color = BdixColors.Background,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                        ) {
                            Column {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            expandedGroupIds = if (isExpanded) expandedGroupIds - group.id else expandedGroupIds + group.id
                                        }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = BdixColors.Crimson,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = group.title,
                                        color = BdixColors.TextPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${group.sources.size}",
                                        color = BdixColors.TextMuted,
                                        fontSize = 11.sp
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = BdixColors.TextSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                AnimatedVisibility(visible = isExpanded) {
                                    Column {
                                        group.sources.forEach { src ->
                                            HorizontalDivider(color = BdixColors.SurfaceBorder, thickness = 0.5.dp)
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onSelectSource(src) }
                                                    .padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)
                                            ) {
                                                Text(
                                                    text = src.title,
                                                    color = BdixColors.TextPrimary,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .background(BdixColors.SurfaceElevated, RoundedCornerShape(6.dp))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = src.serverTag,
                                                        color = BdixColors.ImdbGold,
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                Spacer(Modifier.width(4.dp))
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                    contentDescription = null,
                                                    tint = BdixColors.TextMuted,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DirectLinkDrawerSingleItem(
    title: String,
    serverTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = BdixColors.Background,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Folder,
                contentDescription = null,
                tint = BdixColors.ImdbGold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = title,
                color = BdixColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .background(BdixColors.SurfaceElevated, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = serverTag,
                    color = BdixColors.ImdbGold,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = BdixColors.TextMuted,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
