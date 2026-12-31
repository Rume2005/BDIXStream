package com.bdixstream.app

import com.bdixstream.app.data.model.LibraryFilter
import com.bdixstream.app.data.model.MediaType
import com.bdixstream.app.data.remote.BdixNetworkFactory
import com.bdixstream.app.data.remote.BdixServerRegistry
import com.bdixstream.app.data.remote.CircleFtpApi
import com.bdixstream.app.data.remote.CircleFtpDirectLinks
import com.bdixstream.app.data.remote.DirectoryEntry
import com.bdixstream.app.data.repository.LibraryQueryEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CircleFtpDirectLinksTest {

    @Test
    fun directLinkRegistryIncludesAllNonGamesNonSoftwareSections() {
        val sources = CircleFtpDirectLinks.SOURCES
        assertEquals(29, sources.size)

        // Zero Games / Software / Mobile Apps URLs allowed
        for (src in sources) {
            val lower = "${src.title} ${src.url}".lowercase()
            assertFalse("Games must be excluded: ${src.title}", lower.contains("games"))
            assertFalse("Software must be excluded: ${src.title}", lower.contains("software"))
            assertFalse("Mobile Apps must be excluded: ${src.title}", lower.contains("android%20apps"))
        }

        // Verify key Direct Link sections are present
        assertTrue(sources.any { it.url.contains("index2.circleftp.net/FILE/English%20Movies/") })
        assertTrue(sources.any { it.url.contains("index1.circleftp.net/FILE/Hindi%20Movies/") })
        assertTrue(sources.any { it.url.contains("ftp16.circleftp.net/FILE/Dubbed%20TV%20Series") })
        assertTrue(sources.any { it.url.contains("ftp15.circleftp.net/FILE/English%20%26%20Foreign%20Anime%20Series/") })
        assertTrue(sources.any { it.url.contains("ftp5.circleftp.net/FILE/WWE%20Wrestling/") })
        assertTrue(sources.any { it.url.contains("ftp3.circleftp.net/FILE/Tutorials%20%26%20Training/") })
        assertTrue(sources.any { it.url.contains("ftp5.circleftp.net/FILE/Documentary/") })
        assertTrue(sources.any { it.url.contains("ftp8.circleftp.net/FILE/Indian%20TV%20Shows/") })
    }

    @Test
    fun gamesAndSoftwareExclusionWorksAccurately() {
        assertTrue(CircleFtpDirectLinks.isExcludedGamesOrSoftware("GAMES - PC"))
        assertTrue(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Software"))
        assertTrue(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Android Apps & Games"))
        assertTrue(CircleFtpDirectLinks.isExcludedGamesOrSoftware("PC Game Backup"))
        assertTrue(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Consoles Game"))

        assertFalse(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Tutorials & Training"))
        assertFalse(CircleFtpDirectLinks.isExcludedGamesOrSoftware("WWE Wrestling"))
        assertFalse(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Game of Thrones (2011)"))
        assertFalse(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Squid Game (2021)"))
        assertFalse(CircleFtpDirectLinks.isExcludedGamesOrSoftware("Documentary"))
    }

    @Test
    fun groupingFoldersVsActualTitlesClassifiedProperly() {
        val movieSource = CircleFtpDirectLinks.SOURCES.first { it.id == "dl_eng_movies_2" }
        assertTrue(CircleFtpDirectLinks.isGroupingFolder("2024", movieSource))
        assertTrue(CircleFtpDirectLinks.isGroupingFolder("(1995) & Before", movieSource))
        assertTrue(CircleFtpDirectLinks.isGroupingFolder("A-F", movieSource))
        assertTrue(CircleFtpDirectLinks.isGroupingFolder("Tamil", movieSource))

        assertFalse(CircleFtpDirectLinks.isGroupingFolder("Oppenheimer (2023) 1080p BluRay", movieSource))
        assertFalse(CircleFtpDirectLinks.isGroupingFolder("Dune Part Two (2024)", movieSource))
        assertFalse(CircleFtpDirectLinks.isGroupingFolder("Breaking Bad (2008-2013)", movieSource))

        assertEquals(2024, CircleFtpDirectLinks.extractSingleYearFromContainer("2024"))
        assertEquals(null, CircleFtpDirectLinks.extractSingleYearFromContainer("(1995) & Before"))
        assertEquals(null, CircleFtpDirectLinks.extractSingleYearFromContainer("2000-2023"))
    }

    @Test
    fun directLinkEntryBuildsSearchableMediaItemWithInheritedYear() {
        val server = BdixServerRegistry.circleFtpServer()
        val source = CircleFtpDirectLinks.SOURCES.first { it.id == "dl_eng_movies_2" }
        val entry = DirectoryEntry(
            name = "Spider-Man.No.Way.Home.1080p.BluRay",
            url = "http://index2.circleftp.net/FILE/English%20Movies/2021/Spider-Man.No.Way.Home.1080p.BluRay/",
            isDirectory = true
        )
        val item = CircleFtpDirectLinks.buildMediaItem(server, source, entry, inheritedYear = 2021, pathContext = "English Movies 2/2021")
        assertNotNull(item)
        item!!
        assertEquals(MediaType.MOVIE, item.mediaType)
        assertEquals(2021, item.releaseYear)
        assertTrue(CircleFtpDirectLinks.isDirectLinkFolderItem(item))

        // Punctuation-insensitive search finds Direct Link item immediately
        val results = LibraryQueryEngine.applyFilterAndSort(listOf(item), LibraryFilter(query = "spider man 2021"))
        assertEquals(1, results.size)
        assertEquals(item.id, results.first().id)

        // Direct IP mapping for index2 resolves to verified 15.1.4.5
        val ipUrl = CircleFtpApi.toDirectIpUrl(item.streamUrl)
        assertTrue(ipUrl?.startsWith("http://15.1.4.5/FILE/") == true)
    }

    @Test
    fun networkClientsAreUncappedForUnlimitedBandwidth() {
        val apiClient = BdixNetworkFactory.createApiClient()
        val streamClient = BdixNetworkFactory.createStreamingClient()

        assertTrue(apiClient.dispatcher.maxRequests >= 256)
        assertTrue(apiClient.dispatcher.maxRequestsPerHost >= 64)
        assertTrue(streamClient.dispatcher.maxRequests >= 128)
        assertTrue(streamClient.dispatcher.maxRequestsPerHost >= 32)
        assertEquals(0, streamClient.readTimeoutMillis)
        assertEquals(0, streamClient.callTimeoutMillis)
    }

    @Test
    fun moreDrawerGroupsCoverAllNonGamesNonSoftwareSources() {
        val grouped = CircleFtpDirectLinks.DIRECT_LINK_GROUPS.flatMap { it.sources }
        assertEquals(CircleFtpDirectLinks.SOURCES.size, grouped.size)
        assertEquals(CircleFtpDirectLinks.SOURCES.map { it.id }.toSet(), grouped.map { it.id }.toSet())
        assertTrue(CircleFtpDirectLinks.DIRECT_LINK_GROUPS.any { it.title == "Movies" && it.sources.size == 12 })
        assertTrue(CircleFtpDirectLinks.DIRECT_LINK_GROUPS.any { it.title == "TV Series" && it.sources.size == 11 })
        assertNotNull(CircleFtpDirectLinks.findSourceById("dl_series_ftp12"))
    }
}
