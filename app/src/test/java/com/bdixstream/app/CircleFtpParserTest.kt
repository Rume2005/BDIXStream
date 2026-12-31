package com.bdixstream.app

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.parser.MediaMetadataParser
import com.bdixstream.app.data.remote.CircleFtpApi
import com.bdixstream.app.data.remote.CircleFtpCategorySpec
import com.bdixstream.app.data.remote.CircleFtpPreloadedCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleFtpParserTest {

    private val circleServer = BdixServerEntity(
        id = "circle_ftp_api",
        name = "Circle FTP (new.circleftp.net)",
        baseUrl = "http://new.circleftp.net:5000/api",
        protocol = ServerProtocol.CIRCLEFTP_API
    )
    private val apiBase = circleServer.baseUrl
    private val uploadsBase = CircleFtpApi.uploadsBaseFromApi(apiBase)

    @Test
    fun parsesPostsWithNullFieldsAndTvShowsWithoutCrashing() {
        val raw = """
            {
              "posts": [
                {
                  "id": 91021,
                  "title": "Dune Part Two (2024) [1080p] {HEVC} WEB-DL Dual Audio",
                  "name": null,
                  "type": "singleVideo",
                  "year": 2024,
                  "quality": "1080p WEB-DL",
                  "image": null,
                  "imageSm": "dune 2 thumb.jpg",
                  "metaData": null,
                  "categories": null,
                  "content": null
                },
                {
                  "id": 91022,
                  "title": "GTA V Repack PC Game",
                  "type": "multiFile",
                  "categories": [{"id": 99, "name": "PC Games"}]
                },
                {
                  "id": 91023,
                  "title": "Dr. House (2004)",
                  "name": "Dr. House",
                  "type": "series",
                  "year": "2004",
                  "imageSm": "house.jpg",
                  "categories": [{"id": 9, "name": "English & Foreign TV Series"}]
                },
                {
                  "id": 91024,
                  "title": "The Kapil Sharma Show (2024)",
                  "name": "The Kapil Sharma Show",
                  "type": "series",
                  "year": 2024,
                  "imageSm": "kapil.jpg",
                  "categories": [{"id": 238, "name": "Indian TV Show"}]
                }
              ],
              "pagination": { "total": 18540, "active": 1, "limit": 20, "pages": 927 }
            }
        """.trimIndent()

        val page = CircleFtpApi.parsePostsPage(raw)
        assertEquals(4, page.posts.size)
        assertEquals(18540, page.totalItems)
        assertEquals(927, page.totalPages)

        val movie = CircleFtpApi.parseSummaryPost(circleServer, apiBase, uploadsBase, page.posts[0])
        assertNotNull(movie)
        assertEquals(MediaType.MOVIE, movie!!.mediaType)
        assertEquals("Dune Part Two", movie.title)
        assertEquals(2024, movie.releaseYear)
        assertEquals("Dual Audio", movie.language)
        assertEquals("http://new.circleftp.net:5000/uploads/dune%202%20thumb.jpg", movie.posterUrl)
        assertEquals("http://new.circleftp.net:5000/api/posts/91021", movie.streamUrl)
        assertNull(movie.overview)

        // Software / PC Games (`multiFile`) must be excluded
        val game = CircleFtpApi.parseSummaryPost(circleServer, apiBase, uploadsBase, page.posts[1])
        assertNull(game)

        // Title with period ("Dr. House") must not be truncated
        val series = CircleFtpApi.parseSummaryPost(circleServer, apiBase, uploadsBase, page.posts[2])
        assertNotNull(series)
        assertEquals(MediaType.TV_SERIES, series!!.mediaType)
        assertEquals("Dr. House", series.title)
        assertEquals(2004, series.releaseYear)

        // Indian TV Show category (`238`) maps cleanly to MediaType.TV_SHOW
        val tvShow = CircleFtpApi.parseSummaryPost(circleServer, apiBase, uploadsBase, page.posts[3])
        assertNotNull(tvShow)
        assertEquals(MediaType.TV_SHOW, tvShow!!.mediaType)
        assertEquals("The Kapil Sharma Show", tvShow.title)
    }

    @Test
    fun parsesHomePageFeedAndDynamicCategories() {
        val homeJson = """
            {
              "mostVisitedPosts": [
                { "id": 101, "title": "Oppenheimer (2023)", "type": "singleVideo", "imageSm": "opp.jpg", "categories": null }
              ],
              "latestPost": [
                { "id": 102, "title": "Breaking Bad", "type": "series", "imageSm": "bb.jpg" }
              ],
              "categoryPosts": [
                {
                  "id": 21,
                  "name": "Anime Series",
                  "posts": [
                    { "id": 103, "title": "Attack on Titan", "type": "series", "imageSm": "aot.jpg" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val collected = CircleFtpApi.parseHomePagePosts(homeJson)
        assertEquals(3, collected.size)
        val anime = CircleFtpApi.parseSummaryPost(circleServer, apiBase, uploadsBase, collected[2].first, collected[2].second)
        assertNotNull(anime)
        assertEquals(MediaType.TV_SERIES, anime!!.mediaType)
        assertEquals("Japanese", anime.language)
        assertEquals("Anime", anime.primaryGenre)

        val catsJson = """
            [
              { "id": 6, "name": "English Movies", "subCategory": [] },
              { "id": 55, "name": "Bangla Movies", "subCategory": [] },
              { "id": 238, "name": "Indian TV Show", "subCategory": [] },
              { "id": 77, "name": "PC Games", "subCategory": [] }
            ]
        """.trimIndent()
        val parsedCats = CircleFtpApi.parseCategories(catsJson)
        assertTrue(parsedCats.any { it.id == 55 && it.languageHint == "Bangla" && it.mediaType == MediaType.MOVIE })
        assertTrue(parsedCats.any { it.id == 238 && it.mediaType == MediaType.TV_SHOW })
        assertTrue(parsedCats.none { it.id == 77 })
    }

    @Test
    fun parsesMovieAndSeriesPostDetailsAndExtractsDirectStreams() {
        val movieSummary = CircleFtpApi.parseSummaryPost(
            circleServer,
            apiBase,
            uploadsBase,
            CircleFtpApi.parsePostsPage("""{"posts":[{"id":500,"title":"Interstellar (2014)","type":"singleVideo"}]}""").posts[0],
            CircleFtpCategorySpec(6, "English Movies", MediaType.MOVIE, "English")
        )!!

        val movieDetailRaw = """
            {
              "id": 500,
              "type": "singleVideo",
              "title": "Interstellar (2014) 1080p BluRay",
              "name": "Interstellar",
              "image": "interstellar.jpg",
              "watchTime": "2h 49m",
              "quality": "1080p BluRay",
              "metaData": "A team of explorers travel through a wormhole in space.",
              "categories": [{"id": 6, "name": "English Movies"}],
              "content": "http://ftp4.circleftp.net/FILE/English Movies/2014/Interstellar [1080p].mkv"
            }
        """.trimIndent()

        val detailObj = with(CircleFtpApi) { CircleFtpApi.json.parseToJsonElement(movieDetailRaw).asObj()!! }
        val movieDetail = CircleFtpApi.parsePostDetail(circleServer, apiBase, uploadsBase, movieSummary, detailObj)
        assertNotNull(movieDetail)
        assertEquals(
            "http://ftp4.circleftp.net/FILE/English%20Movies/2014/Interstellar%20%5B1080p%5D.mkv",
            movieDetail!!.updatedItem.streamUrl
        )
        assertEquals(169, movieDetail.updatedItem.runtimeMinutes)

        // Direct IP failover URL mapping
        val directIp = CircleFtpApi.toDirectIpUrl(movieDetail.updatedItem.streamUrl)
        assertEquals(
            "http://15.1.1.5/FILE/English%20Movies/2014/Interstellar%20%5B1080p%5D.mkv",
            directIp
        )

        // Series post detail with multiple seasons & episodes
        val seriesSummary = CircleFtpApi.parseSummaryPost(
            circleServer,
            apiBase,
            uploadsBase,
            CircleFtpApi.parsePostsPage("""{"posts":[{"id":600,"title":"Severance","type":"series"}]}""").posts[0]
        )!!
        val seriesDetailRaw = """
            {
              "id": 600,
              "type": "series",
              "title": "Severance",
              "content": [
                {
                  "seasonName": "Season 01",
                  "episodes": [
                    { "title": "S01E01 Good News About Hell", "link": "http://index2.circleftp.net/Series/Severance/S01/E01.mkv" },
                    { "title": "S01E02 Half Loop", "link": "http://index2.circleftp.net/Series/Severance/S01/E02.mkv" }
                  ]
                },
                {
                  "seasonName": "Season 02",
                  "episodes": [
                    { "title": "Episode 1 Hello Ms. Cobel", "link": "http://index2.circleftp.net/Series/Severance/S02/E01.mkv" }
                  ]
                }
              ]
            }
        """.trimIndent()
        val seriesObj = with(CircleFtpApi) { CircleFtpApi.json.parseToJsonElement(seriesDetailRaw).asObj()!! }
        val seriesDetail = CircleFtpApi.parsePostDetail(circleServer, apiBase, uploadsBase, seriesSummary, seriesObj)
        assertNotNull(seriesDetail)
        assertEquals(2, seriesDetail!!.updatedItem.seasonCount)
        assertEquals(3, seriesDetail.episodes.size)
        assertEquals(1, seriesDetail.episodes[0].seasonNumber)
        assertEquals(1, seriesDetail.episodes[0].episodeNumber)
        assertEquals(2, seriesDetail.episodes[2].seasonNumber)
        assertEquals(1, seriesDetail.episodes[2].episodeNumber)
        assertEquals(
            "http://index2.circleftp.net/Series/Severance/S01/E01.mkv",
            CircleFtpApi.extractDirectStreamUrl("http://new.circleftp.net:5000/api/posts/600", seriesDetailRaw)
        )
        assertEquals(
            "http://15.1.4.5/Series/Severance/S01/E01.mkv",
            CircleFtpApi.toDirectIpUrl(seriesDetail.episodes[0].streamUrl)
        )
    }

    @Test
    fun preloadedCatalogCoversMoviesSeriesTvShowsAndMatchesLiveCircleFtpPosts() {
        val items = CircleFtpPreloadedCatalog.buildInitialItems()
        assertTrue(items.count { it.mediaType == MediaType.MOVIE } >= 20)
        assertTrue(items.count { it.mediaType == MediaType.TV_SERIES } >= 15)
        assertTrue(items.count { it.mediaType == MediaType.TV_SHOW } >= 10)
        assertTrue(items.all { it.imdbRating != null && !it.imdbId.isNullOrBlank() && !it.overview.isNullOrBlank() })
        assertTrue(items.all { CircleFtpApi.isCircleResolveUrl(it.streamUrl) })

        val sample = items.first { it.title == "Interstellar" }
        val parsedQuery = CircleFtpApi.parseCircleResolveUrl(sample.streamUrl)
        assertNotNull(parsedQuery)
        assertEquals("Interstellar", parsedQuery!!.title)
        assertEquals(2014, parsedQuery.year)
        assertEquals(MediaType.MOVIE, parsedQuery.mediaType)

        val searchResp = CircleFtpApi.parsePostsPage(
            """
            {
              "posts": [
                { "id": 1001, "title": "Interstellar Documentary (2015)", "type": "singleVideo", "year": "2015" },
                { "id": 1002, "title": "Interstellar (2014) 1080p Dual Audio", "name": "Interstellar", "type": "singleVideo", "year": "2014" },
                { "id": 1003, "title": "Interstellar PC Game", "type": "multiFile", "year": "2014" }
              ]
            }
            """.trimIndent()
        )
        val matched = CircleFtpApi.findBestMatchingPost(searchResp.posts, "Interstellar", 2014, MediaType.MOVIE)
        assertNotNull(matched)
        assertEquals("1002", with(CircleFtpApi) { matched!!.str("id") })

        // Verify cleanRawTitle handles brackets, braces, and parentheses cleanly (Android ICU safe)
        assertEquals("Interstellar", MediaMetadataParser.cleanRawTitle("Interstellar (2014) [1080p] {x265 HEVC}"))
    }

    @Test
    fun parsesMultiSeasonSeriesWithYearsAndProtocolLessLinks() {
        val summary = CircleFtpApi.parseSummaryPost(
            circleServer,
            apiBase,
            uploadsBase,
            CircleFtpApi.parsePostsPage("""{"posts":[{"id":777,"title":"The Twilight Zone (1959)","type":"series"}]}""").posts[0]
        )!!
        val raw = """
            {
              "id": 777,
              "type": "series",
              "title": "The Twilight Zone (1959)",
              "content": [
                {
                  "seasonName": "The Twilight Zone (1959) Season 1 1080p 10bit",
                  "episodes": [
                    { "title": "S01E01 Where Is Everybody", "link": "ftp4.circleftp.net\\FILE\\Series\\TwilightZone\\S01\\E01.mkv" }
                  ]
                },
                {
                  "seasonName": "The Twilight Zone (1959) Season 2",
                  "episodes": [
                    { "title": "S02E01 King Nine Will Not Return", "link": "http://ftp4.circleftp.net/FILE/Series/TwilightZone/S02/E01.mkv" }
                  ]
                },
                {
                  "seasonName": "The Twilight Zone (1959) Season 3",
                  "episodes": [
                    { "title": "S03E01 Two", "link": "http://ftp6.circleftp.net/FILE/Series/TwilightZone/S03/E01.mkv" }
                  ]
                },
                {
                  "seasonName": "The Twilight Zone (1959) Season 4",
                  "episodes": [
                    { "title": "S04E01 In His Image", "link": "http://ftp7.circleftp.net/FILE/Series/TwilightZone/S04/E01.mkv" }
                  ]
                },
                {
                  "seasonName": "The Twilight Zone (1959) Season 5",
                  "episodes": [
                    { "title": "S05E01 In Praise of Pip", "link": "http://ftp12.circleftp.net/FILE/Series/TwilightZone/S05/E01.mkv" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val obj = with(CircleFtpApi) { CircleFtpApi.json.parseToJsonElement(raw).asObj()!! }
        val detail = CircleFtpApi.parsePostDetail(circleServer, apiBase, uploadsBase, summary, obj)
        assertNotNull(detail)
        detail!!
        assertEquals(5, detail.updatedItem.seasonCount)
        assertEquals(listOf(1, 2, 3, 4, 5), detail.episodes.map { it.seasonNumber })
        assertEquals(
            "http://ftp4.circleftp.net/FILE/Series/TwilightZone/S01/E01.mkv",
            detail.episodes.first().streamUrl
        )
    }
}
