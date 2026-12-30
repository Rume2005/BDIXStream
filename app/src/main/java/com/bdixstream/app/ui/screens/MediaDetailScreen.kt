package com.bdixstream.app.ui.screens

import android.graphics.Bitmap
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
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.ui.components.GeneratedPosterPlaceholder
import com.bdixstream.app.ui.components.ImdbRatingBadge
import com.bdixstream.app.ui.components.formatBytes
import com.bdixstream.app.ui.theme.BdixColors

private val DetailScrim = Brush.verticalGradient(
    0.0f to Color(0x8C000000),
    0.45f to Color(0x59000000),
    1.0f to BdixColors.Background
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediaDetailScreen(
    media: MediaItemEntity?,
    episodes: List<EpisodeEntity>,
    isLoadingDetail: Boolean,
    isCastConnected: Boolean,
    onBack: () -> Unit,
    onCastClick: (title: String, streamUrl: String) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onPlayMedia: (MediaItemEntity) -> Unit,
    onPlayEpisode: (MediaItemEntity, EpisodeEntity) -> Unit
) {
    if (media == null) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(BdixColors.Background)
        ) {
            if (isLoadingDetail) {
                CircularProgressIndicator(color = BdixColors.Crimson)
            } else {
                Text("Media item not found", color = BdixColors.TextSecondary)
            }
        }
        return
    }

    val context = LocalContext.current
    val seasons = remember(episodes) { episodes.map { it.seasonNumber }.distinct().sorted() }
    var selectedSeason by remember(seasons) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }
    val seasonEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.seasonNumber == selectedSeason }
    }

    val isEpisodic = media.mediaType == MediaType.TV_SERIES || media.mediaType == MediaType.TV_SHOW
    val primaryStreamUrl = remember(media, episodes, isEpisodic) {
        if (isEpisodic && episodes.isNotEmpty()) episodes.first().streamUrl
        else media.streamUrl
    }

    val subtitleCount = remember(media.subtitleTracksJson) { media.subtitleTracks().size }
    val externalAudioCount = remember(media.audioTracksJson) { media.audioTracks().size }

    val heroUrl = media.backdropUrl ?: media.posterUrl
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
    val posterRequest = remember(media.posterUrl) {
        media.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(240, 360)
                .precision(Precision.INEXACT)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .crossfade(false)
                .build()
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item(key = "detail_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
            ) {
                GeneratedPosterPlaceholder(media)
                if (heroRequest != null) {
                    AsyncImage(
                        model = heroRequest,
                        contentDescription = media.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(modifier = Modifier.fillMaxSize().background(DetailScrim))

                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.background(Color(0x80000000), CircleShape)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IconButton(
                            onClick = { onToggleFavorite(media) },
                            modifier = Modifier.background(Color(0x80000000), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (media.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Favorite",
                                tint = if (media.isFavorite) BdixColors.Crimson else Color.White
                            )
                        }

                        IconButton(
                            onClick = { onCastClick(media.title, primaryStreamUrl) },
                            modifier = Modifier.background(Color(0x80000000), CircleShape)
                        ) {
                            Icon(
                                imageVector = if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                                contentDescription = "Cast to TV",
                                tint = if (isCastConnected) BdixColors.Emerald else Color.White
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(136.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
                    ) {
                        GeneratedPosterPlaceholder(media)
                        if (posterRequest != null) {
                            AsyncImage(
                                model = posterRequest,
                                contentDescription = media.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val typeBg = when (media.mediaType) {
                                MediaType.MOVIE -> BdixColors.Crimson
                                MediaType.TV_SERIES -> BdixColors.SkyBlue
                                MediaType.TV_SHOW -> BdixColors.ImdbGold
                            }
                            Surface(
                                color = typeBg,
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = media.mediaType.label.uppercase(),
                                    color = if (media.mediaType == MediaType.MOVIE) Color.White else Color(0xFF0A0D14),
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
                            fontSize = 21.sp,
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

        item(key = "detail_meta") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Spacer(Modifier.height(8.dp))

                val specs = buildList {
                    media.releaseYear?.let { add(it.toString()) }
                    if (media.language != "Unknown") add(media.language)
                    if (isEpisodic && episodes.isNotEmpty()) {
                        add("${seasons.size} Season${if (seasons.size == 1) "" else "s"} • ${episodes.size} Episodes")
                    } else if (media.runtimeMinutes != null && media.runtimeMinutes > 0) {
                        add("${media.runtimeMinutes} min")
                    }
                    formatBytes(media.fileSizeBytes).takeIf { it.isNotBlank() }?.let { add(it) }
                }.joinToString("  •  ")

                if (specs.isNotBlank()) {
                    Text(text = specs, color = BdixColors.TextSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }

                Spacer(Modifier.height(10.dp))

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

                // Built-in Native Play CTA (100% in-app CircleFTP playback, zero external player)
                val primaryCta = when {
                    isEpisodic && episodes.isNotEmpty() -> "Play ${episodes.first().episodeCode}"
                    isLoadingDetail -> "Connecting to CircleFTP..."
                    media.lastPositionMs > 5_000L -> "Resume Playing"
                    else -> "Play from CircleFTP"
                }

                Button(
                    onClick = {
                        if (isEpisodic && episodes.isNotEmpty()) {
                            onPlayEpisode(media, episodes.first())
                        } else {
                            onPlayMedia(media)
                        }
                    },
                    enabled = !isLoadingDetail || media.mediaType == MediaType.MOVIE,
                    colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(primaryCta, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                // CircleFTP Source & Multi-Audio/Subtitle Info
                Spacer(Modifier.height(14.dp))
                Surface(
                    color = BdixColors.Surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = BdixColors.Emerald, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Streams directly from CircleFTP (new.circleftp.net)",
                                color = BdixColors.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(
                            text = media.originalFileName,
                            color = BdixColors.TextMuted,
                            fontSize = 11.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Audiotrack, contentDescription = null, tint = BdixColors.SkyBlue, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (externalAudioCount > 0) {
                                    "Multi-audio + $externalAudioCount FTP audio file(s) selectable in player"
                                } else {
                                    "Multi-audio & FTP subtitle auto-detection enabled in player"
                                },
                                color = BdixColors.SkyBlue,
                                fontSize = 11.sp
                            )
                        }
                        if (subtitleCount > 0 || !media.subtitleUrl.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Subtitles, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${subtitleCount.coerceAtLeast(1)} FTP subtitle file(s) ready",
                                    color = BdixColors.ImdbGold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }

                if (!media.overview.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Text("Synopsis", color = BdixColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(text = media.overview, color = BdixColors.TextSecondary, fontSize = 13.sp, lineHeight = 20.sp)
                }
            }
        }

        // TV Series & TV Shows Season Tabs & Episodes (live-fetched from CircleFTP)
        if (isEpisodic) {
            item(key = "episodes_header") {
                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Text("Episodes", color = BdixColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    if (isLoadingDetail) {
                        Spacer(Modifier.width(10.dp))
                        CircularProgressIndicator(color = BdixColors.ImdbGold, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (seasons.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(seasons, key = { "season_$it" }) { sNum ->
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
                } else if (!isLoadingDetail) {
                    Text(
                        text = "Tap Play from CircleFTP above to stream directly, or ensure CircleFTP Wi-Fi is connected for multi-episode listing.",
                        color = BdixColors.TextMuted,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            items(seasonEpisodes, key = { it.id }, contentType = { "episode" }) { ep ->
                EpisodeRowItem(
                    episode = ep,
                    onPlay = { onPlayEpisode(media, ep) }
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowItem(
    episode: EpisodeEntity,
    onPlay: () -> Unit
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
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = BdixColors.CrimsonSoft)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(episode.episodeCode, color = BdixColors.ImdbGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        if (!episode.quality.isNullOrBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(episode.quality, color = BdixColors.TextMuted, fontSize = 11.sp)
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
