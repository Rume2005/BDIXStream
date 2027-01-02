package com.bdixstream.app.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.components.MediaPosterCard
import com.bdixstream.app.ui.components.SectionHeader
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner
import com.bdixstream.app.ui.viewmodel.HomeSections

private val HeroShape = RoundedCornerShape(16.dp)
private val HeroScrim = Brush.verticalGradient(
    0.0f to Color(0x26000000),
    0.45f to Color(0x8C000000),
    1.0f to Color(0xF50A0D14)
)

@Composable
fun HomeScreen(
    sections: HomeSections,
    continueWatching: List<MediaItemEntity>,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    serverBanner: ActiveServerBanner,
    connectionError: String? = null,
    isBusySyncing: Boolean,
    isCastConnected: Boolean,
    onMenuClick: () -> Unit,
    onCastClick: () -> Unit,
    onSearchClick: () -> Unit,
    onRefreshCircleFtp: () -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit,
    onPlayNow: (MediaItemEntity) -> Unit,
    onQuickSelectLanguage: (String) -> Unit,
    onQuickSelectGenre: (String) -> Unit,
    onOpenMoviesTab: () -> Unit,
    onOpenSeriesTab: () -> Unit
) {
    val isOffline = !connectionError.isNullOrBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = "Streamer",
            isBrandTitle = true,
            isCastConnected = isCastConnected,
            menuEnabled = !isOffline,
            searchEnabled = !isOffline,
            onMenuClick = onMenuClick,
            onSearchClick = onSearchClick,
            onCastClick = onCastClick
        )

        if (isBusySyncing) {
            LinearProgressIndicator(
                color = BdixColors.Crimson,
                trackColor = BdixColors.SurfaceElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        // When CircleFTP fails to connect: remove ALL Home contents and display only ":(" + error message
        if (isOffline) {
            CircleFtpOfflineFullScreen(
                errorMessage = connectionError.orEmpty(),
                isBusySyncing = isBusySyncing,
                onRetry = onRefreshCircleFtp
            )
            return
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Featured Hero Banner
            if (sections.featured != null) {
                item(key = "hero", contentType = "hero") {
                    FeaturedHeroBanner(
                        item = sections.featured,
                        onPlayClick = { onPlayNow(sections.featured) },
                        onDetailsClick = { onOpenDetail(sections.featured) }
                    )
                }
            } else {
                item(key = "empty_welcome", contentType = "empty") {
                    EmptyLibraryCard(isBusySyncing = isBusySyncing, onRefresh = onRefreshCircleFtp)
                }
            }

            // Continue Watching
            if (continueWatching.isNotEmpty()) {
                item(key = "continue_watching", contentType = "rail") {
                    SectionHeader(title = "Continue Watching")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(continueWatching, key = { "cw_${it.id}" }, contentType = { "poster" }) { item ->
                            MediaPosterCard(
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = Modifier.width(120.dp)
                            )
                        }
                    }
                }
            }

            // Quick Language Filter Strip
            if (availableLanguages.isNotEmpty()) {
                item(key = "languages", contentType = "chips") {
                    SectionHeader(title = "Browse by Language")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(availableLanguages, key = { "lang_$it" }) { lang ->
                            FilterChip(
                                selected = false,
                                onClick = { onQuickSelectLanguage(lang) },
                                label = { Text(lang, fontSize = 12.sp, fontWeight = FontWeight.Medium) },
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

            // Recently Added
            if (sections.topRated.isNotEmpty()) {
                item(key = "recently_added", contentType = "rail") {
                    SectionHeader(title = "Recently Added")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(sections.topRated, key = { "rec_${it.id}" }, contentType = { "poster" }) { item ->
                            MediaPosterCard(
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = Modifier.width(122.dp)
                            )
                        }
                    }
                }
            }

            // Explore Genres Strip
            if (availableGenres.isNotEmpty()) {
                item(key = "genres", contentType = "chips") {
                    SectionHeader(title = "Explore Genres")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(availableGenres.take(12), key = { "gen_$it" }) { genre ->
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

            // Movies Rail
            if (sections.movies.isNotEmpty()) {
                item(key = "movies_rail", contentType = "rail") {
                    SectionHeader(
                        title = "Movies (${sections.totalMovieCount})",
                        actionLabel = "All Movies",
                        onActionClick = onOpenMoviesTab
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(sections.movies, key = { "mv_${it.id}" }, contentType = { "poster" }) { item ->
                            MediaPosterCard(
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = Modifier.width(122.dp)
                            )
                        }
                    }
                }
            }

            // TV Series Rail
            if (sections.series.isNotEmpty()) {
                item(key = "series_rail", contentType = "rail") {
                    SectionHeader(
                        title = "TV Series (${sections.totalSeriesCount})",
                        actionLabel = "All Series",
                        onActionClick = onOpenSeriesTab
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(sections.series, key = { "tv_${it.id}" }, contentType = { "poster" }) { item ->
                            MediaPosterCard(
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = Modifier.width(122.dp)
                            )
                        }
                    }
                }
            }

            // Latest Releases Rail
            if (sections.latestReleases.isNotEmpty()) {
                item(key = "latest_rail", contentType = "rail") {
                    SectionHeader(title = "Latest Releases")
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(sections.latestReleases, key = { "yr_${it.id}" }, contentType = { "poster" }) { item ->
                            MediaPosterCard(
                                item = item,
                                onClick = { onOpenDetail(item) },
                                modifier = Modifier.width(122.dp)
                            )
                        }
                    }
                }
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
    val context = LocalContext.current
    val heroUrl = item.backdropUrl ?: item.posterUrl
    val heroRequest = remember(heroUrl) {
        heroUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(720, 420)
                .precision(Precision.INEXACT)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .crossfade(false)
                .build()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(254.dp)
            .clip(HeroShape)
            .border(1.dp, BdixColors.SurfaceBorder, HeroShape)
            .clickable(onClick = onDetailsClick)
    ) {
        GeneratedPosterPlaceholder(item)
        if (heroRequest != null) {
            AsyncImage(
                model = heroRequest,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Box(modifier = Modifier.fillMaxSize().background(HeroScrim))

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
                Surface(color = Color(0xCC1B2232), shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = listOfNotNull(item.mediaType.label, item.releaseYear?.toString(), item.language).joinToString(" • "),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = item.title,
                color = Color.White,
                fontSize = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
            )

            Text(
                text = item.genres,
                color = Color(0xFFCBD5E1),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (!item.overview.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.overview,
                    color = Color(0xFFD6DCE8),
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onPlayClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Play Now", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }

                OutlinedButton(
                    onClick = onDetailsClick,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Details", color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun CircleFtpOfflineFullScreen(
    errorMessage: String,
    isBusySyncing: Boolean,
    onRetry: () -> Unit
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = ":(",
                color = BdixColors.Crimson,
                fontSize = 68.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = errorMessage,
                color = BdixColors.TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 22.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            Button(
                onClick = onRetry,
                enabled = !isBusySyncing,
                colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 11.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isBusySyncing) "Connecting to CircleFTP..." else "Retry Connection",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    isBusySyncing: Boolean,
    onRefresh: () -> Unit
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
                text = if (isBusySyncing) "Loading CircleFTP Catalog..." else "CircleFTP Catalog Ready to Sync",
                color = BdixColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Fetching available Movies & TV Series directly from http://new.circleftp.net/ API.",
                color = BdixColors.TextSecondary,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRefresh,
                enabled = !isBusySyncing,
                colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (isBusySyncing) "Syncing..." else "Sync CircleFTP Now")
            }
        }
    }
}
