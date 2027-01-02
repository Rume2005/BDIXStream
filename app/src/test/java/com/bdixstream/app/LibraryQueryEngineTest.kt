package com.bdixstream.app

import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.SortOption
import com.bdixstream.app.data.repository.LibraryQueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryQueryEngineTest {

    private val catalog = listOf(
        MediaItemEntity(
            id = "1",
            serverId = "circle_ftp_api",
            serverName = "Circle FTP",
            title = "Breaking Bad",
            originalFileName = "Breaking.Bad.S01E01.1080p.mkv",
            mediaType = MediaType.TV_SERIES,
            streamUrl = "http://index2.circleftp.net/bb.mkv",
            folderUrl = "http://new.circleftp.net:5000/api/posts/1",
            language = "English",
            genres = "Crime, Drama, Thriller",
            primaryGenre = "Crime",
            releaseYear = 2008,
            imdbRating = 9.5
        ),
        MediaItemEntity(
            id = "2",
            serverId = "circle_ftp_api",
            serverName = "Circle FTP",
            title = "Dune: Part Two",
            originalFileName = "Dune.Part.Two.2024.1080p.mkv",
            mediaType = MediaType.MOVIE,
            streamUrl = "http://index2.circleftp.net/dune2.mkv",
            folderUrl = "http://new.circleftp.net:5000/api/posts/2",
            language = "Dual Audio",
            genres = "Sci-Fi, Action, Adventure",
            primaryGenre = "Action",
            releaseYear = 2024,
            imdbRating = 8.5
        ),
        MediaItemEntity(
            id = "3",
            serverId = "circle_ftp_api",
            serverName = "Circle FTP",
            title = "Hawa",
            originalFileName = "Hawa.2022.1080p.Bangla.mkv",
            mediaType = MediaType.MOVIE,
            streamUrl = "http://index2.circleftp.net/hawa.mkv",
            folderUrl = "http://new.circleftp.net:5000/api/posts/3",
            language = "Bangla",
            genres = "Mystery, Drama",
            primaryGenre = "Mystery",
            releaseYear = 2022,
            imdbRating = 8.2
        ),
        MediaItemEntity(
            id = "4",
            serverId = "circle_ftp_api",
            serverName = "Circle FTP",
            title = "Spirited Away",
            originalFileName = "Spirited.Away.2001.Japanese.mkv",
            mediaType = MediaType.MOVIE,
            streamUrl = "http://index2.circleftp.net/spirited.mkv",
            folderUrl = "http://new.circleftp.net:5000/api/posts/4",
            language = "Japanese",
            genres = "Anime, Fantasy",
            primaryGenre = "Anime",
            releaseYear = 2001,
            imdbRating = 8.6
        )
    )

    @Test
    fun filtersByMoviesAndTvSeries() {
        val movies = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(mediaType = MediaType.MOVIE))
        val series = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(mediaType = MediaType.TV_SERIES))
        assertEquals(3, movies.size)
        assertEquals(1, series.size)
    }

    @Test
    fun filtersByLanguageGenreAndYear() {
        val bangla = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(selectedLanguages = setOf("Bangla"))
        )
        assertEquals(1, bangla.size)
        assertEquals("Hawa", bangla.first().title)

        val sciFi2020s = LibraryQueryEngine.applyFilterAndSort(
            catalog,
            LibraryFilter(selectedGenres = setOf("Sci-Fi"), minYear = 2020, maxYear = 2026)
        )
        assertEquals(1, sciFi2020s.size)
        assertEquals("Dune: Part Two", sciFi2020s.first().title)
    }

    @Test
    fun sortsByYearAndTitleWithAscendingAndDescendingWithoutImdbGenreOrLanguageSort() {
        assertTrue(SortOption.entries.none { it.name.contains("IMDB", ignoreCase = true) })
        assertTrue(SortOption.entries.none { it.name.contains("GENRE", ignoreCase = true) })
        assertTrue(SortOption.entries.none { it.name.contains("LANGUAGE", ignoreCase = true) })
        assertEquals(listOf(SortOption.YEAR, SortOption.TITLE, SortOption.RECENTLY_ADDED), SortOption.entries)

        val byYearDesc = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(sortBy = SortOption.YEAR, sortAscending = false))
        assertEquals(2024, byYearDesc.first().releaseYear)

        val byYearAsc = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(sortBy = SortOption.YEAR, sortAscending = true))
        assertEquals(2001, byYearAsc.first().releaseYear)

        val byTitleAsc = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(sortBy = SortOption.TITLE, sortAscending = true))
        assertEquals("Breaking Bad", byTitleAsc.first().title)

        val byTitleDesc = LibraryQueryEngine.applyFilterAndSort(catalog, LibraryFilter(sortBy = SortOption.TITLE, sortAscending = false))
        assertEquals("Spirited Away", byTitleDesc.first().title)
    }
}
