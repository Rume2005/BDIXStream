package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus

/**
 * Curated registry of popular Bangladesh BDIX FTP, HTTP Index (h5ai/Apache),
 * Emby/Jellyfin, and Media Portal servers across major BD ISPs.
 */
object BdixServerRegistry {

    const val DEMO_SERVER_ID = "bdix_demo_sandbox"

    fun defaultServers(): List<BdixServerEntity> = listOf(
        BdixServerEntity(
            id = DEMO_SERVER_ID,
            name = "BDIX Demo Sandbox",
            baseUrl = "demo://bdix.local",
            ispHint = "Built-in Preview Server (Works on Any Network)",
            protocol = ServerProtocol.DEMO_SANDBOX,
            status = ServerStatus.ONLINE,
            latencyMs = 4L,
            resolvedIp = "127.0.0.1",
            serverSoftware = "BDIXStream Sandbox v1.0",
            serverBanner = "Sample Bangla, Hindi, English, Korean & Anime Catalog",
            rootDirectoriesJson = """["English Movies","Hindi Movies","Bangla Movies","TV Series","Korean Drama","South Indian","Anime"]""",
            isEnabled = true,
            isCustom = false,
            isDemo = true
        ),
        BdixServerEntity(
            id = "dhakaflix_14",
            name = "DhakaFlix (SamOnline) S14",
            baseUrl = "http://172.16.50.14",
            ispHint = "SamOnline / Link3 / AmberIT / Dot / BDIX",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_12",
            name = "DhakaFlix TV Series S12",
            baseUrl = "http://172.16.50.12",
            ispHint = "SamOnline / Link3 / AmberIT / Dot / BDIX",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_7",
            name = "DhakaFlix Movies S7",
            baseUrl = "http://172.16.50.7",
            ispHint = "SamOnline / BDIX Peered ISPs",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_4",
            name = "SamOnline FTP Main",
            baseUrl = "http://172.16.50.4",
            ispHint = "SamOnline / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "dhakaflix_9",
            name = "DhakaFlix Hindi & South S9",
            baseUrl = "http://172.16.50.9",
            ispHint = "SamOnline / BDIX Peered ISPs",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "circle_ftp_new",
            name = "Circle FTP (New)",
            baseUrl = "http://new.circleftp.net",
            ispHint = "Circle Network / Carnival / BDIX",
            protocol = ServerProtocol.HTML_PORTAL
        ),
        BdixServerEntity(
            id = "circle_ftp_index2",
            name = "Circle FTP Index 2",
            baseUrl = "http://index2.circleftp.net",
            ispHint = "Circle Network / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "circle_ftp_ip",
            name = "Circle FTP Direct (15.1.1.1)",
            baseUrl = "http://15.1.1.1",
            ispHint = "Circle Network / Local BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_media",
            name = "FTPBD Media Server",
            baseUrl = "http://media.ftpbd.net",
            ispHint = "Business Network / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_s1",
            name = "FTPBD Server 1",
            baseUrl = "http://server1.ftpbd.net",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_s4",
            name = "FTPBD Server 4",
            baseUrl = "http://server4.ftpbd.net",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_ip",
            name = "FTPBD Direct (103.58.73.9)",
            baseUrl = "http://103.58.73.9",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "icc_ftp",
            name = "ICC Communication FTP",
            baseUrl = "http://10.16.100.244",
            ispHint = "ICC Communication / BDIX",
            protocol = ServerProtocol.HTML_PORTAL
        ),
        BdixServerEntity(
            id = "discovery_ftp",
            name = "Discovery FTP",
            baseUrl = "http://discoveryftp.net",
            ispHint = "Discovery / BDIX Peered ISPs",
            protocol = ServerProtocol.HTML_PORTAL
        ),
        BdixServerEntity(
            id = "discovery_cds1",
            name = "Discovery CDS1 Index",
            baseUrl = "http://cds1.discoveryftp.net",
            ispHint = "Discovery / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ctgflix_emby",
            name = "CTG Flix Emby",
            baseUrl = "http://103.121.14.14:8096",
            ispHint = "Chittagong / BDIX Emby Server",
            protocol = ServerProtocol.EMBY_JELLYFIN
        ),
        BdixServerEntity(
            id = "takdhum_emby",
            name = "Takdhum Emby Media",
            baseUrl = "http://www.takdhum.net:8096",
            ispHint = "BDIX Emby Server",
            protocol = ServerProtocol.EMBY_JELLYFIN
        ),
        BdixServerEntity(
            id = "roarzone_emby",
            name = "RoarZone Media Server",
            baseUrl = "http://play.roarzone.info",
            ispHint = "RoarZone / BDIX Emby",
            protocol = ServerProtocol.EMBY_JELLYFIN
        ),
        BdixServerEntity(
            id = "wow_moviezone",
            name = "Wow MovieZone (KS Network)",
            baseUrl = "http://172.27.27.84",
            ispHint = "KS Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "movie_world",
            name = "Movie World (10.10.10.3)",
            baseUrl = "http://10.10.10.3",
            ispHint = "Local ISP / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "flixhub",
            name = "FlixHub BDIX",
            baseUrl = "http://flixhub.net",
            ispHint = "BDIX Peered ISPs",
            protocol = ServerProtocol.HTML_PORTAL
        ),
        BdixServerEntity(
            id = "fmftp",
            name = "FM FTP Media",
            baseUrl = "http://fmftp.net",
            ispHint = "BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "tajpata_ftp",
            name = "Tajpata FTP",
            baseUrl = "http://103.14.129.246",
            ispHint = "Tajpata / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "info_media",
            name = "Info Media Server",
            baseUrl = "http://103.225.94.27/mediaserver/",
            ispHint = "BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "pollyflix",
            name = "PollyFlix / AMRBD",
            baseUrl = "http://12.1.1.2",
            ispHint = "AMRBD / Local BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        )
    )
}
