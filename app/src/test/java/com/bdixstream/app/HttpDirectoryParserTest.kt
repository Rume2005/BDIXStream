package com.bdixstream.app

import com.bdixstream.app.data.remote.HttpDirectoryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpDirectoryParserTest {

    @Test
    fun parsesApacheAutoIndexListingCorrectly() {
        val html = """
            <html><head><title>Index of /English Movies/2024/</title></head>
            <body>
            <h1>Index of /English Movies/2024/</h1>
            <pre>
            <a href="../">Parent Directory</a>
            <a href="_h5ai/">_h5ai/</a>
            <a href="Sci-Fi/">Sci-Fi/</a>
            <a href="Dune.Part.Two.2024.1080p.mkv">Dune.Part.Two.2024.1080p.mkv</a>  4.5 GB
            <a href="Dune.Part.Two.2024.1080p.srt">Dune.Part.Two.2024.1080p.srt</a>  120 KB
            <a href="poster.jpg">poster.jpg</a>
            </pre>
            </body></html>
        """.trimIndent()

        assertTrue(HttpDirectoryParser.isDirectoryListingHtml(html))
        val entries = HttpDirectoryParser.parseHtmlListing(html, "http://172.16.50.14/English%20Movies/2024/")

        // _h5ai and Parent Directory must be skipped
        assertEquals(4, entries.size)
        assertTrue(entries.any { it.isDirectory && it.name == "Sci-Fi" })
        assertTrue(entries.any { it.isVideo && it.name == "Dune.Part.Two.2024.1080p.mkv" })
        assertTrue(entries.any { it.isSubtitle && it.name == "Dune.Part.Two.2024.1080p.srt" })
        assertTrue(entries.any { it.isImage && it.name == "poster.jpg" })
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
}
