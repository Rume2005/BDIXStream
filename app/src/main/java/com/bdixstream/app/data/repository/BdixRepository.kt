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
import com.bdixstream.app.data.model.ExternalTrack
import com.bdixstream.app.data.model.MediaType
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
    val onlineServersCount: Int,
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

    suspend fun resolvePlayableStream(
        rawUrl: String,
        existingSubtitles: List<ExternalTrack> = emptyList(),
        existingAudioTracks: List<ExternalTrack> = emptyList()
    ): ResolvedStream = crawler.resolvePlayableStream(rawUrl, existingSubtitles, existingAudioTracks)

    suspend fun initializeIfNeeded() = withContext(Dispatchers.IO) {
        val defaults = BdixServerRegistry.defaultServers()
        val existingById = serverDao.getAllServers().associateBy { it.id }
        for (def in defaults) {
            val cur = existingById[def.id]
            if (cur == null) {
                serverDao.upsertServer(def)
            } else if (!cur.isCustom && (cur.baseUrl != def.baseUrl || cur.protocol != def.protocol)) {
                serverDao.upsertServer(cur.copy(baseUrl = def.baseUrl, protocol = def.protocol, name = def.name))
            }
        }
        // Clean any legacy sandbox or obsolete entries
        if (existingById.containsKey("bdix_demo_sandbox")) {
            episodeDao.deleteByServer("bdix_demo_sandbox")
            mediaDao.deleteByServer("bdix_demo_sandbox")
            serverDao.deleteServer("bdix_demo_sandbox")
        }
        if (existingById.containsKey("circle_ftp_new")) {
            serverDao.deleteServer("circle_ftp_new")
        }
    }

    /**
     * Fully automatic startup discovery & real-time sync:
     * 1. Probes all BDIX servers concurrently (CircleFTP `http://new.circleftp.net/`, DhakaFlix, FTPBD, etc.).
     * 2. Auto-selects the lowest-latency online BDIX server.
     * 3. Automatically syncs real-time Movies & TV Series from the top 3 fastest connected servers
     *    (prioritizing CircleFTP when reachable + lowest-latency peers).
     */
    suspend fun autoScanSelectAndSync(
        onServerChecked: (checked: Int, total: Int, server: BdixServerEntity) -> Unit = { _, _, _ -> },
        onCrawlProgress: (CrawlProgress) -> Unit = {}
    ): AutoSyncSummary = withContext(Dispatchers.IO) {
        val scanned = scanAllServers(onServerChecked)
        val online = scanned
            .filter { it.status == ServerStatus.ONLINE }
            .sortedBy { it.latencyMs ?: Long.MAX_VALUE }

        if (online.isEmpty()) {
            return@withContext AutoSyncSummary(0, null, 0)
        }

        val fastest = online.first()
        val circleServer = online.firstOrNull { it.protocol == ServerProtocol.CIRCLEFTP_API }
        val selected = circleServer ?: fastest
        settingsStore.updateSettings { it.copy(activeServerId = selected.id) }

        // Always sync CircleFTP first when reachable, then fastest peers (up to 3 servers total)
        val targets = buildList {
            if (circleServer != null) add(circleServer)
            if (none { it.id == fastest.id }) add(fastest)
            for (srv in online) {
                if (size >= 3) break
                if (none { it.id == srv.id }) add(srv)
            }
        }

        var totalSynced = 0
        for (srv in targets) {
            totalSynced += runCatching {
                syncServer(srv, onCrawlProgress)
            }.onFailure { err ->
                serverDao.updateServerSyncError(srv.id, "Sync error: ${err.message?.take(100)}")
            }.getOrDefault(0)
        }

        AutoSyncSummary(
            onlineServersCount = online.size,
            selectedServer = selected,
            syncedTitleCount = totalSynced
        )
    }

    /**
     * Real-time CircleFTP live pagination: loads the next page across all CircleFTP Movie or TV Series
     * categories and persists them into Room so the user can browse the entire CircleFTP library.
     */
    suspend fun loadMoreCircleFtpMedia(
        mediaType: MediaType,
        nextPage: Int
    ): Pair<Int, Boolean> = withContext(Dispatchers.IO) {
        val circleServer = serverDao.getOnlineServers()
            .firstOrNull { it.protocol == ServerProtocol.CIRCLEFTP_API }
            ?: serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID)
            ?: return@withContext (0 to false)

        val batch = crawler.fetchCircleFtpPageBatch(circleServer, mediaType, nextPage)
        if (batch.items.isEmpty()) return@withContext (0 to false)

        val existing = mediaDao.getMediaByServer(circleServer.id).associateBy { it.id }
        val merged = mergePreservingUserData(batch.items, existing)
        val newlyAdded = merged.count { it.id !in existing }
        mediaDao.upsertAll(merged)
        refreshServerCountsFromDb(circleServer.id)
        newlyAdded to batch.hasMorePages
    }

    /**
     * Real-time CircleFTP live search across connected CircleFTP API server(s).
     */
    suspend fun searchLiveOnConnectedServers(query: String): Int = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext 0
        val circleServers = serverDao.getOnlineServers()
            .filter { it.protocol == ServerProtocol.CIRCLEFTP_API }
            .ifEmpty {
                listOfNotNull(serverDao.getServerById(BdixServerRegistry.CIRCLEFTP_PRIMARY_ID))
            }

        var addedCount = 0
        for (srv in circleServers) {
            val found = crawler.searchCircleFtpLive(srv, clean)
            if (found.isEmpty()) continue
            val existing = mediaDao.getMediaByServer(srv.id).associateBy { it.id }
            val merged = mergePreservingUserData(found, existing)
            mediaDao.upsertAll(merged)
            refreshServerCountsFromDb(srv.id)
            addedCount += merged.size
        }
        addedCount
    }

    /**
     * Real-time detail loader: when opening a CircleFTP Movie or TV Series whose direct stream
     * or episodes haven't been loaded yet, fetches live `/api/posts/{id}` immediately and updates Room!
     */
    suspend fun ensureRealTimeDetailsLoaded(mediaId: String): MediaItemEntity? = withContext(Dispatchers.IO) {
        val item = mediaDao.getMediaById(mediaId) ?: return@withContext null
        val server = serverDao.getServerById(item.serverId) ?: return@withContext item

        if (server.protocol != ServerProtocol.CIRCLEFTP_API) return@withContext item

        val needsFetch = item.streamUrl.contains("/api/posts/", ignoreCase = true) ||
            (item.mediaType == MediaType.TV_SERIES && episodeDao.getEpisodesForSeries(item.id).isEmpty())
        if (!needsFetch) return@withContext item

        val detail = crawler.fetchCircleFtpPostDetail(server, item) ?: return@withContext item
        val mergedItem = detail.updatedItem.copy(
            isFavorite = item.isFavorite,
            lastPlayedAt = item.lastPlayedAt,
            lastPositionMs = item.lastPositionMs,
            durationMs = item.durationMs
        )
        mediaDao.upsert(mergedItem)
        if (detail.episodes.isNotEmpty()) {
            episodeDao.deleteByMedia(mergedItem.id)
            episodeDao.upsertAll(detail.episodes)
        }
        mergedItem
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

        coroutineScope {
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
        val crawlResult = try {
            crawler.crawlServer(
                server = server,
                maxDepth = settings.maxCrawlDepth,
                maxItems = settings.maxItemsPerServer,
                onProgress = onProgress
            )
        } catch (err: Exception) {
            serverDao.updateServerSyncError(server.id, "Sync failed: ${err.message?.take(100)}")
            throw err
        }

        val existingById = mediaDao.getMediaByServer(server.id).associateBy { it.id }
        val mergedItems = mergePreservingUserData(crawlResult.items, existingById)

        if (mergedItems.isNotEmpty()) {
            mediaDao.upsertAll(mergedItems)
            if (crawlResult.episodes.isNotEmpty()) {
                episodeDao.upsertAll(crawlResult.episodes)
            }
            refreshServerCountsFromDb(server.id)
        } else {
            serverDao.updateServerSyncError(server.id, "Connected, but 0 video titles matched on this server")
        }
        mergedItems.size
    }

    private suspend fun refreshServerCountsFromDb(serverId: String) {
        val allForServer = mediaDao.getMediaByServer(serverId)
        serverDao.updateServerCounts(
            serverId = serverId,
            movies = allForServer.count { it.mediaType == MediaType.MOVIE },
            series = allForServer.count { it.mediaType == MediaType.TV_SERIES },
            syncedAt = System.currentTimeMillis()
        )
    }

    private fun mergePreservingUserData(
        freshItems: List<MediaItemEntity>,
        existingById: Map<String, MediaItemEntity>
    ): List<MediaItemEntity> = freshItems.map { item ->
        val old = existingById[item.id]
        if (old != null) {
            val keepOldStream = item.streamUrl.contains("/api/posts/", ignoreCase = true) &&
                !old.streamUrl.contains("/api/posts/", ignoreCase = true) &&
                !old.streamUrl.endsWith("/null", ignoreCase = true)
            item.copy(
                isFavorite = old.isFavorite,
                lastPlayedAt = old.lastPlayedAt,
                lastPositionMs = old.lastPositionMs,
                durationMs = old.durationMs,
                streamUrl = if (keepOldStream) old.streamUrl else item.streamUrl,
                imdbRating = item.imdbRating ?: old.imdbRating,
                imdbId = item.imdbId ?: old.imdbId,
                posterUrl = item.posterUrl ?: old.posterUrl,
                backdropUrl = item.backdropUrl ?: old.backdropUrl,
                overview = item.overview ?: old.overview,
                runtimeMinutes = item.runtimeMinutes ?: old.runtimeMinutes,
                genres = if (item.primaryGenre == "Uncategorized" && old.primaryGenre != "Uncategorized") old.genres else item.genres,
                primaryGenre = if (item.primaryGenre == "Uncategorized" && old.primaryGenre != "Uncategorized") old.primaryGenre else item.primaryGenre,
                metadataEnriched = item.metadataEnriched || old.metadataEnriched
            )
        } else item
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
        servers.forEach { s -> serverDao.updateServerCounts(s.id, 0, 0, 0L) }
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
