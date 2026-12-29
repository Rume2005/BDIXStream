package com.bdixstream.app

import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.data.remote.DemoCatalogProvider
import com.bdixstream.app.data.repository.LibraryQueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryQueryEngineTest {

    private val catalog = DemoCatalogProvider.build().items

    @Test
    fun filtersByMoviesAndTvSeries() {
        val movies = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(mediaType = MediaType.MOVIE)
        )
        val series = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(mediaType = MediaType.TV_SERIES)
        )
        assertTrue(movies.isNotEmpty() && movies.all { it.mediaType == MediaType.MOVIE })
        assertTrue(series.isNotEmpty() && series.all { it.mediaType == MediaType.TV_SERIES })
        assertEquals(catalog.size, movies.size + series.size)
    }

    @Test
    fun filtersByLanguageGenreYearAndMinImdbRating() {
        val bangla = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(selectedLanguages = setOf("Bangla"), minImdbRating = 8.0)
        )
        assertTrue(bangla.isNotEmpty())
        assertTrue(bangla.all { it.language == "Bangla" && (it.imdbRating ?: 0.0) >= 8.0 })

        val sciFi2020s = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(
                selectedGenres = setOf("Sci-Fi"),
                minYear = 2020,
                maxYear = 2026
            )
        )
        assertTrue(sciFi2020s.isNotEmpty())
        assertTrue(sciFi2020s.all { it.genres.contains("Sci-Fi") && (it.releaseYear ?: 0) in 2020..2026 })
    }

    @Test
    fun sortsByImdbRatingYearLanguageAndGenre() {
        val byImdbDesc = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(sortBy = SortOption.IMDB_RATING_DESC)
        )
        assertEquals("Breaking Bad", byImdbDesc.first().title) // 9.5 IMDb

        val byYearDesc = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(sortBy = SortOption.YEAR_DESC)
        )
        assertEquals(2024, byYearDesc.first().releaseYear)

        val byYearAsc = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(sortBy = SortOption.YEAR_ASC)
        )
        assertEquals(2001, byYearAsc.first().releaseYear) // Spirited Away

        val byLanguage = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(sortBy = SortOption.LANGUAGE_ASC)
        )
        assertEquals("Bangla", byLanguage.first().language)

        val byGenre = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(sortBy = SortOption.GENRE_ASC)
        )
        assertEquals("Action", byGenre.first().primaryGenre)
    }
}
