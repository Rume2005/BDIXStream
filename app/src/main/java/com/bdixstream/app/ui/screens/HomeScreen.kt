package com.bdixstream.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.components.MediaPosterCard
import com.bdixstream.app.ui.components.SectionHeader
import com.bdixstream.app.ui.components.StatusDot
import com.bdixstream.app.ui.theme.BdixColors

@Composable
fun HomeScreen(
    servers: List<BdixServerEntity>,
    allMedia: List<MediaItemEntity>,
    continueWatching: List<MediaItemEntity>,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    diagnostics: NetworkDiagnostics,
    isScanning: Boolean,
    onScanServers: () -> Unit,
    onOpenServersTab: () -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onPlayNow: (MediaItemEntity) -> Unit,
    onQuickSelectLanguage: (String) -> Unit,
    onQuickSelectGenre: (String) -> Unit,
    onSeeAllByType: (MediaType, SortOption) -> Unit
) {
    val onlineServers = remember(servers) { servers.filter { it.status == ServerStatus.ONLINE } }
    val fastestServer = remember(onlineServers) {
        onlineServers.filterNot { it.isDemo }.minByOrNull { it.latencyMs ?: Long.MAX_VALUE }
            ?: onlineServers.firstOrNull()
    }

    val topRated = remember(allMedia) {
        allMedia.sortedWith(
            compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                .thenByDescending { it.releaseYear ?: 0 }
        ).take(12)
    }
    val movies = remember(allMedia) {
        allMedia.filter { it.mediaType == MediaType.MOVIE }
            .sortedByDescending { it.imdbRating ?: 0.0 }
            .take(12)
    }
    val series = remember(allMedia) {
        allMedia.filter { it.mediaType == MediaType.TV_SERIES }
            .sortedByDescending { it.imdbRating ?: 0.0 }
            .take(12)
    }
    val latestReleases = remember(allMedia) {
        allMedia.sortedWith(
            compareByDescending<MediaItemEntity> { it.releaseYear ?: 0 }
                .thenByDescending { it.imdbRating ?: 0.0 }
        ).take(12)
    }
    val featured = remember(topRated) { topRated.firstOrNull() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Connected BDIX Server Status Strip
        item {
            ConnectedBdixHeaderStrip(
                onlineCount = onlineServers.size,
                totalCount = servers.size,
                fastestServer = fastestServer,
                diagnostics = diagnostics,
                isScanning = isScanning,
                onScanClick = onScanServers,
                onOpenServers = onOpenServersTab
            )
        }

        // Featured Hero Banner
        if (featured != null) {
            item {
                FeaturedHeroBanner(
                    item = featured,
                    onPlayClick = { onPlayNow(featured) },
                    onDetailsClick = { onOpenDetail(featured) }
                )
            }
        } else {
            item {
                EmptyLibraryWelcomeCard(
                    onScanClick = onScanServers,
                    onOpenServers = onOpenServersTab
                )
            }
        }

        // Continue Watching
        if (continueWatching.isNotEmpty()) {
            item {
                SectionHeader(title = "Continue Watching")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(continueWatching, key = { "cw_${it.id}" }) { item ->
                        MediaPosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.width(124.dp)
                        )
                    }
                }
            }
        }

        // Browse by Language Quick Bar
        if (availableLanguages.isNotEmpty()) {
            item {
                SectionHeader(title = "Browse by Language")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableLanguages) { lang ->
                        FilterChip(
                            selected = false,
                            onClick = { onQuickSelectLanguage(lang) },
                            label = { Text(lang, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BdixColors.SurfaceElevated,
                                labelColor = BdixColors.TextPrimary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = false,
                                borderColor = BdixColors.SurfaceBorder
                            )
                        )
                    }
                }
            }
        }

        // Top IMDb Rated Rail
        if (topRated.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Top IMDb Rated",
                    actionLabel = "See All",
                    onActionClick = { onSeeAllByType(MediaType.MOVIE, SortOption.IMDB_RATING_DESC) }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(topRated, key = { "top_${it.id}" }) { item ->
                        MediaPosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.width(126.dp)
                        )
                    }
                }
            }
        }

        // Browse by Genre Quick Bar
        if (availableGenres.isNotEmpty()) {
            item {
                SectionHeader(title = "Explore Genres")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(availableGenres.take(14)) { genre ->
                        FilterChip(
                            selected = false,
                            onClick = { onQuickSelectGenre(genre) },
                            label = { Text(genre, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BdixColors.Surface,
                                labelColor = BdixColors.TextSecondary
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = false,
                                borderColor = BdixColors.SurfaceBorder
                            )
                        )
                    }
                }
            }
        }

        // Movies Carousel
        if (movies.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Movies (${allMedia.count { it.mediaType == MediaType.MOVIE }})",
                    actionLabel = "All Movies",
                    onActionClick = { onSeeAllByType(MediaType.MOVIE, SortOption.IMDB_RATING_DESC) }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(movies, key = { "mv_${it.id}" }) { item ->
                        MediaPosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.width(126.dp)
                        )
                    }
                }
            }
        }

        // TV Series Carousel
        if (series.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "TV Series (${allMedia.count { it.mediaType == MediaType.TV_SERIES }})",
                    actionLabel = "All Series",
                    onActionClick = { onSeeAllByType(MediaType.TV_SERIES, SortOption.IMDB_RATING_DESC) }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(series, key = { "tv_${it.id}" }) { item ->
                        MediaPosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.width(126.dp)
                        )
                    }
                }
            }
        }

        // Latest by Release Year
        if (latestReleases.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Latest Releases",
                    actionLabel = "By Year",
                    onActionClick = { onSeeAllByType(MediaType.MOVIE, SortOption.YEAR_DESC) }
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(latestReleases, key = { "yr_${it.id}" }) { item ->
                        MediaPosterCard(
                            item = item,
                            onClick = { onOpenDetail(item) },
                            modifier = Modifier.width(126.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectedBdixHeaderStrip(
    onlineCount: Int,
    totalCount: Int,
    fastestServer: BdixServerEntity?,
    diagnostics: NetworkDiagnostics,
    isScanning: Boolean,
    onScanClick: () -> Unit,
    onOpenServers: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "BDIX",
                    color = BdixColors.Crimson,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp
                )
                Text(
                    text = "Stream",
                    color = BdixColors.TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Surface(
                color = BdixColors.SurfaceElevated,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(20.dp))
                    .clickable(onClick = onScanClick)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Radar,
                        contentDescription = null,
                        tint = if (isScanning) BdixColors.ImdbGold else BdixColors.Emerald,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isScanning) "Scanning..." else "Scan BDIX",
                        color = BdixColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Compact Connected Server & ISP Banner
        Surface(
            color = BdixColors.Surface,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenServers)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                StatusDot(color = if (onlineCount > 0) BdixColors.Emerald else BdixColors.Amber)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$onlineCount/$totalCount BDIX Servers Connected" +
                            (fastestServer?.latencyMs?.let { " • ${it}ms" } ?: ""),
                        color = BdixColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    val ispSummary = listOfNotNull(
                        diagnostics.ispName,
                        diagnostics.connectionType.takeIf { it != "Checking..." },
                        fastestServer?.name?.let { "Active: $it" }
                    ).joinToString(" • ")
                    Text(
                        text = ispSummary.ifBlank { "Tap to inspect connected BDIX FTP server details" },
                        color = BdixColors.TextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.Default.Dns,
                    contentDescription = "Server details",
                    tint = BdixColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun FeaturedHeroBanner(
    item: MediaItemEntity,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(250.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onDetailsClick)
    ) {
        val imageUrl = item.backdropUrl ?: item.posterUrl
        if (!imageUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = imageUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                error = { GeneratedPosterPlaceholder(item) }
            )
        } else {
            GeneratedPosterPlaceholder(item)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.15f),
                        0.45f to Color.Black.copy(alpha = 0.55f),
                        1.0f to Color(0xF50A0D14)
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.imdbRating != null) {
                    ImdbRatingBadge(rating = item.imdbRating, showLabel = true)
                }
                Surface(
                    color = BdixColors.SurfaceElevated.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = listOfNotNull(
                            item.mediaType.label,
                            item.releaseYear?.toString(),
                            item.language
                        ).joinToString(" • "),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text(
                text = item.title,
                color = Color.White,
                fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = item.genres,
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPlayClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play Now", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }

                OutlinedButton(
                    onClick = onDetailsClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Details", color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryWelcomeCard(
    onScanClick: () -> Unit,
    onOpenServers: () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Connect Your BDIX FTP Server",
                color = BdixColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Scan your Bangladesh ISP network to detect connected BDIX movie & TV servers, or add your custom FTP/h5ai/Emby server URL.",
                color = BdixColors.TextSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onScanClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson)
                ) {
                    Text("Scan BDIX Now")
                }
                OutlinedButton(onClick = onOpenServers) {
                    Text("Manage Servers", color = Color.White)
                }
            }
        }
    }
}
