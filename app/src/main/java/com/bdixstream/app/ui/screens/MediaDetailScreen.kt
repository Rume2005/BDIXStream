package com.bdixstream.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.components.formatBytes
import com.bdixstream.app.ui.theme.BdixColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    media: MediaItemEntity?,
    episodes: List<EpisodeEntity>,
    onBack: () -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onPlayMedia: (MediaItemEntity) -> Unit,
    onPlayEpisode: (MediaItemEntity, EpisodeEntity) -> Unit,
    onOpenExternal: (title: String, streamUrl: String, subtitleUrl: String?) -> Unit
) {
    if (media == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(BdixColors.Background)
        ) {
            Text("Media item not found", color = BdixColors.TextSecondary)
        }
        return
    }

    val seasons = remember(episodes) {
        episodes.map { it.seasonNumber }.distinct().sorted()
    }
    var selectedSeason by remember(seasons) {
        mutableIntStateOf(seasons.firstOrNull() ?: 1)
    }
    val seasonEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.seasonNumber == selectedSeason }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        // Backdrop + Poster Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            ) {
                val heroUrl = media.backdropUrl ?: media.posterUrl
                if (!heroUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = heroUrl,
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = { GeneratedPosterPlaceholder(media) }
                    )
                } else {
                    GeneratedPosterPlaceholder(media)
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Black.copy(alpha = 0.55f),
                                0.45f to Color.Black.copy(alpha = 0.35f),
                                1.0f to BdixColors.Background
                            )
                        )
                )

                // Top Bar
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    IconButton(
                        onClick = { onToggleFavorite(media) },
                        modifier = Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape)
                    ) {
                        Icon(
                            imageVector = if (media.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = "Favorite",
                            tint = if (media.isFavorite) BdixColors.Crimson else Color.White
                        )
                    }
                }

                // Bottom Poster + Title Block
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .height(142.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
                    ) {
                        if (!media.posterUrl.isNullOrBlank()) {
                            SubcomposeAsyncImage(
                                model = media.posterUrl,
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = { GeneratedPosterPlaceholder(media) }
                            )
                        } else {
                            GeneratedPosterPlaceholder(media)
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = if (media.mediaType == MediaType.TV_SERIES) BdixColors.SkyBlue else BdixColors.Crimson,
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = media.mediaType.label.uppercase(),
                                    color = if (media.mediaType == MediaType.TV_SERIES) Color(0xFF0A0D14) else Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            if (!media.quality.isNullOrBlank()) {
                                Surface(color = BdixColors.SurfaceElevated, shape = RoundedCornerShape(5.dp)) {
                                    Text(
                                        text = media.quality,
                                        color = BdixColors.ImdbGold,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = media.title,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (media.imdbRating != null) {
                                ImdbRatingBadge(rating = media.imdbRating, showLabel = true)
                            }
                            if (!media.imdbVotes.isNullOrBlank()) {
                                Text("${media.imdbVotes} votes", color = BdixColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        // Metadata Specs Row (Year, Language, Runtime / Seasons, Size)
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))

                val specs = buildList {
                    media.releaseYear?.let { add(it.toString()) }
                    if (media.language != "Unknown") add(media.language)
                    if (media.mediaType == MediaType.TV_SERIES && episodes.isNotEmpty()) {
                        add("${seasons.size} Season${if (seasons.size == 1) "" else "s"} • ${episodes.size} Episodes")
                    } else if (media.runtimeMinutes != null && media.runtimeMinutes > 0) {
                        add("${media.runtimeMinutes} min")
                    }
                    formatBytes(media.fileSizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString("  •  ")

                if (specs.isNotBlank()) {
                    Text(
                        text = specs,
                        color = BdixColors.TextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Genre Pills
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    media.genreList().forEach { genre ->
                        Surface(
                            color = BdixColors.SurfaceElevated,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.border(0.75.dp, BdixColors.SurfaceBorder, RoundedCornerShape(8.dp))
                        ) {
                            Text(
                                text = genre,
                                color = BdixColors.TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Play & External Player Buttons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val primaryCta = when {
                        media.mediaType == MediaType.TV_SERIES && episodes.isNotEmpty() -> {
                            val firstEp = episodes.first()
                            "Play ${firstEp.episodeCode}"
                        }
                        media.lastPositionMs > 5_000L -> "Resume Movie"
                        else -> "Play Movie"
                    }

                    Button(
                        onClick = {
                            if (media.mediaType == MediaType.TV_SERIES && episodes.isNotEmpty()) {
                                onPlayEpisode(media, episodes.first())
                            } else {
                                onPlayMedia(media)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(primaryCta, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }

                    OutlinedButton(
                        onClick = {
                            val url = if (media.mediaType == MediaType.TV_SERIES && episodes.isNotEmpty()) {
                                episodes.first().streamUrl
                            } else media.streamUrl
                            onOpenExternal(media.title, url, media.subtitleUrl)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(46.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("VLC / MX", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                // Connected BDIX Server Source Card
                Spacer(Modifier.height(14.dp))
                Surface(
                    color = BdixColors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = BdixColors.Emerald, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Hosted on ${media.serverName}",
                                color = BdixColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = media.originalFileName,
                            color = BdixColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!media.subtitleUrl.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Subtitles, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Auto-detected BDIX subtitle track ready",
                                    color = BdixColors.ImdbGold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                // Synopsis
                if (!media.overview.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text("Synopsis", color = BdixColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = media.overview,
                        color = BdixColors.TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp
                    )
                }
            }
        }

        // TV Series Season Tabs & Episodes
        if (media.mediaType == MediaType.TV_SERIES && episodes.isNotEmpty()) {
            item {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Episodes",
                    color = BdixColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(seasons) { sNum ->
                        FilterChip(
                            selected = selectedSeason == sNum,
                            onClick = { selectedSeason = sNum },
                            label = { Text("Season $sNum", fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = BdixColors.Surface,
                                labelColor = BdixColors.TextSecondary,
                                selectedContainerColor = BdixColors.Crimson,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            items(seasonEpisodes, key = { it.id }) { ep ->
                EpisodeRowItem(
                    episode = ep,
                    onPlay = { onPlayEpisode(media, ep) },
                    onExternal = {
                        onOpenExternal("${media.title} - ${ep.episodeCode}", ep.streamUrl, ep.subtitleUrl)
                    }
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowItem(
    episode: EpisodeEntity,
    onPlay: () -> Unit,
    onExternal: () -> Unit
) {
    Surface(
        color = BdixColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onPlay)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = BdixColors.Crimson.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = BdixColors.CrimsonSoft)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = episode.episodeCode,
                            color = BdixColors.ImdbGold,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (!episode.quality.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = episode.quality,
                                color = BdixColors.TextMuted,
                                fontSize = 11.sp
                            )
                        }
                        val sizeStr = formatBytes(episode.fileSizeBytes)
                        if (sizeStr.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text("• $sizeStr", color = BdixColors.TextMuted, fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = episode.title,
                        color = BdixColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = episode.fileName,
                        color = BdixColors.TextMuted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onExternal) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "External Player", tint = BdixColors.TextSecondary, modifier = Modifier.size(18.dp))
                }
            }

            if (episode.progressFraction > 0.01f) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { episode.progressFraction },
                    color = BdixColors.Crimson,
                    trackColor = BdixColors.SurfaceBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                )
            }
        }
    }
}
