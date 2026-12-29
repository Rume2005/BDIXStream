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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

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

    suspend fun initializeIfNeeded() = withContext(Dispatchers.IO) {
        serverDao.insertServersIgnore(BdixServerRegistry.defaultServers())
        val settings = settingsStore.getSettings()
        if (settings.enableDemoServer) {
            val demoItems = mediaDao.getMediaByServer(BdixServerRegistry.DEMO_SERVER_ID)
            if (demoItems.isEmpty()) {
                val demoServer = serverDao.getServerById(BdixServerRegistry.DEMO_SERVER_ID)
                if (demoServer != null) {
                    syncServer(demoServer)
                }
            }
        }
    }

    suspend fun fetchNetworkDiagnostics(): NetworkDiagnostics =
        scanner.fetchNetworkDiagnostics(context)

    suspend fun scanAllServers(
        onServerChecked: (checkedCount: Int, totalCount: Int, server: BdixServerEntity) -> Unit = { _, _, _ -> }
    ): List<BdixServerEntity> = withContext(Dispatchers.IO) {
        val settings = settingsStore.getSettings()
        val servers = serverDao.getAllServers().filter { it.isEnabled }
        if (servers.isEmpty()) return@withContext emptyList()

        // Mark non-demo servers as PROBING
        servers.filterNot { it.isDemo }.forEach {
            serverDao.updateServer(it.copy(status = ServerStatus.PROBING, lastError = null))
        }

        val semaphore = Semaphore(8)
        var completed = 0
        val lock = Any()

        val results = coroutineScope {
            servers.map { server ->
                async {
                    semaphore.withPermit {
                        val probed = scanner.probeServer(server, settings.probeTimeoutMs)
                        serverDao.upsertServer(probed)
                        val countNow = synchronized(lock) { ++completed }
                        onServerChecked(countNow, servers.size, probed)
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
        serverDao.updateServer(server.copy(status = ServerStatus.PROBING, lastError = null))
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

        // Preserve user favorites and playback progress if items already exist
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

    suspend fun syncAllOnlineServers(onProgress: (CrawlProgress) -> Unit = {}): Int =
        withContext(Dispatchers.IO) {
            val online = serverDao.getOnlineServers()
            var total = 0
            for (server in online) {
                total += runCatching { syncServer(server, onProgress) }.getOrDefault(0)
            }
            total
        }

    suspend fun enrichUnenrichedMedia(
        limit: Int = 50,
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
