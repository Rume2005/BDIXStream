package com.bdixstream.app

import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.parser.MediaMetadataParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaMetadataParserTest {

    @Test
    fun parsesHollywoodMovieWithYearAndQuality() {
        val parsed = MediaMetadataParser.parse(
            fileName = "Dune.Part.Two.2024.1080p.BluRay.x264-YTS.mkv",
            fullUrlOrPath = "http://172.16.50.14/English%20Movies/Sci-Fi/2024/Dune.Part.Two.2024.1080p.BluRay.x264-YTS.mkv"
        )
        assertEquals(MediaType.MOVIE, parsed.mediaType)
        assertEquals("Dune Part Two", parsed.cleanTitle)
        assertEquals(2024, parsed.releaseYear)
        assertEquals("English", parsed.language)
        assertEquals("1080p", parsed.quality)
        assertTrue(parsed.genres.contains("Sci-Fi"))
    }

    @Test
    fun parsesBanglaMovieAndInlineImdbRating() {
        val parsed = MediaMetadataParser.parse(
            fileName = "Hawa (2022) 1080p Bangla [IMDb 8.2] tt19868822.mkv",
            fullUrlOrPath = "http://media.ftpbd.net/Bangla%20Movies/Mystery/Hawa%20(2022)%201080p%20Bangla%20%5BIMDb%208.2%5D%20tt19868822.mkv"
        )
        assertEquals(MediaType.MOVIE, parsed.mediaType)
        assertEquals("Hawa", parsed.cleanTitle)
        assertEquals(2022, parsed.releaseYear)
        assertEquals("Bangla", parsed.language)
        assertEquals(8.2, parsed.imdbRating ?: 0.0, 0.01)
        assertEquals("tt19868822", parsed.imdbId)
        assertTrue(parsed.genres.contains("Mystery"))
    }

    @Test
    fun parsesTvSeriesWithSeasonAndEpisodeFromFolderStructure() {
        val parsed = MediaMetadataParser.parse(
            fileName = "Breaking.Bad.S02E05.Breakage.1080p.WEB-DL.mkv",
            fullUrlOrPath = "http://172.16.50.12/TV%20Series/Crime/Breaking%20Bad%20(2008)/Season%2002/Breaking.Bad.S02E05.Breakage.1080p.WEB-DL.mkv"
        )
        assertEquals(MediaType.TV_SERIES, parsed.mediaType)
        assertEquals("Breaking Bad", parsed.cleanTitle)
        assertEquals(2, parsed.seasonNumber)
        assertEquals(5, parsed.episodeNumber)
        assertEquals("Breakage", parsed.episodeTitle)
        assertEquals(2008, parsed.releaseYear)
        assertTrue(parsed.genres.contains("Crime"))
    }

    @Test
    fun detectsDualAudioHindiKoreanAndAnime() {
        val dual = MediaMetadataParser.parse(
            fileName = "Vikram.2022.Dual.Audio.Hindi.Tamil.2160p.mkv",
            fullUrlOrPath = "http://15.1.1.1/South%20Indian/Action/Vikram.2022.Dual.Audio.Hindi.Tamil.2160p.mkv"
        )
        assertEquals("Dual Audio", dual.language)
        assertEquals("4K", dual.quality)
        assertTrue(dual.genres.contains("Action"))

        val anime = MediaMetadataParser.parse(
            fileName = "Attack.on.Titan.S01E01.1080p.mkv",
            fullUrlOrPath = "http://172.16.50.12/Anime/Attack%20on%20Titan/Season%201/Attack.on.Titan.S01E01.1080p.mkv"
        )
        assertEquals(MediaType.TV_SERIES, anime.mediaType)
        assertEquals("Japanese", anime.language)
        assertTrue(anime.genres.contains("Anime"))
    }
}
