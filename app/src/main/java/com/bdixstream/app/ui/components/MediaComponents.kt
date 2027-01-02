package com.bdixstream.app.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.ui.theme.BdixColors
import java.util.Locale
import kotlin.math.abs

// Pre-allocated static shapes and gradients to avoid per-card allocations during scrolling
private val PosterCardShape = RoundedCornerShape(12.dp)
private val BadgeShape6 = RoundedCornerShape(6.dp)
private val BadgeShape4 = RoundedCornerShape(4.dp)
private val PosterVignetteBrush = Brush.verticalGradient(
    listOf(Color.Transparent, Color(0xD9000000))
)
private val PlaceholderPalettes = listOf(
    Color(0xFF1A2438),
    Color(0xFF2B1938),
    Color(0xFF132A3A),
    Color(0xFF341820),
    Color(0xFF183028)
)

/**
 * Shared top app bar with top-left 3-line "More" menu (or back arrow), screen branding/title,
 * optional status pill, and persistent top-right Search + Cast buttons.
 */
@Composable
fun BdixTopBar(
    title: String,
    isBrandTitle: Boolean = false,
    serverPillText: String? = null,
    isServerOnline: Boolean = false,
    isCastConnected: Boolean = false,
    menuEnabled: Boolean = true,
    searchEnabled: Boolean = true,
    onMenuClick: (() -> Unit)? = null,
    onBackClick: (() -> Unit)? = null,
    onServerPillClick: (() -> Unit)? = null,
    onSearchClick: (() -> Unit)? = null,
    onCastClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(BdixColors.Background)
            .statusBarsPadding()
            .height(56.dp)
            .padding(horizontal = 4.dp)
    ) {
        if (onBackClick != null) {
            IconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = BdixColors.TextPrimary
                )
            }
        } else if (onMenuClick != null) {
            IconButton(
                onClick = onMenuClick,
                enabled = menuEnabled,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "More",
                    tint = if (menuEnabled) BdixColors.TextPrimary else BdixColors.TextMuted.copy(alpha = 0.4f)
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }

        // Single weighted title container ensures Search & Cast icons remain locked at the exact same right-edge coordinates across all tabs
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            if (isBrandTitle) {
                Text(
                    text = "Streamer",
                    color = BdixColors.Crimson,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.6.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = title,
                    color = BdixColors.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
                )
            }
        }

        if (!serverPillText.isNullOrBlank()) {
            Surface(
                color = BdixColors.SurfaceElevated,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .padding(end = 4.dp)
                    .border(0.75.dp, BdixColors.SurfaceBorder, RoundedCornerShape(20.dp))
                    .then(if (onServerPillClick != null) Modifier.clickable(onClick = onServerPillClick) else Modifier)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    StatusDot(color = if (isServerOnline) BdixColors.Emerald else BdixColors.Amber)
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = serverPillText,
                        color = BdixColors.TextPrimary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Top-right Search icon — fixed 48dp slot
        if (onSearchClick != null) {
            IconButton(
                onClick = onSearchClick,
                enabled = searchEnabled,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = if (searchEnabled) BdixColors.TextPrimary else BdixColors.TextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(23.dp)
                )
            }
        }

        // Top-right Cast button — fixed 48dp slot
        IconButton(onClick = onCastClick, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = if (isCastConnected) Icons.Default.CastConnected else Icons.Default.Cast,
                contentDescription = "Cast to TV",
                tint = if (isCastConnected) BdixColors.Emerald else BdixColors.TextPrimary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Ultra-lightweight, low-RAM poster card using Coil AsyncImage (no SubcomposeAsyncImage!)
 * with fixed thumbnail decoding size (260x390 RGB_565) for buttery 60fps grid scrolling.
 */
@Composable
fun MediaPosterCard(
    item: MediaItemEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val imageRequest = remember(item.posterUrl) {
        item.posterUrl?.takeIf { it.isNotBlank() }?.let { url ->
            ImageRequest.Builder(context)
                .data(url)
                .size(260, 390)
                .precision(Precision.INEXACT)
                .bitmapConfig(Bitmap.Config.RGB_565)
                .crossfade(false)
                .build()
        }
    }

    Column(
        modifier = modifier
            .clip(PosterCardShape)
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(PosterCardShape)
                .background(PlaceholderPalettes[abs(item.title.hashCode()) % PlaceholderPalettes.size])
                .border(0.75.dp, BdixColors.SurfaceBorder, PosterCardShape)
        ) {
            // Lightweight fallback text/icon underneath (zero extra subcomposition cost)
            GeneratedPosterPlaceholder(item)

            if (imageRequest != null) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(PosterVignetteBrush)
            )

            if (item.imdbRating != null) {
                ImdbRatingBadge(
                    rating = item.imdbRating,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }

            if (!item.quality.isNullOrBlank()) {
                Surface(
                    color = Color(0xB8000000),
                    shape = BadgeShape6,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        text = item.quality,
                        color = if (item.quality == "4K") BdixColors.ImdbGold else Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                val badgeBg = when (item.mediaType) {
                    MediaType.MOVIE -> BdixColors.Crimson
                    MediaType.TV_SERIES, MediaType.TV_SHOW -> BdixColors.SkyBlue
                }
                val badgeText = when (item.mediaType) {
                    MediaType.MOVIE -> "MOVIE"
                    MediaType.TV_SERIES, MediaType.TV_SHOW -> "SERIES"
                }
                val badgeFg = if (item.mediaType == MediaType.MOVIE) Color.White else Color(0xFF07111F)

                Surface(
                    color = badgeBg,
                    shape = BadgeShape4
                ) {
                    Text(
                        text = badgeText,
                        color = badgeFg,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }

                if (item.language != "Unknown") {
                    Surface(color = Color(0xA6000000), shape = BadgeShape4) {
                        Text(
                            text = item.language,
                            color = Color(0xFFE2E8F0),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            if (item.watchProgressFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { item.watchProgressFraction },
                    color = BdixColors.Crimson,
                    trackColor = Color(0x40FFFFFF),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter)
                )
            }
        }

        Spacer(Modifier.height(5.dp))

        Text(
            text = item.title,
            color = BdixColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE)
        )

        val metaLine = remember(item.releaseYear, item.primaryGenre, item.seasonCount, item.serverName) {
            buildList {
                item.releaseYear?.let { add(it.toString()) }
                if (item.primaryGenre != "Uncategorized") add(item.primaryGenre)
                if ((item.mediaType == MediaType.TV_SERIES || item.mediaType == MediaType.TV_SHOW) && item.seasonCount > 0) {
                    add("${item.seasonCount}S")
                }
            }.joinToString(" • ").ifBlank { item.serverName }
        }

        Text(
            text = metaLine,
            color = BdixColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GeneratedPosterPlaceholder(item: MediaItemEntity) {
    val bgColor = PlaceholderPalettes[abs(item.title.hashCode()) % PlaceholderPalettes.size]
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .padding(10.dp)
    ) {
        Icon(
            imageVector = if (item.mediaType == MediaType.MOVIE) Icons.Default.Movie else Icons.Default.Tv,
            contentDescription = null,
            tint = Color(0x22FFFFFF),
            modifier = Modifier
                .size(48.dp)
                .align(Alignment.Center)
        )
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = item.title,
                color = Color(0xEBFFFFFF),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (item.releaseYear != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.releaseYear.toString(),
                    color = BdixColors.ImdbGold,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun ImdbRatingBadge(
    rating: Double,
    modifier: Modifier = Modifier,
    showLabel: Boolean = false
) {
    Surface(
        color = Color(0xE6111622),
        shape = BadgeShape6,
        modifier = modifier.border(0.75.dp, Color(0x8CF5C518), BadgeShape6)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = "IMDb",
                tint = BdixColors.ImdbGold,
                modifier = Modifier.size(12.dp)
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = String.format(Locale.US, "%.1f", rating) + if (showLabel) " IMDb" else "",
                color = BdixColors.ImdbGold,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
    ) {
        Text(
            text = title,
            color = BdixColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(
                    text = actionLabel,
                    color = BdixColors.CrimsonSoft,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(color)
    )
}

fun formatBytes(bytes: Long?): String {
    if (bytes == null || bytes <= 0L) return ""
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.0f MB", mb)
}
