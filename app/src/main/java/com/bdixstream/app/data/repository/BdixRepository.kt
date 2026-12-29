package com.bdixstream.app.data.repository

import android.content.Context
import com.bdixstream.app.data.local.BdixDatabase
import com.bdixstream.app.data.local.BdixServerEntity
import com.bdixstream.app.data.local.EpisodeEntity
import com.bdixstream.app.data.local.MediaItemEntity
import com.bdixstream.app.data.local.SettingsStore
import com.bdixstream.app.data.model.AppSettings
import com.bdixstream.app.data.model.CrawlProgress
import com.bdixstream.app.data.model.EnrichProgress
import com.bdixstream.app.data.model.NetworkDiagnostics
import com.bdixstream.app.data.model.ServerProtocol
import com.bdixstream.app.data.model.ServerStatus
import com.bdixstream.app.data.parser.MediaMetadataParser
import com.bdixstream.app.data.remote.BdixMediaCrawler
import com.bdixstream.app.data.remote.BdixServerRegistry
import com.bdixstream.app.data.remote.BdixServerScanner
import com.bdixstream.app.data.remote.MetadataEnricher
import com.bdixstream.app.data.remote.ResolvedStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class AutoSyncSummary(
    val onlineRealServersCount: Int,
    val selectedServer: BdixServerEntity?,
    val syncedTitleCount: Int
)

class BdixRepository(
    private val context: Context,
    private val database: BdixDatabase,
    private val settingsStore: SettingsStore,
    private val scanner: BdixServerScanner,
    private val crawler: BdixMediaCrawler,
    private val enricher: MetadataEnricher
) {
    private val serverDao = database.serverDao()
    private val mediaDao = database.mediaDao()
    private val episodeDao = database.episodeDao()

    val serversFlow: Flow<List<BdixServerEntity>> = serverDao.observeAllServers()
    val allMediaFlow: Flow<List<MediaItemEntity>> = mediaDao.observeAllMedia()
    val continueWatchingFlow: Flow<List<MediaItemEntity>> = mediaDao.observeContinueWatching()
    val settingsFlow: Flow<AppSettings> = settingsStore.settingsFlow

    fun observeMediaById(id: String): Flow<MediaItemEntity?> = mediaDao.observeMediaById(id)
    fun observeEpisodesForSeries(mediaId: String): Flow<List<EpisodeEntity>> =
        episodeDao.observeEpisodesForSeries(mediaId)

    suspend fun getMediaById(id: String): MediaItemEntity? = mediaDao.getMediaById(id)
    suspend fun getEpisodesForSeries(mediaId: String): List<EpisodeEntity> =
        episodeDao.getEpisodesForSeries(mediaId)

    suspend fun resolvePlayableStream(rawUrl: String, subtitleUrl: String? = null): ResolvedStream =
        crawler.resolvePlayableStream(rawUrl, subtitleUrl)

    suspend fun initializeIfNeeded() = withContext(Dispatchers.IO) {
        val defaults = BdixServerRegistry.defaultServers()
        // Update known built-in DhakaFlix/CircleFTP URLs cleanly while preserving custom servers
        val existingById = serverDao.getAllServers().associateBy { it.id }
        for (def in defaults) {
            val cur = existingById[def.id]
            if (cur == null) {
                serverDao.upsertServer(def)
            } else if (!cur.isCustom && (cur.baseUrl != def.baseUrl || cur.protocol != def.protocol)) {
                serverDao.upsertServer(cur.copy(baseUrl = def.baseUrl, protocol = def.protocol, name = def.name))
            }
        }
        // Remove old obsolete circle_ftp_new entry if migrated to circle_ftp_api
        if (existingById.containsKey("circle_ftp_new")) {
            serverDao.deleteServer("circle_ftp_new")
        }

        // Seed demo catalog immediately only if library is completely empty so Home is never blank while auto-scan runs
        val settings = settingsStore.getSettings()
        if (settings.enableDemoServer) {
            val allServers = serverDao.getAllServers()
            val hasAnyMedia = allServers.any { it.movieCount + it.seriesCount > 0 }
            if (!hasAnyMedia) {
                val demoServer = serverDao.getServerById(BdixServerRegistry.DEMO_SERVER_ID)
                if (demoServer != null) {
                    syncServer(demoServer)
                }
            }
        }
    }

    /**
     * Fully automatic startup pipeline:
     * 1. Scans all enabled BDIX FTP/HTTP/h5ai/CircleFTP/Emby servers concurrently.
     * 2. Auto-selects the lowest-latency connected real BDIX server.
     * 3. Automatically syncs movies & TV series from the fastest connected server(s)
     *    (syncs up to top 3 lowest-latency servers so both Movies and TV Series populate automatically).
     * 4. Once real BDIX titles are synced, cleans out Demo Sandbox fallback titles so the user
     *    only streams from their real connected BDIX server!
     */
    suspend fun autoScanSelectAndSync(
        onServerChecked: (checked: Int, total: Int, server: BdixServerEntity) -> Unit = { _, _, _ -> },
        onCrawlProgress: (CrawlProgress) -> Unit = {}
    ): AutoSyncSummary = withContext(Dispatchers.IO) {
        val scanned = scanAllServers(onServerChecked)
        val onlineReal = scanned
            .filter { !it.isDemo && it.status == ServerStatus.ONLINE }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }

        if (onlineReal.isEmpty()) {
            return@withContext AutoSyncSummary(
                onlineRealServersCount = 0,
                selectedServer = scanned.firstOrNull { it.isDemo && it.status == ServerStatus.ONLINE },
                syncedTitleCount = 0
            )
        }

        // Auto-select lowest-latency connected real BDIX server
        val fastest = onlineReal.first()
        settingsStore.updateSettings { it.copy(activeServerId = fastest.id) }

        // Automatically sync up to top 3 lowest-latency connected servers (covers Movie + Series nodes like DhakaFlix S14 + S12 + CircleFTP)
        val targets = onlineReal.take(3)
        var totalSynced = 0
        for (srv in targets) {
            val count = runCatching { syncServer(srv, onCrawlProgress) }.getOrDefault(0)
            totalSynced += count
        }

        // Hide Demo Sandbox fallback media once real BDIX media is synced
        if (totalSynced > 0) {
            episodeDao.deleteByServer(BdixServerRegistry.DEMO_SERVER_ID)
            mediaDao.deleteByServer(BdixServerRegistry.DEMO_SERVER_ID)
            serverDao.updateServerCounts(BdixServerRegistry.DEMO_SERVER_ID, 0, 0, 0L)
        }

        AutoSyncSummary(
            onlineRealServersCount = onlineReal.size,
            selectedServer = fastest,
            syncedTitleCount = totalSynced
        )
    }

    suspend fun selectActiveServerAndSync(
        serverId: String,
        onCrawlProgress: (CrawlProgress) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val server = serverDao.getServerById(serverId) ?: return@withContext 0
        settingsStore.updateSettings { it.copy(activeServerId = server.id, autoConnectLowestLatency = false) }
        val probed = if (server.status != ServerStatus.ONLINE) {
            probeSingleServer(server.id) ?: server
        } else server
        if (probed.status == ServerStatus.ONLINE) {
            syncServer(probed, onCrawlProgress)
        } else 0
    }

    suspend fun fetchNetworkDiagnostics(): NetworkDiagnostics =
        scanner.fetchNetworkDiagnostics(context)

    suspend fun scanAllServers(
        onServerChecked: (checkedCount: Int, totalCount: Int, server: BdixServerEntity) -> Unit = { _, _, _ -> }
    ): List<BdixServerEntity> = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val servers = serverDao.getAllServers().filter { it.isEnabled }
        if (servers.isEmpty()) return@withContext emptyList()

        val semaphore = Semaphore(10)
        var completed = 0
        var lastCallbackMs = 0L
        val lock = Any()

        val results = coroutineScope {
            servers.map { server ->
                async {
                    semaphore.withPermit {
                        val probed = scanner.probeServer(server, settings.probeTimeoutMs)
                        serverDao.upsertServer(probed)
                        val shouldNotify: Boolean
                        val countNow: Int
                        synchronized(lock) {
                            countNow = ++completed
                            val now = System.currentTimeMillis()
                            shouldNotify = (now - lastCallbackMs >= 300L) || countNow == servers.size
                            if (shouldNotify) lastCallbackMs = now
                        }
                        if (shouldNotify) {
                            onServerChecked(countNow, servers.size, probed)
                        }
                        probed
                    }
                }
            }.awaitAll()
        }
        results
    }

    suspend fun probeSingleServer(serverId: String): BdixServerEntity? = withContext(Dispatchers.IO) {
        val server = serverDao.getServerById(serverId) ?: return@withContext null
        val settings = settingsStore.getSettings()
        val probed = scanner.probeServer(server, settings.probeTimeoutMs)
        serverDao.upsertServer(probed)
        probed
    }

    suspend fun syncServer(
        server: BdixServerEntity,
        onProgress: (CrawlProgress) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val crawlResult = crawler.crawlServer(
            server = server,
            maxDepth = settings.maxCrawlDepth,
            maxItems = settings.maxItemsPerServer,
            onProgress = onProgress
        )

        val existingById = mediaDao.getMediaByServer(server.id).associateBy { it.id }
        val mergedItems = crawlResult.items.map { item ->
            val old = existingById[item.id]
            if (old != null) {
                item.copy(
                    isFavorite = old.isFavorite,
                    lastPlayedAt = old.lastPlayedAt,
                    lastPositionMs = old.lastPositionMs,
                    durationMs = old.durationMs,
                    imdbRating = item.imdbRating ?: old.imdbRating,
                    imdbId = item.imdbId ?: old.imdbId,
                    posterUrl = item.posterUrl ?: old.posterUrl,
                    backdropUrl = item.backdropUrl ?: old.backdropUrl,
                    overview = item.overview ?: old.overview,
                    genres = if (item.primaryGenre == "Uncategorized" && old.primaryGenre != "Uncategorized") old.genres else item.genres,
                    primaryGenre = if (item.primaryGenre == "Uncategorized" && old.primaryGenre != "Uncategorized") old.primaryGenre else item.primaryGenre,
                    metadataEnriched = item.metadataEnriched || old.metadataEnriched
                )
            } else item
        }

        if (mergedItems.isNotEmpty() || server.isDemo) {
            episodeDao.deleteByServer(server.id)
            mediaDao.deleteByServer(server.id)
            mediaDao.upsertAll(mergedItems)
            if (crawlResult.episodes.isNotEmpty()) {
                episodeDao.upsertAll(crawlResult.episodes)
            }
            serverDao.updateServerCounts(
                serverId = server.id,
                movies = crawlResult.movieCount,
                series = crawlResult.seriesCount,
                syncedAt = System.currentTimeMillis()
            )
        }
        mergedItems.size
    }

    suspend fun enrichUnenrichedMedia(
        limit: Int = 40,
        onProgress: (EnrichProgress) -> Unit = {}
    ): Int = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val pending = mediaDao.getUnenrichedMedia(limit)
        if (pending.isEmpty()) {
            onProgress(EnrichProgress(0, 0, "All items already enriched", isFinished = true))
            return@withContext 0
        }
        var updatedCount = 0
        pending.forEachIndexed { idx, item ->
            onProgress(EnrichProgress(idx + 1, pending.size, item.title))
            val enriched = enricher.enrich(item, settings)
            mediaDao.updateItem(enriched)
            updatedCount++
        }
        onProgress(EnrichProgress(pending.size, pending.size, "Done", isFinished = true))
        updatedCount
    }

    suspend fun addCustomServer(
        name: String,
        rawUrl: String,
        protocol: ServerProtocol,
        ispHint: String,
        username: String?,
        password: String?
    ): BdixServerEntity = withContext(Dispatchers.IO) {
        val normalizedUrl = normalizeServerUrl(rawUrl, protocol)
        val id = "custom_" + MediaMetadataParser.deterministicId(normalizedUrl, name)
        val entity = BdixServerEntity(
            id = id,
            name = name.trim().ifBlank { normalizedUrl },
            baseUrl = normalizedUrl,
            ispHint = ispHint.trim().ifBlank { "Custom BDIX Server" },
            protocol = protocol,
            username = username?.trim()?.takeIf { it.isNotBlank() },
            password = password?.takeIf { it.isNotBlank() },
            isCustom = true,
            isEnabled = true
        )
        serverDao.upsertServer(entity)
        val settings = settingsStore.getSettings()
        val probed = scanner.probeServer(entity, settings.probeTimeoutMs)
        serverDao.upsertServer(probed)
        // Automatically sync if reachable!
        if (probed.status == ServerStatus.ONLINE) {
            settingsStore.updateSettings { it.copy(activeServerId = probed.id) }
            runCatching { syncServer(probed) }
        }
        probed
    }

    suspend fun deleteServer(serverId: String) = withContext(Dispatchers.IO) {
        episodeDao.deleteByServer(serverId)
        mediaDao.deleteByServer(serverId)
        serverDao.deleteServer(serverId)
    }

    suspend fun setDemoServerEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        settingsStore.updateSettings { it.copy(enableDemoServer = enabled) }
        val demoServer = serverDao.getServerById(BdixServerRegistry.DEMO_SERVER_ID)
        if (enabled) {
            val target = demoServer?.copy(isEnabled = true, status = ServerStatus.ONLINE)
                ?: BdixServerRegistry.defaultServers().first { it.isDemo }
            serverDao.upsertServer(target)
            syncServer(target)
        } else {
            if (demoServer != null) {
                serverDao.updateServer(demoServer.copy(isEnabled = false, status = ServerStatus.OFFLINE))
            }
            episodeDao.deleteByServer(BdixServerRegistry.DEMO_SERVER_ID)
            mediaDao.deleteByServer(BdixServerRegistry.DEMO_SERVER_ID)
        }
    }

    suspend fun toggleFavorite(mediaId: String, favorite: Boolean) = withContext(Dispatchers.IO) {
        mediaDao.setFavorite(mediaId, favorite)
    }

    suspend fun savePlaybackProgress(
        mediaId: String,
        episodeId: String?,
        positionMs: Long,
        durationMs: Long
    ) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        mediaDao.updatePlaybackProgress(mediaId, now, positionMs, durationMs)
        if (!episodeId.isNullOrBlank()) {
            episodeDao.updateEpisodeProgress(episodeId, positionMs, durationMs)
        }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsStore.updateSettings(transform)
    }

    suspend fun clearAllIndexedMedia() = withContext(Dispatchers.IO) {
        mediaDao.clearAllMedia()
        val servers = serverDao.getAllServers()
        servers.forEach { s ->
            serverDao.updateServerCounts(s.id, 0, 0, 0L)
        }
    }

    private fun normalizeServerUrl(raw: String, protocol: ServerProtocol): String {
        val trimmed = raw.trim()
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("ftp://", ignoreCase = true) -> trimmed
            protocol == ServerProtocol.FTP_NATIVE -> "ftp://$trimmed"
            else -> "http://$trimmed"
        }
    }
}
