package com.bdixstream.app

import com.bdixstream.app.data.remote.HttpDirectoryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpDirectoryParserTest {

    @Test
    fun parsesApacheAutoIndexWithMultipleSubtitlesAndAudioTracks() {
        val html = """
            <html><head><title>Index of /English Movies/2024/</title></head>
            <body>
            <h1>Index of /English Movies/2024/</h1>
            <pre>
            <a href="../">Parent Directory</a>
            <a href="_h5ai/">_h5ai/</a>
            <a href="Sci-Fi/">Sci-Fi/</a>
            <a href="Dune.Part.Two.2024.1080p.mkv">Dune.Part.Two.2024.1080p.mkv</a>  4.5 GB
            <a href="Dune.Part.Two.2024.English.srt">Dune.Part.Two.2024.English.srt</a>  120 KB
            <a href="Dune.Part.Two.2024.Bangla.srt">Dune.Part.Two.2024.Bangla.srt</a>  115 KB
            <a href="Dune.Part.Two.2024.Hindi.mka">Dune.Part.Two.2024.Hindi.mka</a>  380 MB
            <a href="poster.jpg">poster.jpg</a>
            </pre>
            </body></html>
        """.trimIndent()

        assertTrue(HttpDirectoryParser.isDirectoryListingHtml(html))
        val entries = HttpDirectoryParser.parseHtmlListing(html, "http://172.16.50.14/English%20Movies/2024/")

        val subs = entries.filter { it.isSubtitle }
        val audios = entries.filter { it.isAudio }
        assertEquals(2, subs.size)
        assertEquals(1, audios.size)

        val banglaSub = HttpDirectoryParser.buildExternalSubtitleTrack(subs[1].name, subs[1].url)
        assertEquals("Bangla", banglaSub.language)

        val hindiAudio = HttpDirectoryParser.buildExternalAudioTrack(audios[0].name, audios[0].url)
        assertEquals("Hindi", hindiAudio.language)
        assertEquals("audio/x-matroska", hindiAudio.mimeType)
    }

    @Test
    fun parsesH5aiJsonResponse() {
        val json = """
            {
              "items": [
                {"href": "/", "time": 1700000000, "size": null},
                {"href": "/_h5ai/", "time": 1700000000, "size": null},
                {"href": "/Bangla%20Movies/", "time": 1700000000, "size": null},
                {"href": "/Bangla%20Movies/Hawa%20(2022).mkv", "time": 1700000000, "size": 2450000000}
              ]
            }
        """.trimIndent()

        val entries = HttpDirectoryParser.parseH5aiJson(json, "http://172.16.50.14/")
        assertEquals(2, entries.size)
        assertTrue(entries[0].isDirectory)
        assertEquals("Bangla Movies", entries[0].name)
        assertTrue(entries[1].isVideo)
        assertEquals("Hawa (2022).mkv", entries[1].name)
        assertEquals(2450000000L, entries[1].sizeBytes)
    }

    @Test
    fun parsesFtp11TwilightZoneSpecialCharsDottedFoldersAndFiltersEpisodeSubtitles() {
        // 1. Filenames with `?`, `#`, and Windows `\` must encode cleanly instead of splitting as HTTP query!
        val normQuestion = com.bdixstream.app.data.remote.BdixNetworkFactory.normalizeMediaUrl(
            "http://ftp11.circleftp.net/FILE/The Twilight Zone (1959)/Season 1/S01E01 - Where Is Everybody?.mkv"
        )
        assertEquals(
            "http://ftp11.circleftp.net/FILE/The%20Twilight%20Zone%20(1959)/Season%201/S01E01%20-%20Where%20Is%20Everybody%3F.mkv",
            normQuestion
        )
        // Real query parameters (`?page=2`) are still preserved
        val normRealQuery = com.bdixstream.app.data.remote.BdixNetworkFactory.normalizeMediaUrl(
            "http://new.circleftp.net:5000/api/posts?searchTerm=Twilight&page=1"
        )
        assertEquals("http://new.circleftp.net:5000/api/posts?searchTerm=Twilight&page=1", normRealQuery)

        // 2. HTML directory listing on FTP 11: dotted folder without trailing `/`, `?` in filename, `.avi`, binary `.sub` excluded
        val html = """
            <html><head><title>Index of /FILE/English &amp; Foreign TV Series/The Twilight Zone (1959)/</title></head>
            <body>
            <a href="/FILE/English &amp; Foreign TV Series/">Parent Directory</a>
            <a href="The.Twilight.Zone.1959.Season.1">The.Twilight.Zone.1959.Season.1</a>
            <a href="S01E01 - Where Is Everybody?.mkv">S01E01 - Where Is Everybody?.mkv</a>  680 MB
            <a href="S01E02 - One for the Angels.avi">S01E02 - One for the Angels.avi</a>  350 MB
            <a href="S01E01 - Where Is Everybody?.srt">S01E01 - Where Is Everybody?.srt</a>  48 KB
            <a href="S01E01 - Where Is Everybody?.sub">S01E01 - Where Is Everybody?.sub</a>  2.1 MB
            <a href="S01E02 - One for the Angels.srt">S01E02 - One for the Angels.srt</a>  45 KB
            <a href="S01E03 - Mr. Denton on Doomsday.srt">S01E03 - Mr. Denton on Doomsday.srt</a>  44 KB
            </body></html>
        """.trimIndent()

        val entries = HttpDirectoryParser.parseHtmlListing(
            html,
            "http://ftp11.circleftp.net/FILE/English%20%26%20Foreign%20TV%20Series/The%20Twilight%20Zone%20(1959)/"
        )
        val folders = entries.filter { it.isDirectory }
        val videos = entries.filter { it.isVideo }
        val subs = entries.filter { it.isSubtitle }

        assertEquals(1, folders.size)
        assertEquals("The.Twilight.Zone.1959.Season.1", folders[0].name)
        assertTrue(folders[0].url.endsWith("/"))

        assertEquals(2, videos.size)
        assertTrue(videos[0].url.endsWith("S01E01%20-%20Where%20Is%20Everybody%3F.mkv"))
        assertTrue(videos[1].name.endsWith(".avi"))

        // Binary VobSub `.sub` must be excluded; only the 3 `.srt` files remain
        assertEquals(3, subs.size)
        assertTrue(subs.none { it.name.endsWith(".sub") })

        // Playing S01E01 must ONLY attach S01E01's `.srt` instead of all 3 episodes' subtitles!
        val allTracks = subs.map { HttpDirectoryParser.buildExternalSubtitleTrack(it.name, it.url) }
        val filteredForEp1 = HttpDirectoryParser.filterCompanionTracksForVideo(videos[0].name, allTracks)
        assertEquals(1, filteredForEp1.size)
        assertTrue(filteredForEp1[0].url.contains("S01E01"))
    }
}
