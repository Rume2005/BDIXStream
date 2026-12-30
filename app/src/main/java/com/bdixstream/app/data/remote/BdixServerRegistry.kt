package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.ServerProtocol

/**
 * Real-time Bangladesh BDIX FTP/Media server registry — CircleFTP (`http://new.circleftp.net/`)
 * primary with DhakaFlix, FTPBD, DiscoveryFTP, ICC, Emby/Jellyfin, and custom FTP support.
 * Zero demo/sandbox entries.
 */
object BdixServerRegistry {

    const val CIRCLEFTP_PRIMARY_ID = "circle_ftp_api"

    fun defaultServers(): List<BdixServerEntity> = listOf(
        // Primary: CircleFTP (http://new.circleftp.net/ -> backend REST API on :5000/api)
        BdixServerEntity(
            id = CIRCLEFTP_PRIMARY_ID,
            name = "Circle FTP (new.circleftp.net)",
            baseUrl = "http://new.circleftp.net:5000/api",
            ispHint = "Circle Network / Carnival / BDIX Peered ISPs",
            protocol = ServerProtocol.CIRCLEFTP_API
        ),
        BdixServerEntity(
            id = "circle_ftp_index2",
            name = "Circle FTP Index 2",
            baseUrl = "http://index2.circleftp.net/",
            ispHint = "Circle Network / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "circle_ftp_index1",
            name = "Circle FTP Index 1",
            baseUrl = "http://index1.circleftp.net/",
            ispHint = "Circle Network / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "circle_ftp_ip",
            name = "Circle FTP Direct (15.1.1.1)",
            baseUrl = "http://15.1.1.1/",
            ispHint = "Circle Network / Local BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        // DhakaFlix (SamOnline) real h5ai share roots
        BdixServerEntity(
            id = "dhakaflix_14",
            name = "DhakaFlix Hindi & Bangla S14",
            baseUrl = "http://172.16.50.14/DHAKA-FLIX-14/",
            ispHint = "SamOnline / Link3 / AmberIT / Dot / BDIX",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_7",
            name = "DhakaFlix English Movies S7",
            baseUrl = "http://172.16.50.7/DHAKA-FLIX-7/",
            ispHint = "SamOnline / Link3 / AmberIT / Dot / BDIX",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_12",
            name = "DhakaFlix TV Series S12",
            baseUrl = "http://172.16.50.12/DHAKA-FLIX-12/",
            ispHint = "SamOnline / Link3 / AmberIT / Dot / BDIX",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_9",
            name = "DhakaFlix Anime & South S9",
            baseUrl = "http://172.16.50.9/DHAKA-FLIX-9/",
            ispHint = "SamOnline / BDIX Peered ISPs",
            protocol = ServerProtocol.H5AI_INDEX
        ),
        BdixServerEntity(
            id = "dhakaflix_4",
            name = "SamOnline FTP Main S4",
            baseUrl = "http://172.16.50.4/",
            ispHint = "SamOnline / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_media",
            name = "FTPBD Media Server",
            baseUrl = "http://media.ftpbd.net/",
            ispHint = "Business Network / BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_s1",
            name = "FTPBD Server 1",
            baseUrl = "http://server1.ftpbd.net/",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_s4",
            name = "FTPBD Server 4",
            baseUrl = "http://server4.ftpbd.net/",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "ftpbd_ip",
            name = "FTPBD Direct (103.58.73.9)",
            baseUrl = "http://103.58.73.9/",
            ispHint = "Business Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "icc_ftp",
            name = "ICC Communication FTP",
            baseUrl = "http://10.16.100.244/",
            ispHint = "ICC Communication / BDIX",
            protocol = ServerProtocol.HTML_PORTAL
        ),
        BdixServerEntity(
            id = "discovery_cds1",
            name = "Discovery CDS1 Index",
            baseUrl = "http://cds1.discoveryftp.net/",
            ispHint = "Discovery / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "discovery_cds2",
            name = "Discovery CDS2 Index",
            baseUrl = "http://cds2.discoveryftp.net/",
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
            baseUrl = "http://172.27.27.84/",
            ispHint = "KS Network / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "movie_world",
            name = "Movie World (10.10.10.3)",
            baseUrl = "http://10.10.10.3/",
            ispHint = "Local ISP / BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "fmftp",
            name = "FM FTP Media",
            baseUrl = "http://fmftp.net/",
            ispHint = "BDIX Peered ISPs",
            protocol = ServerProtocol.HTTP_DIRECTORY
        ),
        BdixServerEntity(
            id = "tajpata_ftp",
            name = "Tajpata FTP",
            baseUrl = "http://103.14.129.246/",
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
            baseUrl = "http://12.1.1.2/",
            ispHint = "AMRBD / Local BDIX",
            protocol = ServerProtocol.HTTP_DIRECTORY
        )
    )
}
