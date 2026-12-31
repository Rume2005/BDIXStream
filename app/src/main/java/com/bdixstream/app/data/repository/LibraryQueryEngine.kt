package com.bdixstream.app.data.repository

import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.SortOption

/**
 * Pure filtering and multi-facet sorting engine for Movies & TV Series across
 * Language, Genre, Release Year, IMDb Rating, Server, Favorites, and Search query.
 */
object LibraryQueryEngine {

    fun applyFilterAndSort(
        items: List<MediaItemEntity>,
        filter: LibraryFilter
    ): List<MediaItemEntity> {
        val query = filter.query.trim().lowercase()
        val normalizedQuery = normalizeSearch(query)
        val queryTokens = normalizedQuery.split(" ").filter { it.isNotEmpty() }

        val filtered = items.asSequence()
            .filter { item ->
                // 1. Media type (All / Movie / TV Series)
                filter.mediaType == null || item.mediaType == filter.mediaType
            }
            .filter { item ->
                // 2. Language filter (multi-select)
                filter.selectedLanguages.isEmpty() ||
                    filter.selectedLanguages.any { lang -> item.language.equals(lang, ignoreCase = true) }
            }
            .filter { item ->
                // 3. Genre filter (matches any genre in item's comma-separated list)
                if (filter.selectedGenres.isEmpty()) true
                else {
                    val itemGenres = item.genreList()
                    filter.selectedGenres.any { wanted ->
                        itemGenres.any { it.equals(wanted, ignoreCase = true) }
                    }
                }
            }
            .filter { item ->
                // 4. Release Year (exact year or year range)
                val y = item.releaseYear
                when {
                    filter.selectedYear != null -> y == filter.selectedYear
                    filter.minYear != null || filter.maxYear != null -> {
                        if (y == null) false
                        else {
                            val minOk = filter.minYear == null || y >= filter.minYear
                            val maxOk = filter.maxYear == null || y <= filter.maxYear
                            minOk && maxOk
                        }
                    }
                    else -> true
                }
            }
            .filter { item ->
                // 5. Minimum IMDb Rating
                val minRating = filter.minImdbRating
                if (minRating == null) true
                else (item.imdbRating ?: 0.0) >= minRating
            }
            .filter { item ->
                // 6. Specific BDIX server filter
                filter.serverId == null || item.serverId == filter.serverId
            }
            .filter { item ->
                // 7. Favorites filter
                !filter.favoritesOnly || item.isFavorite
            }
            .filter { item ->
                // 8. Instant search across title, original folder/file name, genres, language, year, and server name
                if (query.isEmpty()) true
                else {
                    val directMatch = item.title.lowercase().contains(query) ||
                        item.originalFileName.lowercase().contains(query) ||
                        item.genres.lowercase().contains(query) ||
                        item.language.lowercase().contains(query) ||
                        item.serverName.lowercase().contains(query) ||
                        (item.releaseYear?.toString()?.contains(query) == true) ||
                        (item.imdbId?.lowercase()?.contains(query) == true)
                    if (directMatch) true
                    else if (queryTokens.isNotEmpty()) {
                        val hay = normalizeSearch("${item.title} ${item.originalFileName} ${item.genres} ${item.language} ${item.releaseYear ?: ""}")
                        queryTokens.all { tok -> hay.contains(tok) }
                    } else false
                }
            }
            .toList()

        return when (filter.sortBy) {
            SortOption.IMDB_RATING_DESC -> filtered.sortedWith(
                compareByDescending<MediaItemEntity> { it.imdbRating ?: -1.0 }
                    .thenByDescending { it.releaseYear ?: 0 }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.IMDB_RATING_ASC -> filtered.sortedWith(
                compareBy<MediaItemEntity> { it.imdbRating ?: Double.MAX_VALUE }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.YEAR_DESC -> filtered.sortedWith(
                compareByDescending<MediaItemEntity> { it.releaseYear ?: -1 }
                    .thenByDescending { it.imdbRating ?: -1.0 }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.YEAR_ASC -> filtered.sortedWith(
                compareBy<MediaItemEntity> { it.releaseYear ?: Int.MAX_VALUE }
                    .thenByDescending { it.imdbRating ?: -1.0 }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.LANGUAGE_ASC -> filtered.sortedWith(
                compareBy<MediaItemEntity> { if (it.language == "Unknown") "zzz" else it.language.lowercase() }
                    .thenByDescending { it.imdbRating ?: -1.0 }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.GENRE_ASC -> filtered.sortedWith(
                compareBy<MediaItemEntity> { if (it.primaryGenre == "Uncategorized") "zzz" else it.primaryGenre.lowercase() }
                    .thenByDescending { it.imdbRating ?: -1.0 }
                    .thenBy { it.title.lowercase() }
            )

            SortOption.TITLE_ASC -> filtered.sortedBy { it.title.lowercase() }

            SortOption.TITLE_DESC -> filtered.sortedByDescending { it.title.lowercase() }

            SortOption.RECENTLY_ADDED -> filtered.sortedWith(
                compareByDescending<MediaItemEntity> { it.addedAt }
                    .thenByDescending { it.imdbRating ?: -1.0 }
            )
        }
    }

    fun availableLanguages(items: List<MediaItemEntity>): List<String> =
        items.map { it.language }
            .filter { it.isNotBlank() && it != "Unknown" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    fun availableGenres(items: List<MediaItemEntity>): List<String> =
        items.flatMap { it.genreList() }
            .filter { it.isNotBlank() && it != "Uncategorized" }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    fun availableYears(items: List<MediaItemEntity>): List<Int> =
        items.mapNotNull { it.releaseYear }
            .distinct()
            .sortedDescending()

    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")

    private fun normalizeSearch(text: String): String =
        NON_ALNUM_REGEX.replace(text.lowercase(), " ").trim()
}
