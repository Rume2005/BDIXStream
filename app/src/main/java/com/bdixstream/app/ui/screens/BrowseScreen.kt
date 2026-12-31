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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.ui.components.BdixTopBar
import com.bdixstream.app.ui.components.MediaPosterCard
import com.bdixstream.app.ui.theme.BdixColors
import com.bdixstream.app.ui.viewmodel.ActiveServerBanner

/**
 * Reusable high-performance catalog screen backing:
 * - Movies tab (`fixedMediaType = MediaType.MOVIE`, `showSearchBar = false`)
 * - TV Series tab (`fixedMediaType = MediaType.TV_SERIES`, `showSearchBar = false`)
 * - TV Shows tab (`fixedMediaType = MediaType.TV_SHOW`, `showSearchBar = false`)
 * - Search tab (`fixedMediaType = null`, `showSearchBar = true`, queries live `http://new.circleftp.net/`)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogGridScreen(
    screenTitle: String,
    fixedMediaType: MediaType?,
    showSearchBar: Boolean,
    items: List<MediaItemEntity>,
    filter: LibraryFilter,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    availableYears: List<Int>,
    serverBanner: ActiveServerBanner,
    connectionError: String? = null,
    isLiveSearching: Boolean,
    liveSearchNote: String? = null,
    onSubmitSearch: (() -> Unit)? = null,
    isLoadingMore: Boolean = false,
    canLoadMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    isCastConnected: Boolean,
    onMenuClick: (() -> Unit)? = null,
    onCastClick: () -> Unit,
    onSearchClick: (() -> Unit)? = null,
    onBackClick: (() -> Unit)? = null,
    onOpenMoreMenu: (() -> Unit)? = null,
    onRefreshCircleFtp: () -> Unit,
    onUpdateFilter: ((LibraryFilter) -> LibraryFilter) -> Unit,
    onOpenDetail: (MediaItemEntity) -> Unit
) {
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val uniqueItems = remember(items) { items.distinctBy { it.id } }

    val reachedBottom by remember(uniqueItems.size, canLoadMore, isLoadingMore) {
        derivedStateOf {
            val total = gridState.layoutInfo.totalItemsCount
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            canLoadMore && !isLoadingMore && total > 6 && lastVisible >= total - 7
        }
    }

    LaunchedEffect(reachedBottom) {
        if (reachedBottom) {
            onLoadMore?.invoke()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BdixColors.Background)
    ) {
        BdixTopBar(
            title = screenTitle,
            isCastConnected = isCastConnected,
            onMenuClick = onMenuClick,
            onBackClick = onBackClick,
            onSearchClick = onSearchClick,
            onCastClick = onCastClick
        )

        if (isLiveSearching) {
            androidx.compose.material3.LinearProgressIndicator(
                color = BdixColors.Crimson,
                trackColor = BdixColors.SurfaceElevated,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
            )
        }

        if (showSearchBar) {
            OutlinedTextField(
                value = filter.query,
                onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                placeholder = { Text("Search CircleFTP movies & TV series...", color = BdixColors.TextMuted, fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = BdixColors.TextSecondary) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (filter.query.isNotEmpty()) {
                            IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = BdixColors.TextSecondary)
                            }
                        }
                        if (filter.query.trim().length >= 2 && onSubmitSearch != null) {
                            IconButton(onClick = onSubmitSearch) {
                                Icon(Icons.Default.Search, contentDescription = "Search CircleFTP", tint = BdixColors.CrimsonSoft)
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch?.invoke() }),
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
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            )

            if (!liveSearchNote.isNullOrBlank()) {
                Text(
                    text = liveSearchNote,
                    color = BdixColors.Emerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                )
            }

            // 3-way Type toggle in Search screen: All | Movies | TV Series
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                TypeSegmentChip(
                    label = "All",
                    selected = filter.mediaType == null,
                    onClick = { onUpdateFilter { it.copy(mediaType = null) } },
                    modifier = Modifier.weight(0.9f)
                )
                TypeSegmentChip(
                    label = "Movies",
                    selected = filter.mediaType == MediaType.MOVIE,
                    onClick = { onUpdateFilter { it.copy(mediaType = MediaType.MOVIE) } },
                    modifier = Modifier.weight(1f)
                )
                TypeSegmentChip(
                    label = "TV Series",
                    selected = filter.mediaType == MediaType.TV_SERIES,
                    onClick = { onUpdateFilter { it.copy(mediaType = MediaType.TV_SERIES) } },
                    modifier = Modifier.weight(1.1f)
                )
            }
        }

        // Sort & Filter Action Strip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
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
                                onUpdateFilter { it.copy(sortBy = option) }
                                sortMenuExpanded = false
                            }
                        )
                    }
                }
            }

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
                text = "${uniqueItems.size} titles",
                color = BdixColors.TextSecondary,
                fontSize = 12.sp
            )
        }

        // Quick Language & Active Filters Strip
        if (availableLanguages.isNotEmpty() || filter.activeFilterCount > 0) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (filter.activeFilterCount > 0) {
                    item(key = "clear_all") {
                        FilterChip(
                            selected = true,
                            onClick = {
                                onUpdateFilter { cur ->
                                    LibraryFilter(mediaType = fixedMediaType ?: cur.mediaType, sortBy = cur.sortBy, query = cur.query)
                                }
                            },
                            label = { Text("Reset", fontSize = 11.sp) },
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
                    item(key = "active_imdb") {
                        FilterChip(
                            selected = true,
                            onClick = { onUpdateFilter { it.copy(minImdbRating = null) } },
                            label = { Text("IMDb ${filter.minImdbRating}+", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BdixColors.ImdbGold.copy(alpha = 0.25f),
                                selectedLabelColor = BdixColors.ImdbGold
                            )
                        )
                    }
                }
                items(availableLanguages, key = { "ql_$it" }) { lang ->
                    val selected = lang in filter.selectedLanguages
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdateFilter { cur ->
                                val next = if (lang in cur.selectedLanguages) cur.selectedLanguages - lang else cur.selectedLanguages + lang
                                cur.copy(selectedLanguages = next)
                            }
                        },
                        label = { Text(lang, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = BdixColors.Surface,
                            labelColor = BdixColors.TextSecondary,
                            selectedContainerColor = BdixColors.Crimson,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // Optimized Adaptive Poster Grid
        if (uniqueItems.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp)
                    .then(if (onBackClick != null) Modifier.navigationBarsPadding() else Modifier)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val hasConnErr = !connectionError.isNullOrBlank() && filter.query.isBlank() && filter.activeFilterCount == 0
                    Text(
                        text = if (hasConnErr) "CircleFTP Connection Error" else "No matching titles found",
                        color = if (hasConnErr) BdixColors.RoseError else BdixColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = when {
                            hasConnErr -> connectionError.orEmpty()
                            showSearchBar -> "Can't find it on the main CircleFTP API? Browse Direct Links in the More (☰) menu."
                            else -> "Try adjusting your language, genre, release year, or IMDb rating filters."
                        },
                        color = if (hasConnErr) BdixColors.TextPrimary else BdixColors.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (hasConnErr) {
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onRefreshCircleFtp,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Retry Connection", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    } else if (showSearchBar && onOpenMoreMenu != null) {
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = onOpenMoreMenu,
                            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Browse Direct Links (More)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        }
                    }
                    if (filter.activeFilterCount > 0 || filter.query.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        TextButton(onClick = {
                            onUpdateFilter { LibraryFilter(mediaType = fixedMediaType, sortBy = it.sortBy) }
                        }) {
                            Text("Reset Filters", color = BdixColors.CrimsonSoft)
                        }
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 114.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (onBackClick != null) Modifier.navigationBarsPadding() else Modifier)
            ) {
                items(uniqueItems, key = { it.id }, contentType = { "poster" }) { media ->
                    MediaPosterCard(
                        item = media,
                        onClick = { onOpenDetail(media) }
                    )
                }

                if (isLoadingMore || (canLoadMore && onLoadMore != null)) {
                    item(key = "load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp)
                        ) {
                            if (isLoadingMore) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = BdixColors.Crimson,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        "Loading more from CircleFTP...",
                                        color = BdixColors.TextSecondary,
                                        fontSize = 12.sp
                                    )
                                }
                            } else if (onLoadMore != null) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        "Load More from CircleFTP",
                                        color = BdixColors.TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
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
                availableLanguages = availableLanguages,
                availableGenres = availableGenres,
                availableYears = availableYears,
                onUpdateFilter = onUpdateFilter,
                onReset = {
                    onUpdateFilter { LibraryFilter(mediaType = fixedMediaType, sortBy = it.sortBy, query = it.query) }
                },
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
            .border(1.dp, if (selected) BdixColors.Crimson else BdixColors.SurfaceBorder, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 8.dp)) {
            Text(
                text = label,
                color = if (selected) Color.White else BdixColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterBottomSheetContent(
    filter: LibraryFilter,
    availableLanguages: List<String>,
    availableGenres: List<String>,
    availableYears: List<Int>,
    onUpdateFilter: ((LibraryFilter) -> LibraryFilter) -> Unit,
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
            TextButton(onClick = onReset) { Text("Reset All", color = BdixColors.CrimsonSoft) }
        }

        Spacer(Modifier.height(10.dp))

        Text("Minimum IMDb Rating", color = BdixColors.ImdbGold, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        val ratingChoices = listOf<Double?>(null, 6.0, 7.0, 8.0, 8.5, 9.0)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ratingChoices.forEach { rating ->
                FilterChip(
                    selected = filter.minImdbRating == rating,
                    onClick = { onUpdateFilter { it.copy(minImdbRating = rating) } },
                    leadingIcon = if (rating != null) {
                        { Icon(Icons.Default.Star, contentDescription = null, tint = BdixColors.ImdbGold, modifier = Modifier.size(14.dp)) }
                    } else null,
                    label = { Text(if (rating == null) "Any" else "$rating+", fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.ImdbGold.copy(alpha = 0.22f),
                        selectedLabelColor = BdixColors.ImdbGold
                    )
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Language", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableLanguages.forEach { lang ->
                val selected = lang in filter.selectedLanguages
                FilterChip(
                    selected = selected,
                    onClick = {
                        onUpdateFilter { cur ->
                            val next = if (lang in cur.selectedLanguages) cur.selectedLanguages - lang else cur.selectedLanguages + lang
                            cur.copy(selectedLanguages = next)
                        }
                    },
                    label = { Text(lang, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BdixColors.Crimson, selectedLabelColor = Color.White)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Genre", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            availableGenres.forEach { genre ->
                val selected = genre in filter.selectedGenres
                FilterChip(
                    selected = selected,
                    onClick = {
                        onUpdateFilter { cur ->
                            val next = if (genre in cur.selectedGenres) cur.selectedGenres - genre else cur.selectedGenres + genre
                            cur.copy(selectedGenres = next)
                        }
                    },
                    label = { Text(genre, fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = BdixColors.Crimson, selectedLabelColor = Color.White)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text("Release Year", color = BdixColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        Spacer(Modifier.height(6.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = filter.selectedYear == null && filter.minYear == null && filter.maxYear == null,
                onClick = { onUpdateFilter { it.copy(selectedYear = null, minYear = null, maxYear = null) } },
                label = { Text("All Years", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 2020 && filter.maxYear == 2026,
                onClick = { onUpdateFilter { it.copy(selectedYear = null, minYear = 2020, maxYear = 2026) } },
                label = { Text("2020–2026", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 2010 && filter.maxYear == 2019,
                onClick = { onUpdateFilter { it.copy(selectedYear = null, minYear = 2010, maxYear = 2019) } },
                label = { Text("2010s", fontSize = 12.sp) }
            )
            FilterChip(
                selected = filter.minYear == 1950 && filter.maxYear == 2009,
                onClick = { onUpdateFilter { it.copy(selectedYear = null, minYear = 1950, maxYear = 2009) } },
                label = { Text("Classic (<2010)", fontSize = 12.sp) }
            )
            availableYears.take(10).forEach { yr ->
                FilterChip(
                    selected = filter.selectedYear == yr,
                    onClick = { onUpdateFilter { it.copy(selectedYear = if (it.selectedYear == yr) null else yr, minYear = null, maxYear = null) } },
                    label = { Text(yr.toString(), fontSize = 12.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = BdixColors.SkyBlue.copy(alpha = 0.25f),
                        selectedLabelColor = BdixColors.SkyBlue
                    )
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Favorites Only", color = BdixColors.TextPrimary, fontSize = 14.sp)
            Switch(
                checked = filter.favoritesOnly,
                onCheckedChange = { fav -> onUpdateFilter { it.copy(favoritesOnly = fav) } },
                colors = SwitchDefaults.colors(checkedTrackColor = BdixColors.Crimson)
            )
        }

        Spacer(Modifier.height(14.dp))
        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = BdixColors.Crimson),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Apply Filters", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
    }
}
