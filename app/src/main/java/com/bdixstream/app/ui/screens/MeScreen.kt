package com.bdixstream.app.ui.screens

import android.graphics.Bitmap
import android.os.Build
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
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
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
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.ThemeMode
import com.bdixstream.app.ui.RefreshRateInfo
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner

/**
 * Dedicated "Me" tab hosting:
 * 1. Watch History (with resume progress & clear history)
 * 2. Watch Later (saved Movies & TV Series with quick remove)
 * 3. Settings (Refresh Rate selector, Theme Mode [System / Light / Dark], AMOLED Pitch Black,
 *    Dynamic Theme + multi-color combinations shown ONLY when Dynamic Theme is ON, CircleFTP sync,
 *    IMDb enrichment, and App Info!)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeScreen(
    watchHistory: List<MediaItemEntity>,
    watchLater: List<MediaItemEntity>,
    settings: AppSettings,
    refreshRateInfo: RefreshRateInfo,
    serverBanner: ActiveServerBanner,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    isCastConnected: Boolean,
    onSearchClick: () -> Unit,
    onCastClick: () -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onPlayNow: (MediaItemEntity) -> Unit,
    onRemoveWatchLater: (MediaItemEntity) -> Unit,
    onClearWatchHistory: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onResetCatalog: () -> Unit
) {
    // 0 = Watch History, 1 = Watch Later, 2 = Settings
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = "Me",
            serverPillText = serverBanner.statusText,
            isServerOnline = serverBanner.isOnline,
            isCastConnected = isCastConnected,
            onServerPillClick = onRefreshCircleFtp,
            onSearchClick = onSearchClick,
            onCastClick = onCastClick
        )

        // 3-way Section Switcher: Watch History | Watch Later | Settings
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            MeSectionPill(
                label = "History (${watchHistory.size})",
                icon = Icons.Default.History,
                selected = selectedSection == 0,
                onClick = { selectedSection = 0 },
                modifier = Modifier.weight(1f)
            )
            MeSectionPill(
                label = "Watch Later (${watchLater.size})",
                icon = Icons.Default.Bookmark,
                selected = selectedSection == 1,
                onClick = { selectedSection = 1 },
                modifier = Modifier.weight(1.1f)
            )
            MeSectionPill(
                label = "Settings",
                icon = Icons.Default.Settings,
                selected = selectedSection == 2,
                onClick = { selectedSection = 2 },
                modifier = Modifier.weight(0.95f)
            )
        }

        when (selectedSection) {
            0 -> WatchHistorySection(
                items = watchHistory,
                onOpenDetail = onOpenDetail,
                onPlayNow = onPlayNow,
                onClearHistory = onClearWatchHistory
            )
            1 -> WatchLaterSection(
                items = watchLater,
                onOpenDetail = onOpenDetail,
                onPlayNow = onPlayNow,
                onRemoveWatchLater = onRemoveWatchLater
            )
            else -> MeSettingsSection(
                settings = settings,
                refreshRateInfo = refreshRateInfo,
                enrichProgress = enrichProgress,
                isBusySyncing = isBusySyncing,
                onRefreshCircleFtp = onRefreshCircleFtp,
                onUpdateSettings = onUpdateSettings,
                onEnrichNow = onEnrichNow,
                onResetCatalog = onResetCatalog
            )
        }
    }
}

@Composable
private fun MeSectionPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) BdixColors.Crimson else BdixColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) Color.White else BdixColors.TextSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = label,
                color = if (selected) Color.White else BdixColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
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
                    text = "Recently Watched",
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
    onPlayNow: (MediaItemEntity) -> Unit,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeSettingsSection(
    settings: AppSettings,
    refreshRateInfo: RefreshRateInfo,
    enrichProgress: EnrichProgress?,
    isBusySyncing: Boolean,
    onRefreshCircleFtp: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onEnrichNow: () -> Unit,
    onResetCatalog: () -> Unit
) {
    var omdbKeyInput by remember(settings.omdbApiKey) { mutableStateOf(settings.omdbApiKey) }
    var tmdbKeyInput by remember(settings.tmdbApiKey) { mutableStateOf(settings.tmdbApiKey) }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // 1. Appearance & App Theme (System / Light / Dark + AMOLED Pitch Black + Dynamic Theme Color Combinations)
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

        // 2. Refresh Rate Selector (User chooses Auto Max, 60Hz, 90Hz, 120Hz, 144Hz)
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

        // 3. CircleFTP Catalog & IMDb Metadata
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
                        text = if (isBusySyncing) "Syncing Catalog..." else "Sync Latest Movies & Series",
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

        // 4. App Info Card
        item(key = "app_info_card") {
            MeSettingsCard(title = "App Info", icon = Icons.Default.Info) {
                AppInfoRow("App Name", "BDIXStream")
                AppInfoRow("Version", "v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})")
                AppInfoRow("Audio & Video Engine", "Media3 ExoPlayer 1.4.1 + FFmpeg (EAC3 5.1 / AC3 / DTS)")
                AppInfoRow("Display Refresh Rate", "${refreshRateInfo.activeHz} Hz (Max ${refreshRateInfo.maxSupportedHz} Hz)")
                AppInfoRow("Media Source", "CircleFTP (http://new.circleftp.net/)")
                AppInfoRow("Device", "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE}")
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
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
