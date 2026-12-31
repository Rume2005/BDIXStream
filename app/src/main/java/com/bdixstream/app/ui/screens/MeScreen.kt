package com.bdixstream.app.ui.screens

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.bdixstream.app.BuildConfig
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.DownloadStatus
import com.bdixstream.app.data.model.DownloadTask
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.download.BdixDownloadManager
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.components.StatusDot
import com.bdixstream.app.ui.components.formatBytes
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner
import com.bdixstream.app.update.UpdateCheckResult

private const val ME_VIEW_MENU = 0
private const val ME_VIEW_HISTORY = 1
private const val ME_VIEW_WATCH_LATER = 2
private const val ME_VIEW_LIKED = 3
private const val ME_VIEW_DOWNLOADS = 4
private const val ME_VIEW_SETTINGS = 5
private const val ME_VIEW_APP_INFO = 6
private const val ME_VIEW_BUILDER_INFO = 7

/**
 * List-organized "Me" tab hosting:
 * - CircleFTP Sync + Live Ping card (exclusively in Me tab)
 * - Watch History (including Direct Link playback), Watch Later, Liked Content, Downloads
 * - Settings, Check for Update (GitHub `Rume2005/Streamer`), App Info, and Builder Info
 */
@Composable
fun MeScreen(
    watchHistory: List<MediaItemEntity>,
    watchLater: List<MediaItemEntity>,
    likedContent: List<MediaItemEntity>,
    downloads: List<DownloadTask>,
    settings: AppSettings,
    refreshRateInfo: RefreshRateInfo,
    serverBanner: ActiveServerBanner,
    connectionError: String? = null,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    isPinging: Boolean,
    isCheckingUpdate: Boolean = false,
    updateCheckResult: UpdateCheckResult? = null,
    isCastConnected: Boolean,
    onMenuClick: () -> Unit,
    onSearchClick: () -> Unit,
    onCastClick: () -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onPlayNow: (MediaItemEntity) -> Unit,
    onPlayDownloadedFile: (DownloadTask) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onClearFinishedDownloads: () -> Unit,
    onPickDownloadFolder: () -> Unit,
    onRemoveWatchLater: (MediaItemEntity) -> Unit,
    onRemoveLiked: (MediaItemEntity) -> Unit,
    onClearWatchHistory: () -> Unit,
    onPingCircleFtp: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onCheckForUpdate: () -> Unit = {},
    onDismissUpdateResult: () -> Unit = {},
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onResetCatalog: () -> Unit
) {
    val context = LocalContext.current
    var activeView by rememberSaveable { mutableIntStateOf(ME_VIEW_MENU) }

    BackHandler(enabled = activeView != ME_VIEW_MENU) {
        activeView = if (activeView == ME_VIEW_BUILDER_INFO) ME_VIEW_SETTINGS else ME_VIEW_MENU
    }

    val topTitle = when (activeView) {
        ME_VIEW_HISTORY -> "Watch History"
        ME_VIEW_WATCH_LATER -> "Watch Later"
        ME_VIEW_LIKED -> "Liked Content"
        ME_VIEW_DOWNLOADS -> "Downloads"
        ME_VIEW_SETTINGS -> "Settings"
        ME_VIEW_APP_INFO -> "App Info"
        ME_VIEW_BUILDER_INFO -> "Builder Info"
        else -> "Me"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = topTitle,
            isCastConnected = isCastConnected,
            onMenuClick = if (activeView == ME_VIEW_MENU) onMenuClick else null,
            onBackClick = if (activeView != ME_VIEW_MENU) ({
                activeView = if (activeView == ME_VIEW_BUILDER_INFO) ME_VIEW_SETTINGS else ME_VIEW_MENU
            }) else null,
            onSearchClick = onSearchClick,
            onCastClick = onCastClick
        )

        when (activeView) {
            ME_VIEW_MENU -> MeListMenu(
                watchHistoryCount = watchHistory.size,
                watchLaterCount = watchLater.size,
                likedCount = likedContent.size,
                downloadsCount = downloads.size,
                activeDownloadsCount = downloads.count { it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.RESOLVING },
                serverBanner = serverBanner,
                connectionError = connectionError,
                isBusySyncing = isBusySyncing,
                isPinging = isPinging,
                isCheckingUpdate = isCheckingUpdate,
                refreshRateInfo = refreshRateInfo,
                settings = settings,
                onPingCircleFtp = onPingCircleFtp,
                onRefreshCircleFtp = onRefreshCircleFtp,
                onCheckForUpdate = onCheckForUpdate,
                onOpenHistory = { activeView = ME_VIEW_HISTORY },
                onOpenWatchLater = { activeView = ME_VIEW_WATCH_LATER },
                onOpenLiked = { activeView = ME_VIEW_LIKED },
                onOpenDownloads = { activeView = ME_VIEW_DOWNLOADS },
                onOpenSettings = { activeView = ME_VIEW_SETTINGS },
                onOpenAppInfo = { activeView = ME_VIEW_APP_INFO }
            )

            ME_VIEW_HISTORY -> WatchHistorySection(
                items = watchHistory,
                onOpenDetail = onOpenDetail,
                onPlayNow = onPlayNow,
                onClearHistory = onClearWatchHistory
            )

            ME_VIEW_WATCH_LATER -> WatchLaterSection(
                items = watchLater,
                onOpenDetail = onOpenDetail,
                onRemoveWatchLater = onRemoveWatchLater
            )

            ME_VIEW_LIKED -> LikedContentSection(
                items = likedContent,
                onOpenDetail = onOpenDetail,
                onRemoveLiked = onRemoveLiked
            )

            ME_VIEW_DOWNLOADS -> DownloadsSection(
                downloads = downloads,
                downloadFolderLabel = settings.downloadFolderLabel,
                onPickDownloadFolder = onPickDownloadFolder,
                onPlayDownloadedFile = onPlayDownloadedFile,
                onCancelDownload = onCancelDownload,
                onRemoveDownload = onRemoveDownload,
                onClearFinished = onClearFinishedDownloads
            )

            ME_VIEW_SETTINGS -> MeSettingsSection(
                settings = settings,
                refreshRateInfo = refreshRateInfo,
                enrichProgress = enrichProgress,
                isBusySyncing = isBusySyncing,
                onPickDownloadFolder = onPickDownloadFolder,
                onRefreshCircleFtp = onRefreshCircleFtp,
                onUpdateSettings = onUpdateSettings,
                onEnrichNow = onEnrichNow,
                onResetCatalog = onResetCatalog,
                onOpenBuilderInfo = { activeView = ME_VIEW_BUILDER_INFO }
            )

            ME_VIEW_APP_INFO -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "standalone_app_info") {
                    AppInfoCard()
                }
            }

            ME_VIEW_BUILDER_INFO -> LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(key = "standalone_builder_info") {
                    BuilderInfoCard()
                }
            }
        }
    }

    if (updateCheckResult != null) {
        AppUpdateResultDialog(
            result = updateCheckResult,
            onOpenUrl = { url ->
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            },
            onRetry = {
                onDismissUpdateResult()
                onCheckForUpdate()
            },
            onDismiss = onDismissUpdateResult
        )
    }
}

@Composable
private fun AppUpdateResultDialog(
    result: UpdateCheckResult,
    onOpenUrl: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BdixColors.Surface,
        titleContentColor = BdixColors.TextPrimary,
        textContentColor = BdixColors.TextSecondary,
        title = {
            Text(
                text = when (result) {
                    is UpdateCheckResult.UpdateAvailable -> "Update Available (v${result.latestVersion})"
                    is UpdateCheckResult.UpToDate -> "You're Up to Date"
                    is UpdateCheckResult.Error -> "Update Check Failed"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (result) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        Text(
                            text = "Installed: v${result.currentVersion}  →  Latest: v${result.latestVersion}",
                            color = BdixColors.Emerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        if (result.releaseNotes.isNotBlank()) {
                            Text(
                                text = result.releaseNotes,
                                color = BdixColors.TextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                        Text(
                            text = "Source: github.com/Rume2005/Streamer",
                            color = BdixColors.TextMuted,
                            fontSize = 11.sp
                        )
                    }

                    is UpdateCheckResult.UpToDate -> {
                        Text(
                            text = "Streamer v${result.currentVersion} is the latest release on GitHub (Rume2005/Streamer).",
                            color = BdixColors.TextPrimary,
                            fontSize = 13.sp
                        )
                    }

                    is UpdateCheckResult.Error -> {
                        Text(
                            text = result.message,
                            color = BdixColors.RoseError,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val downloadTarget = result.apkDownloadUrl ?: result.releasePageUrl
                    Button(
                        onClick = {
                            onOpenUrl(downloadTarget)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson)
                    ) {
                        Text(
                            text = if (result.apkDownloadUrl != null) "Download APK" else "Open Release",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                is UpdateCheckResult.UpToDate -> {
                    TextButton(onClick = onDismiss) {
                        Text("OK", color = BdixColors.CrimsonSoft, fontWeight = FontWeight.Bold)
                    }
                }

                is UpdateCheckResult.Error -> {
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = BdixColors.CrimsonSoft, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        dismissButton = {
            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    TextButton(onClick = {
                        onOpenUrl(result.releasePageUrl)
                        onDismiss()
                    }) {
                        Text("GitHub", color = BdixColors.TextSecondary)
                    }
                }

                is UpdateCheckResult.UpToDate -> {
                    TextButton(onClick = {
                        onOpenUrl(result.releasePageUrl)
                        onDismiss()
                    }) {
                        Text("View Releases", color = BdixColors.TextSecondary)
                    }
                }

                is UpdateCheckResult.Error -> {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = BdixColors.TextSecondary)
                    }
                }
            }
        }
    )
}

@Composable
private fun MeListMenu(
    watchHistoryCount: Int,
    watchLaterCount: Int,
    likedCount: Int,
    downloadsCount: Int,
    activeDownloadsCount: Int,
    serverBanner: ActiveServerBanner,
    connectionError: String?,
    isBusySyncing: Boolean,
    isPinging: Boolean,
    isCheckingUpdate: Boolean,
    refreshRateInfo: RefreshRateInfo,
    settings: AppSettings,
    onPingCircleFtp: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onCheckForUpdate: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenWatchLater: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val srv = serverBanner.activeServer
    val isOnline = serverBanner.isOnline && connectionError.isNullOrBlank()
    val pingText = when {
        isPinging -> "Pinging..."
        isOnline && srv?.latencyMs != null -> "${srv.latencyMs} ms"
        isOnline -> "Online"
        else -> "Offline"
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // CircleFTP Sync + Live Ping Card (exclusively in Me tab!)
        item(key = "circleftp_sync_ping_card") {
            MeListSectionTitle("CircleFTP Server")
            Spacer(Modifier.height(6.dp))
            Surface(
                color = BdixColors.Surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (!connectionError.isNullOrBlank()) BdixColors.RoseError.copy(alpha = 0.55f) else BdixColors.SurfaceBorder,
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            StatusDot(color = if (isOnline) BdixColors.Emerald else BdixColors.RoseError)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "CircleFTP",
                                    color = BdixColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "new.circleftp.net",
                                    color = BdixColors.TextSecondary,
                                    fontSize = 11.5.sp
                                )
                            }
                        }

                        Surface(
                            color = BdixColors.SurfaceElevated,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.border(0.75.dp, BdixColors.SurfaceBorder, RoundedCornerShape(16.dp))
                        ) {
                            Text(
                                text = "Ping: $pingText",
                                color = if (isOnline) BdixColors.Emerald else BdixColors.RoseError,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (!connectionError.isNullOrBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = connectionError,
                            color = BdixColors.RoseError,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 16.sp
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onPingCircleFtp,
                            enabled = !isPinging,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(0.9f)
                        ) {
                            Icon(Icons.Default.Speed, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isPinging) "Pinging..." else "Ping",
                                color = BdixColors.TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Button(
                            onClick = onRefreshCircleFtp,
                            enabled = !isBusySyncing,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isBusySyncing) "Syncing..." else "Sync Catalog",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        item(key = "library_group") {
            MeListSectionTitle("My Library")
            Spacer(Modifier.height(6.dp))
            Surface(
                color = BdixColors.Surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column {
                    MeMenuListRow(
                        icon = Icons.Default.Download,
                        iconTint = BdixColors.Emerald,
                        title = "Downloads",
                        subtitle = if (activeDownloadsCount > 0) {
                            "$activeDownloadsCount active uncapped download${if (activeDownloadsCount == 1) "" else "s"}"
                        } else if (settings.downloadFolderLabel.isNotBlank()) {
                            "Folder: ${settings.downloadFolderLabel}"
                        } else {
                            "Uncapped direct downloads to chosen folder"
                        },
                        badgeCount = downloadsCount,
                        onClick = onOpenDownloads
                    )
                    HorizontalDivider(color = BdixColors.SurfaceBorder, modifier = Modifier.padding(horizontal = 16.dp))
                    MeMenuListRow(
                        icon = Icons.Default.History,
                        iconTint = BdixColors.SkyBlue,
                        title = "Watch History",
                        subtitle = "Recently watched titles & Direct Link videos",
                        badgeCount = watchHistoryCount,
                        onClick = onOpenHistory
                    )
                    HorizontalDivider(color = BdixColors.SurfaceBorder, modifier = Modifier.padding(horizontal = 16.dp))
                    MeMenuListRow(
                        icon = Icons.Default.Bookmark,
                        iconTint = BdixColors.ImdbGold,
                        title = "Watch Later",
                        subtitle = "Movies & TV series saved to watch later",
                        badgeCount = watchLaterCount,
                        onClick = onOpenWatchLater
                    )
                    HorizontalDivider(color = BdixColors.SurfaceBorder, modifier = Modifier.padding(horizontal = 16.dp))
                    MeMenuListRow(
                        icon = Icons.Default.Favorite,
                        iconTint = BdixColors.Crimson,
                        title = "Liked Content",
                        subtitle = "Movies & TV series you liked",
                        badgeCount = likedCount,
                        onClick = onOpenLiked
                    )
                }
            }
        }

        item(key = "preferences_group") {
            MeListSectionTitle("Preferences & Info")
            Spacer(Modifier.height(6.dp))
            Surface(
                color = BdixColors.Surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(16.dp))
            ) {
                Column {
                    val themeSummary = buildString {
                        append(settings.themeMode.label)
                        if (settings.amoledPitchBlack) append(" • AMOLED")
                        if (settings.dynamicThemeEnabled) append(" • ${settings.dynamicColorOption.label}")
                    }
                    MeMenuListRow(
                        icon = Icons.Default.Settings,
                        iconTint = BdixColors.Emerald,
                        title = "Settings",
                        subtitle = "${refreshRateInfo.activeHz}Hz • $themeSummary",
                        badgeCount = null,
                        onClick = onOpenSettings
                    )
                    HorizontalDivider(color = BdixColors.SurfaceBorder, modifier = Modifier.padding(horizontal = 16.dp))
                    MeMenuListRow(
                        icon = Icons.Default.SystemUpdate,
                        iconTint = BdixColors.SkyBlue,
                        title = "Check for Update",
                        subtitle = if (isCheckingUpdate) {
                            "Checking GitHub (Rume2005/Streamer)..."
                        } else {
                            "Current v${BuildConfig.VERSION_NAME} • Tap to check GitHub"
                        },
                        badgeCount = null,
                        onClick = onCheckForUpdate
                    )
                    HorizontalDivider(color = BdixColors.SurfaceBorder, modifier = Modifier.padding(horizontal = 16.dp))
                    MeMenuListRow(
                        icon = Icons.Default.Info,
                        iconTint = BdixColors.TextSecondary,
                        title = "App Info",
                        subtitle = "v${BuildConfig.VERSION_NAME} • CircleFTP • Encoders",
                        badgeCount = null,
                        onClick = onOpenAppInfo
                    )
                }
            }
        }
    }
}

@Composable
private fun MeListSectionTitle(text: String) {
    Text(
        text = text,
        color = BdixColors.TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        modifier = Modifier.padding(horizontal = 4.dp)
    )
}

@Composable
private fun MeMenuListRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    badgeCount: Int?,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Surface(
            color = iconTint.copy(alpha = 0.14f),
            shape = RoundedCornerShape(11.dp),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = BdixColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = BdixColors.TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (badgeCount != null) {
            Surface(
                color = BdixColors.SurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.padding(end = 6.dp)
            ) {
                Text(
                    text = badgeCount.toString(),
                    color = BdixColors.TextPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }
        }

        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = BdixColors.TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun WatchHistorySection(
    items: List<MediaItemEntity>,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onPlayNow: (MediaItemEntity) -> Unit,
    onClearHistory: () -> Unit
) {
    if (items.isEmpty()) {
        MeEmptyStateCard(
            icon = Icons.Default.History,
            title = "No Watch History Yet",
            subtitle = "Movies and TV series you watch will appear here with resume progress."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "history_header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Recently Watched (${items.size})",
                    color = BdixColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onClearHistory) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = BdixColors.RoseError, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear History", color = BdixColors.RoseError, fontSize = 12.sp)
                }
            }
        }

        items(items, key = { "hist_${it.id}" }) { item ->
            MeMediaListCard(
                item = item,
                showProgress = true,
                trailingIcon = Icons.Default.PlayArrow,
                trailingTint = BdixColors.Crimson,
                trailingDescription = "Resume",
                onClick = { onOpenDetail(item) },
                onTrailingClick = { onPlayNow(item) }
            )
        }
    }
}

@Composable
private fun WatchLaterSection(
    items: List<MediaItemEntity>,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onRemoveWatchLater: (MediaItemEntity) -> Unit
) {
    if (items.isEmpty()) {
        MeEmptyStateCard(
            icon = Icons.Default.Bookmark,
            title = "Your Watch Later List Is Empty",
            subtitle = "Open any movie or TV series and tap \"Watch Later\" to save it here."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "wl_header") {
            Text(
                text = "Saved for Later (${items.size})",
                color = BdixColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        items(items, key = { "wl_${it.id}" }) { item ->
            MeMediaListCard(
                item = item,
                showProgress = item.watchProgressFraction > 0.01f,
                trailingIcon = Icons.Default.BookmarkRemove,
                trailingTint = BdixColors.RoseError,
                trailingDescription = "Remove from Watch Later",
                onClick = { onOpenDetail(item) },
                onTrailingClick = { onRemoveWatchLater(item) }
            )
        }
    }
}

@Composable
private fun LikedContentSection(
    items: List<MediaItemEntity>,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onRemoveLiked: (MediaItemEntity) -> Unit
) {
    if (items.isEmpty()) {
        MeEmptyStateCard(
            icon = Icons.Default.Favorite,
            title = "No Liked Content Yet",
            subtitle = "Tap the heart button on any movie or TV series to add it to Liked Content."
        )
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "liked_header") {
            Text(
                text = "Liked Movies & TV Series (${items.size})",
                color = BdixColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = 4.dp)
            )
        }

        items(items, key = { "liked_${it.id}" }) { item ->
            MeMediaListCard(
                item = item,
                showProgress = item.watchProgressFraction > 0.01f,
                trailingIcon = Icons.Default.Favorite,
                trailingTint = BdixColors.Crimson,
                trailingDescription = "Remove from Liked Content",
                onClick = { onOpenDetail(item) },
                onTrailingClick = { onRemoveLiked(item) }
            )
        }
    }
}

@Composable
private fun MeMediaListCard(
    item: MediaItemEntity,
    showProgress: Boolean,
    trailingIcon: ImageVector,
    trailingTint: Color,
    trailingDescription: String,
    onClick: () -> Unit,
    onTrailingClick: () -> Unit
) {
    val context = LocalContext.current
    val posterRequest = remember(item.posterUrl) {
        item.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(180, 260)
                .precision(Precision.INEXACT)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .crossfade(false)
                .build()
        }
    }

    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(62.dp)
                    .height(90.dp)
                    .clip(RoundedCornerShape(8.dp))
            ) {
                GeneratedPosterPlaceholder(item)
                if (posterRequest != null) {
                    AsyncImage(
                        model = posterRequest,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = BdixColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (item.imdbRating != null) {
                        ImdbRatingBadge(rating = item.imdbRating)
                    }
                    val meta = listOfNotNull(
                        item.releaseYear?.toString(),
                        item.language.takeIf { it != "Unknown" },
                        item.primaryGenre.takeIf { it != "Uncategorized" }
                    ).joinToString(" • ")
                    Text(
                        text = meta,
                        color = BdixColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (showProgress && item.durationMs > 0L) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { item.watchProgressFraction },
                        color = BdixColors.Crimson,
                        trackColor = BdixColors.SurfaceBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "${(item.watchProgressFraction * 100).toInt()}% watched",
                        color = BdixColors.TextMuted,
                        fontSize = 10.sp
                    )
                }
            }

            IconButton(onClick = onTrailingClick) {
                Icon(imageVector = trailingIcon, contentDescription = trailingDescription, tint = trailingTint)
            }
        }
    }
}

@Composable
private fun MeEmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                color = BdixColors.SurfaceElevated,
                shape = CircleShape,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = BdixColors.CrimsonSoft, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(title, color = BdixColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(subtitle, color = BdixColors.TextSecondary, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DownloadsSection(
    downloads: List<DownloadTask>,
    downloadFolderLabel: String,
    onPickDownloadFolder: () -> Unit,
    onPlayDownloadedFile: (DownloadTask) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onClearFinished: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "download_folder_bar") {
            Surface(
                color = BdixColors.Surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Download Folder (Uncapped Speed)", color = BdixColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = downloadFolderLabel.ifBlank { "Not selected yet — tap Choose Folder" },
                            color = BdixColors.TextSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = onPickDownloadFolder,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (downloadFolderLabel.isBlank()) "Choose" else "Change",
                            color = BdixColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (downloads.isEmpty()) {
            item(key = "downloads_empty") {
                Surface(
                    color = BdixColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(28.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, tint = BdixColors.Emerald, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("No Downloads Yet", color = BdixColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap Download on any movie, episode, or More (☰) Direct Link file to save directly at full uncapped CircleFTP speed.",
                            color = BdixColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        } else {
            val hasFinished = downloads.any { it.status != DownloadStatus.DOWNLOADING && it.status != DownloadStatus.RESOLVING }
            if (hasFinished) {
                item(key = "clear_finished_downloads") {
                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("${downloads.size} transfer${if (downloads.size == 1) "" else "s"}", color = BdixColors.TextSecondary, fontSize = 12.sp)
                        TextButton(onClick = onClearFinished) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null, tint = BdixColors.CrimsonSoft, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear Finished", color = BdixColors.CrimsonSoft, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            items(downloads, key = { it.id }) { task ->
                val isActive = task.status == DownloadStatus.DOWNLOADING || task.status == DownloadStatus.RESOLVING
                Surface(
                    color = BdixColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = task.title,
                                    color = BdixColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = task.fileName,
                                    color = BdixColors.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isActive) {
                                IconButton(onClick = { onCancelDownload(task.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = BdixColors.RoseError, modifier = Modifier.size(18.dp))
                                }
                            } else {
                                if (task.status == DownloadStatus.COMPLETED && !task.savedUri.isNullOrBlank()) {
                                    IconButton(onClick = { onPlayDownloadedFile(task) }) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = BdixColors.Emerald, modifier = Modifier.size(22.dp))
                                    }
                                }
                                IconButton(onClick = { onRemoveDownload(task.id) }) {
                                    Icon(Icons.Default.Close, contentDescription = "Remove", tint = BdixColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        if (isActive) {
                            if (task.totalBytes > 0L) {
                                LinearProgressIndicator(
                                    progress = { task.progressFraction },
                                    color = BdixColors.Emerald,
                                    trackColor = BdixColors.SurfaceBorder,
                                    modifier = Modifier.fillMaxWidth().height(4.dp)
                                )
                            } else {
                                LinearProgressIndicator(
                                    color = BdixColors.Emerald,
                                    trackColor = BdixColors.SurfaceBorder,
                                    modifier = Modifier.fillMaxWidth().height(4.dp)
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                        }

                        val statusDetail = when (task.status) {
                            DownloadStatus.RESOLVING -> "Connecting to CircleFTP..."
                            DownloadStatus.DOWNLOADING -> {
                                val doneStr = formatBytes(task.bytesDownloaded)
                                val totStr = if (task.totalBytes > 0L) " / ${formatBytes(task.totalBytes)}" else ""
                                val pctStr = if (task.totalBytes > 0L) " (${(task.progressFraction * 100).toInt()}%)" else ""
                                val spdStr = BdixDownloadManager.formatSpeed(task.speedBytesPerSec)
                                "$spdStr • $doneStr$totStr$pctStr"
                            }
                            DownloadStatus.COMPLETED -> "Saved to ${task.destinationLabel} • ${formatBytes(task.bytesDownloaded)}"
                            DownloadStatus.FAILED -> task.errorMessage ?: "Download failed"
                            DownloadStatus.CANCELLED -> "Cancelled"
                        }
                        val statusColor = when (task.status) {
                            DownloadStatus.DOWNLOADING, DownloadStatus.COMPLETED -> BdixColors.Emerald
                            DownloadStatus.FAILED -> BdixColors.RoseError
                            else -> BdixColors.TextSecondary
                        }
                        Text(
                            text = statusDetail,
                            color = statusColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeSettingsSection(
    settings: AppSettings,
    refreshRateInfo: RefreshRateInfo,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    onPickDownloadFolder: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onResetCatalog: () -> Unit,
    onOpenBuilderInfo: () -> Unit
) {
    var omdbKeyInput by remember(settings.omdbApiKey) { mutableStateOf(settings.omdbApiKey) }
    var tmdbKeyInput by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. Appearance & App Theme (System Default / Light / Dark + AMOLED Pitch Black + Dynamic Theme)
        item(key = "appearance_card") {
            MeSettingsCard(title = "Appearance & Theme", icon = Icons.Default.Palette) {
                Text("Theme Mode", color = BdixColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = settings.themeMode == mode
                        val chipWeight = if (mode == ThemeMode.SYSTEM) 1.35f else 0.85f
                        Surface(
                            color = if (selected) BdixColors.Crimson else BdixColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(chipWeight)
                                .clip(RoundedCornerShape(10.dp))
                                .border(
                                    1.dp,
                                    if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onUpdateSettings { it.copy(themeMode = mode) } }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp)) {
                                Text(
                                    text = mode.label,
                                    color = if (selected) Color.White else BdixColors.TextPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = BdixColors.SurfaceBorder)
                Spacer(Modifier.height(10.dp))

                // AMOLED Pitch Black Option
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AMOLED Pitch Black", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Pure #000000 black surfaces in Dark & System Dark mode.",
                            color = BdixColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.amoledPitchBlack,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(amoledPitchBlack = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = BdixColors.SurfaceBorder)
                Spacer(Modifier.height(10.dp))

                // Dynamic Theme Toggle
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Dynamic Theme", color = BdixColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "Enable custom multi-color combinations across the app.",
                            color = BdixColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Switch(
                        checked = settings.dynamicThemeEnabled,
                        onCheckedChange = { on -> onUpdateSettings { it.copy(dynamicThemeEnabled = on) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                    )
                }

                // Multiple Color Combinations — ONLY visible when Dynamic Theme is turned ON!
                AnimatedVisibility(visible = settings.dynamicThemeEnabled) {
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Text(
                            text = "Color Combination",
                            color = BdixColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(8.dp))
                        val options = remember {
                            DynamicColorSchemeOption.entries.filter { opt ->
                                opt != DynamicColorSchemeOption.WALLPAPER || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            options.forEach { option ->
                                val selected = settings.dynamicColorOption == option
                                Surface(
                                    color = if (selected) Color(option.primaryHex).copy(alpha = 0.2f) else BdixColors.SurfaceElevated,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) Color(option.primaryHex) else BdixColors.SurfaceBorder,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable { onUpdateSettings { it.copy(dynamicColorOption = option) } }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(Color(option.primaryHex))
                                        ) {
                                            if (selected) {
                                                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                            }
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .clip(CircleShape)
                                                .background(Color(option.accentHex))
                                        )
                                        Spacer(Modifier.width(7.dp))
                                        Text(
                                            text = option.label,
                                            color = BdixColors.TextPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Refresh Rate Selector
        item(key = "refresh_rate_card") {
            MeSettingsCard(title = "Display Refresh Rate", icon = Icons.Default.Speed) {
                Text(
                    text = "Active: ${refreshRateInfo.activeHz} Hz  •  Device Max: ${refreshRateInfo.maxSupportedHz} Hz",
                    color = BdixColors.Emerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(10.dp))

                val standardChoices = remember(refreshRateInfo.supportedHzOptions, refreshRateInfo.maxSupportedHz) {
                    val base = (listOf(60, 90, 120, 144) + refreshRateInfo.supportedHzOptions)
                        .filter { it in 60..refreshRateInfo.maxSupportedHz.coerceAtLeast(60) }
                        .distinct()
                        .sorted()
                    listOf(0) + base
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    standardChoices.forEach { hz ->
                        val selected = settings.preferredRefreshRateHz == hz
                        val label = if (hz == 0) "Auto (Max ${refreshRateInfo.maxSupportedHz}Hz)" else "${hz} Hz"
                        FilterChip(
                            selected = selected,
                            onClick = { onUpdateSettings { it.copy(preferredRefreshRateHz = hz) } },
                            label = { Text(label, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BdixColors.SurfaceElevated,
                                labelColor = BdixColors.TextPrimary,
                                selectedContainerColor = BdixColors.Crimson,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }

        // 3. CircleFTP + Direct Link Catalog & IMDb Metadata
        item(key = "catalog_sync_card") {
            MeSettingsCard(title = "Catalog & IMDb Metadata", icon = Icons.Default.Refresh) {
                Button(
                    onClick = onRefreshCircleFtp,
                    enabled = !isBusySyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isBusySyncing) "Syncing CircleFTP..." else "Sync CircleFTP Catalog",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.height(10.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Enrich Posters & IMDb Info", color = BdixColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("Zero-key IMDb, TVMaze & Wikipedia posters & plots.", color = BdixColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = settings.enableTvMazeEnrichment,
                        onCheckedChange = { enabled -> onUpdateSettings { it.copy(enableTvMazeEnrichment = enabled) } },
                        colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
                    )
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = omdbKeyInput,
                    onValueChange = { omdbKeyInput = it },
                    label = { Text("OMDb API Key (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = tmdbKeyInput,
                    onValueChange = { tmdbKeyInput = it },
                    label = { Text("TMDB API Key (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) } },
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Save Keys", color = BdixColors.TextPrimary, fontSize = 12.sp) }

                    Button(
                        onClick = {
                            onUpdateSettings { it.copy(omdbApiKey = omdbKeyInput.trim(), tmdbApiKey = tmdbKeyInput.trim()) }
                            onEnrichNow()
                        },
                        enabled = enrichProgress == null,
                        colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Refresh IMDb & Posters", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }

                if (enrichProgress != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Enriching (${enrichProgress.processed}/${enrichProgress.total}): ${enrichProgress.currentTitle}",
                        color = BdixColors.ImdbGold,
                        fontSize = 11.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    val frac = if (enrichProgress.total > 0) enrichProgress.processed.toFloat() / enrichProgress.total else 0f
                    LinearProgressIndicator(progress = { frac }, color = BdixColors.ImdbGold, trackColor = BdixColors.SurfaceBorder, modifier = Modifier.fillMaxWidth())
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onResetCatalog, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Text("Reset & Reload Catalog Cache", color = BdixColors.RoseError, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                }
            }
        }

        // 3b. Download Folder Path (Uncapped CircleFTP Direct Downloads)
        item(key = "download_folder_settings_card") {
            MeSettingsCard(title = "Downloads (Uncapped Speed)", icon = Icons.Default.Download) {
                Text(
                    text = settings.downloadFolderLabel.ifBlank { "No folder chosen yet — you'll be prompted on first download." },
                    color = BdixColors.TextPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onPickDownloadFolder,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (settings.downloadFolderLabel.isBlank()) "Select Download Folder" else "Change Download Folder",
                        color = BdixColors.TextPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // 4. App Info Card inside Settings (App Version, FTP Server, Playable Encoders)
        item(key = "app_info_card") {
            AppInfoCard()
        }

        // 5. Builder Info Option inside Settings
        item(key = "builder_info_option") {
            Surface(
                color = BdixColors.Surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenBuilderInfo)
            ) {
                MeMenuListRow(
                    icon = Icons.Default.Code,
                    iconTint = BdixColors.ImdbGold,
                    title = "Builder Info",
                    subtitle = "Developer, build architecture & repository details",
                    badgeCount = null,
                    onClick = onOpenBuilderInfo
                )
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun AppInfoCard() {
    MeSettingsCard(title = "App Info", icon = Icons.Default.Info) {
        AppInfoRow("App Version", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
        AppInfoRow("FTP Server", "CircleFTP (new.circleftp.net)")
        AppInfoRow(
            "Supported Encoders",
            "Video: H.264 (AVC), H.265 (HEVC), VP9, AV1\nAudio: EAC3 5.1/7.1, AC3, DTS, DTS-HD, TrueHD, AAC, Opus, FLAC, MP3"
        )
    }
}

@Composable
private fun BuilderInfoCard() {
    MeSettingsCard(title = "Builder Info", icon = Icons.Default.Code) {
        AppInfoRow("App Name", "Streamer")
        AppInfoRow("Built By", "Rume2005")
        AppInfoRow("Repository", "github.com/Rume2005/Streamer")
        AppInfoRow("Stack", "Kotlin • Jetpack Compose • Media3 ExoPlayer • 16KB FFmpeg")
        AppInfoRow("Release Build", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
        AppInfoRow("Device OS", "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE}")
    }
}

@Composable
private fun AppInfoRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = BdixColors.TextSecondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            color = BdixColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.58f)
        )
    }
}

@Composable
private fun MeSettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(14.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text(text = title, color = BdixColors.ImdbGold, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}
