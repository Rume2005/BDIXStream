package com.bdixstream.app.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.ui.theme.BdixColors
import java.util.Locale
import kotlin.math.abs

@Composable
fun MediaPosterCard(
    item: MediaItemEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(BdixColors.SurfaceElevated)
                .border(0.75.dp, BdixColors.SurfaceBorder, RoundedCornerShape(12.dp))
        ) {
            if (!item.posterUrl.isNullOrBlank()) {
                SubcomposeAsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    error = { GeneratedPosterPlaceholder(item) },
                    loading = { GeneratedPosterPlaceholder(item) }
                )
            } else {
                GeneratedPosterPlaceholder(item)
            }

            // Bottom subtle vignette for readability
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))
                        )
                    )
            )

            // Top-left IMDb Rating Gold Badge
            if (item.imdbRating != null) {
                ImdbRatingBadge(
                    rating = item.imdbRating,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                )
            }

            // Top-right Quality Pill (4K / 1080p / 720p)
            if (!item.quality.isNullOrBlank()) {
                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(6.dp),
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

            // Bottom-left Type badge (TV / Movie) + Language
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Surface(
                    color = if (item.mediaType == MediaType.TV_SERIES) {
                        BdixColors.SkyBlue.copy(alpha = 0.88f)
                    } else {
                        BdixColors.Crimson.copy(alpha = 0.88f)
                    },
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        text = if (item.mediaType == MediaType.TV_SERIES) "SERIES" else "MOVIE",
                        color = if (item.mediaType == MediaType.TV_SERIES) Color(0xFF07111F) else Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }

                if (item.language != "Unknown") {
                    Surface(
                        color = Color.Black.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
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

            // Watch progress strip if started
            if (item.watchProgressFraction > 0.01f) {
                LinearProgressIndicator(
                    progress = { item.watchProgressFraction },
                    color = BdixColors.Crimson,
                    trackColor = Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .align(Alignment.BottomCenter)
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = item.title,
            color = BdixColors.TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        val metaLine = buildList {
            item.releaseYear?.let { add(it.toString()) }
            if (item.primaryGenre != "Uncategorized") add(item.primaryGenre)
            if (item.mediaType == MediaType.TV_SERIES && item.seasonCount > 0) {
                add("${item.seasonCount}S")
            }
        }.joinToString(" • ")

        Text(
            text = metaLine.ifBlank { item.serverName },
            color = BdixColors.TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun GeneratedPosterPlaceholder(item: MediaItemEntity) {
    val palettes = listOf(
        listOf(Color(0xFF1E293B), Color(0xFF0F172A)),
        listOf(Color(0xFF311B3F), Color(0xFF140D20)),
        listOf(Color(0xFF132F3F), Color(0xFF0B1622)),
        listOf(Color(0xFF3B1A22), Color(0xFF140B10)),
        listOf(Color(0xFF1C352D), Color(0xFF0C1814))
    )
    val palette = palettes[abs(item.title.hashCode()) % palettes.size]

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(palette))
            .padding(10.dp)
    ) {
        Icon(
            imageVector = if (item.mediaType == MediaType.TV_SERIES) Icons.Default.Tv else Icons.Default.Movie,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.14f),
            modifier = Modifier
                .size(54.dp)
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
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (item.releaseYear != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.releaseYear.toString(),
                    color = BdixColors.ImdbGold.copy(alpha = 0.85f),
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
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.border(0.75.dp, BdixColors.ImdbGold.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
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
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Text(
            text = title,
            color = BdixColors.TextPrimary,
            fontSize = 17.sp,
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
