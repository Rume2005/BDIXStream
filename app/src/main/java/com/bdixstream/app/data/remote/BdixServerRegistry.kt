package com.bdixstream.app.data.remote

import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus

/**
 * Dedicated CircleFTP (`http://new.circleftp.net/`) server configuration.
 * All multi-BDIX server scanning & low-latency auto-selection has been removed —
 * BDIXStream connects directly to CircleFTP for live catalog, live search, and direct playback.
 */
object BdixServerRegistry {

    const val CIRCLEFTP_PRIMARY_ID = "circle_ftp_api"
    const val CIRCLEFTP_NAME = "Circle FTP (new.circleftp.net)"
    const val CIRCLEFTP_API_URL = "http://new.circleftp.net:5000/api"

    fun circleFtpServer(): BdixServerEntity = BdixServerEntity(
        id = CIRCLEFTP_PRIMARY_ID,
        name = CIRCLEFTP_NAME,
        baseUrl = CIRCLEFTP_API_URL,
        ispHint = "CircleFTP Official Server • http://new.circleftp.net/",
        protocol = ServerProtocol.CIRCLEFTP_API,
        status = ServerStatus.ONLINE,
        serverSoftware = "CircleFTP REST API (:5000)",
        serverBanner = "CircleFTP (http://new.circleftp.net/)"
    )

    fun defaultServers(): List<BdixServerEntity> = listOf(circleFtpServer())
}
