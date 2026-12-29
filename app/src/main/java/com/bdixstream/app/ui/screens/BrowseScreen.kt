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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.ui.components.MediaPosterCard
import com.bdixstream.app.ui.theme.BdixColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    items: List<MediaItemEntity>,
    servers: List<BdixServerEntity>,
    filter: LibraryFilter,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    availableYears: List<Int>,
    onMediaTypeChange: (MediaType?) -> Unit,
    onQueryChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onToggleLanguage: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onSelectYearRange: (Int?, Int?) -> Unit,
    onSelectMinImdb: (Double?) -> Unit,
    onSelectServer: (String?) -> Unit,
    onToggleFavoritesOnly: (Boolean) -> Unit,
    onResetFilters: () -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        // Search Input
        OutlinedTextField(
            value = filter.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search movies, series, language, genre, year...", color = BdixColors.TextMuted, fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BdixColors.TextSecondary) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", tint = BdixColors.TextSecondary)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = BdixColors.Surface,
                unfocusedContainerColor = BdixColors.Surface,
                focusedBorderColor = BdixColors.Crimson,
                unfocusedBorderColor = BdixColors.SurfaceBorder,
                focusedTextColor = BdixColors.TextPrimary,
                unfocusedTextColor = BdixColors.TextPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        )

        // Media Type Segmented Bar: All | Movies | TV Series
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            TypeSegmentChip(
                label = "All",
                selected = filter.mediaType == null,
                onClick = { onMediaTypeChange(null) },
                modifier = Modifier.weight(1f)
            )
            TypeSegmentChip(
                label = "Movies",
                selected = filter.mediaType == MediaType.MOVIE,
                onClick = { onMediaTypeChange(MediaType.MOVIE) },
                modifier = Modifier.weight(1f)
            )
            TypeSegmentChip(
                label = "TV Series",
                selected = filter.mediaType == MediaType.TV_SERIES,
                onClick = { onMediaTypeChange(MediaType.TV_SERIES) },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(10.dp))

        // Sort & Filter Action Strip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            // Sort Selector Dropdown
            Box {
                Surface(
                    color = BdixColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .border(1.dp, BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
                        .clickable { sortMenuExpanded = true }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Sort: ${filter.sortBy.shortLabel}",
                            color = BdixColors.TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                DropdownMenu(
                    expanded = sortMenuExpanded,
                    onDismissRequest = { sortMenuExpanded = false },
                    containerColor = BdixColors.SurfaceElevated
                ) {
                    SortOption.entries.forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option.label,
                                    color = if (filter.sortBy == option) BdixColors.ImdbGold else BdixColors.TextPrimary,
                                    fontWeight = if (filter.sortBy == option) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                            },
                            onClick = {
                                onSortChange(option)
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }

            // Filter Sheet Trigger with Active Count Badge
            Surface(
                color = if (filter.activeFilterCount > 0) BdixColors.Crimson.copy(alpha = 0.2f) else BdixColors.SurfaceElevated,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .border(
                        1.dp,
                        if (filter.activeFilterCount > 0) BdixColors.Crimson else BdixColors.SurfaceBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { showFilterSheet = true }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = if (filter.activeFilterCount > 0) BdixColors.CrimsonSoft else BdixColors.TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (filter.activeFilterCount > 0) "Filters (${filter.activeFilterCount})" else "Filters",
                        color = BdixColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = "${items.size} titles",
                color = BdixColors.TextSecondary,
                fontSize = 12.sp
            )
        }

        // Quick Language & Active Filter Chips Rail
        if (availableLanguages.isNotEmpty() || filter.activeFilterCount > 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (filter.activeFilterCount > 0) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = onResetFilters,
                            label = { Text("Clear All", fontSize = 11.sp) },
                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BdixColors.Crimson,
                                selectedLabelColor = Color.White,
                                selectedTrailingIconColor = Color.White
                            )
                        )
                    }
                }
                if (filter.minImdbRating != null) {
                    item {
                        FilterChip(
                            selected = true,
                            onClick = { onSelectMinImdb(null) },
                            label = { Text("IMDb ${filter.minImdbRating}+", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BdixColors.ImdbGold.copy(alpha = 0.25f),
                                selectedLabelColor = BdixColors.ImdbGold
                            )
                        )
                    }
                }
                if (filter.selectedYear != null || filter.minYear != null) {
                    val label = filter.selectedYear?.toString()
                        ?: "${filter.minYear ?: ""}–${filter.maxYear ?: "Now"}"
                    item {
                        FilterChip(
                            selected = true,
                            onClick = { onSelectYear(null) },
                            label = { Text("Year: $label", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BdixColors.SkyBlue.copy(alpha = 0.22f),
                                selectedLabelColor = BdixColors.SkyBlue
                            )
                        )
                    }
                }
                items(availableLanguages) { lang ->
                    val selected = lang in filter.selectedLanguages
                    FilterChip(
                        selected = selected,
                        onClick = { onToggleLanguage(lang) },
                        label = { Text(lang, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = BdixColors.Surface,
                            labelColor = BdixColors.TextSecondary,
                            selectedContainerColor = BdixColors.Crimson.copy(alpha = 0.28f),
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // Poster Grid
        if (items.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "No matching titles found",
                        color = BdixColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Try adjusting your language, genre, release year, or IMDb rating filters.",
                        color = BdixColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (filter.activeFilterCount > 0 || filter.query.isNotEmpty()) {
                        Spacer(Modifier.height(14.dp))
                        TextButton(onClick = {
                            onQueryChange("")
                            onResetFilters()
                        }) {
                            Text("Reset All Filters", color = BdixColors.CrimsonSoft)
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 116.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items, key = { it.id }) { media ->
                    MediaPosterCard(
                        item = media,
                        onClick = { onOpenDetail(media) }
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = BdixColors.Surface
        ) {
            FilterBottomSheetContent(
                filter = filter,
                servers = servers,
                availableLanguages = availableLanguages,
                availableGenres = availableGenres,
                availableYears = availableYears,
                onToggleLanguage = onToggleLanguage,
                onToggleGenre = onToggleGenre,
                onSelectYear = onSelectYear,
                onSelectYearRange = onSelectYearRange,
                onSelectMinImdb = onSelectMinImdb,
                onSelectServer = onSelectServer,
                onToggleFavoritesOnly = onToggleFavoritesOnly,
                onReset = onResetFilters,
                onDone = { showFilterSheet = false }
            )
        }
    }
}

@Composable
private fun TypeSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (selected) BdixColors.Crimson else BdixColors.Surface,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .border(
                1.dp,
                if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 9.dp)
        ) {
            Text(
                text = label,
                color = if (selected) Color.White else BdixColors.TextSecondary,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBottomSheetContent(
    filter: LibraryFilter,
    servers: List<BdixServerEntity>,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    availableYears: List<Int>,
    onToggleLanguage: (String) -> Unit,
    onToggleGenre: (String) -> Unit,
    onSelectYear: (Int?) -> Unit,
    onSelectYearRange: (Int?, Int?) -> Unit,
    onSelectMinImdb: (Double?) -> Unit,
    onSelectServer: (String?) -> Unit,
    onToggleFavoritesOnly: (Boolean) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Filter Catalog", color = BdixColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onReset) {
                Text("Reset All", color = BdixColors.CrimsonSoft)
            }
        }

        Spacer(Modifier.height(10.dp))

        // IMDb Rating Minimum
        Text("Minimum IMDb Rating", color = BdixColors.ImdbGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        val ratingChoices = listOf<Double?>(null, 6.0, 7.0, 8.0, 8.5, 9.0)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ratingChoices.forEach { rating ->
                val selected = filter.minImdbRating == rating
                FilterChip(
                    selected = selected,
                    onClick = { onSelectMinImdb(rating) },
                    leadingIcon = if (rating != null) {
                        { Icon(Icons.Default.Star, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(14.dp)) }
                    } else null,
                    label = { Text(if (rating == null) "Any Rating" else "$rating+", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.ImdbGold.copy(alpha = 0.22f),
                        selectedLabelColor = BdixColors.ImdbGold
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Language Filter
        Text("Language", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableLanguages.forEach { lang ->
                val selected = lang in filter.selectedLanguages
                FilterChip(
                    selected = selected,
                    onClick = { onToggleLanguage(lang) },
                    label = { Text(lang, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.Crimson,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Genre Filter
        Text("Genre", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableGenres.forEach { genre ->
                val selected = genre in filter.selectedGenres
                FilterChip(
                    selected = selected,
                    onClick = { onToggleGenre(genre) },
                    label = { Text(genre, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.Crimson,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Release Year & Decade Filter
        Text("Release Year", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filter.selectedYear == null && filter.minYear == null && filter.maxYear == null,
                onClick = { onSelectYear(null) },
                label = { Text("All Years", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 2020 && filter.maxYear == 2026,
                onClick = { onSelectYearRange(2020, 2026) },
                label = { Text("2020–2026", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 2010 && filter.maxYear == 2019,
                onClick = { onSelectYearRange(2010, 2019) },
                label = { Text("2010s", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 1950 && filter.maxYear == 2009,
                onClick = { onSelectYearRange(1950, 2009) },
                label = { Text("Classic (<2010)", fontSize = 12.sp) }
            )
            availableYears.take(10).forEach { yr ->
                FilterChip(
                    selected = filter.selectedYear == yr,
                    onClick = { onSelectYear(if (filter.selectedYear == yr) null else yr) },
                    label = { Text(yr.toString(), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.SkyBlue.copy(alpha = 0.25f),
                        selectedLabelColor = BdixColors.SkyBlue
                    )
                )
            }
        }

        // BDIX Server Filter
        val syncedServers = servers.filter { it.movieCount + it.seriesCount > 0 }
        if (syncedServers.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Text("BDIX Server Source", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filter.serverId == null,
                    onClick = { onSelectServer(null) },
                    label = { Text("All Servers", fontSize = 12.sp) }
                )
                syncedServers.forEach { srv ->
                    FilterChip(
                        selected = filter.serverId == srv.id,
                        onClick = { onSelectServer(if (filter.serverId == srv.id) null else srv.id) },
                        label = { Text(srv.name, fontSize = 12.sp) }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Favorites / Watchlist Only", color = BdixColors.TextPrimary, fontSize = 14.sp)
            Switch(
                checked = filter.favoritesOnly,
                onCheckedChange = onToggleFavoritesOnly,
                colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
            )
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Apply Filters", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
    }
}
