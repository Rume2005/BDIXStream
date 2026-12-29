package com.bdixstream.app

import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.data.remote.HttpDirectoryParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BdixNetworkFactoryTest {

    @Test
    fun normalizesSpacesAndBracketsWithoutDoubleEncoding() {
        val raw = "http://172.16.50.14/DHAKA-FLIX-14/Hindi Movies/Jawan (2023) [1080p] [Dual Audio].mkv"
        val normalized = BdixNetworkFactory.normalizeMediaUrl(raw)
        assertEquals(
            "http://172.16.50.14/DHAKA-FLIX-14/Hindi%20Movies/Jawan%20(2023)%20%5B1080p%5D%20%5BDual%20Audio%5D.mkv",
            normalized
        )

        // Calling normalize again must be idempotent (no %2520 double-encoding!)
        assertEquals(normalized, BdixNetworkFactory.normalizeMediaUrl(normalized))
    }

    @Test
    fun parsesDhakaFlixShareH5aiEntriesWithEncodedUrls() {
        val json = """
            {
              "items": [
                {"href": "/DHAKA-FLIX-14/", "size": null},
                {"href": "/DHAKA-FLIX-14/Hindi Movies/", "size": null},
                {"href": "/DHAKA-FLIX-14/Hindi Movies/12th Fail (2023) [1080p].mkv", "size": 3100000000}
              ]
            }
        """.trimIndent()

        val entries = HttpDirectoryParser.parseH5aiJson(json, "http://172.16.50.14/DHAKA-FLIX-14/")
        assertEquals(2, entries.size)
        val video = entries.first { it.isVideo }
        assertTrue(video.url.contains("%20"))
        assertTrue(video.url.contains("%5B1080p%5D"))
        assertEquals(3100000000L, video.sizeBytes)
    }
}
